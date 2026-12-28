package com.wolfplayz.obsremote.data

import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.wolfplayz.obsremote.BuildConfig
import com.wolfplayz.obsremote.data.model.ConnStatus
import com.wolfplayz.obsremote.data.model.MixerChannel
import com.wolfplayz.obsremote.data.model.ObsAlert
import com.wolfplayz.obsremote.data.model.ObsConnConfig
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.data.model.OutputTiming
import com.wolfplayz.obsremote.data.model.PreviewMode
import com.wolfplayz.obsremote.data.model.RecordInfo
import com.wolfplayz.obsremote.data.model.ReplayInfo
import com.wolfplayz.obsremote.data.model.SceneItem
import com.wolfplayz.obsremote.data.model.SourceFilter
import com.wolfplayz.obsremote.data.model.StreamInfo
import com.wolfplayz.obsremote.data.model.VcamInfo
import com.wolfplayz.obsremote.data.prefs.SettingsStore
import com.wolfplayz.obsremote.data.ws.ObsEvent
import com.wolfplayz.obsremote.data.ws.ObsWebSocket
import com.wolfplayz.obsremote.data.ws.Protocol
import com.wolfplayz.obsremote.data.ws.WsState
import com.wolfplayz.obsremote.data.ws.arr
import com.wolfplayz.obsremote.data.ws.bool
import com.wolfplayz.obsremote.data.ws.double
import com.wolfplayz.obsremote.data.ws.int
import com.wolfplayz.obsremote.data.ws.long
import com.wolfplayz.obsremote.data.ws.obj
import com.wolfplayz.obsremote.data.ws.str
import com.wolfplayz.obsremote.data.ws.strList
import com.wolfplayz.obsremote.preview.NdiPreviewEngine
import com.wolfplayz.obsremote.service.ObsService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import android.os.SystemClock

/**
 * Single source of truth for OBS state. Owns the websocket connection,
 * reconnect loop, event handling, status polling and the preview engines.
 */
class ObsRepository(
    private val app: Application,
    private val settings: SettingsStore,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ws = ObsWebSocket()

    private val _state = MutableStateFlow(ObsState())
    val state: StateFlow<ObsState> = _state.asStateFlow()

    private val _alerts = MutableSharedFlow<ObsAlert>(
        extraBufferCapacity = 16,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val alerts: SharedFlow<ObsAlert> = _alerts.asSharedFlow()

    private val _previewFrame = MutableStateFlow<ImageBitmap?>(null)
    val previewFrame: StateFlow<ImageBitmap?> = _previewFrame.asStateFlow()

    private var reconnectJob: Job? = null
    private var eventJob: Job? = null
    private var statsJob: Job? = null
    private var outputsJob: Job? = null
    private var previewJob: Job? = null
    private var ndiEngine: NdiPreviewEngine? = null

    @Volatile
    private var stopRequested = false

    private var everConnected = false

    // User-arranged mixer fader order (persisted). Empty = automatic order.
    private var mixerSlots: List<String> = emptyList()

    // Local mirrors of per-input audio state (kept between events to build the mixer).
    private val volumeDb = mutableMapOf<String, Float>()
    private val muteMap = mutableMapOf<String, Boolean>()
    private val monitorMap = mutableMapOf<String, String>()
    private val meterMap = mutableMapOf<String, List<List<Float>>>()
    private var lastMeterEmit = 0L

    // ------------------------------------------------------------------ connection

    fun connect(config: ObsConnConfig) {
        if (reconnectJob?.isActive == true) return
        stopRequested = false
        _state.update { it.copy(host = "${config.host}:${config.port}", error = null) }
        reconnectJob = scope.launch {
            var attempt = 0
            while (isActive && !stopRequested) {
                _state.update { it.copy(status = ConnStatus.CONNECTING, error = null) }
                try {
                    ws.connect(config.host, config.port, config.password)
                    attempt = 0
                    val restored = everConnected
                    everConnected = true
                    _state.update { it.copy(status = ConnStatus.CONNECTED, error = null) }
                    if (restored) _alerts.tryEmit(ObsAlert.ConnectionRestored)
                    startSession()
                    // Suspend until the connection drops.
                    ws.state.first { it == WsState.DISCONNECTED || it == WsState.FAILED }
                    endSession("Connection lost")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    endSession(e.message ?: "Connection failed")
                }
                if (stopRequested) break
                attempt++
                _alerts.tryEmit(ObsAlert.ConnectionLost)
                _state.update {
                    it.copy(status = ConnStatus.CONNECTING, error = "Reconnecting…")
                }
                delay(minOf(30_000L, 1000L * (1 shl minOf(attempt, 5))))
            }
        }
    }

    fun disconnect() {
        stopRequested = true
        reconnectJob?.cancel()
        reconnectJob = null
        runCatching { ws.disconnect() }
        endSession("Disconnected")
        volumeDb.clear(); muteMap.clear(); monitorMap.clear(); meterMap.clear()
        _state.value = ObsState()
        runCatching { app.stopService(Intent(app, ObsService::class.java)) }
    }

    private fun endSession(reason: String) {
        eventJob?.cancel(); eventJob = null
        statsJob?.cancel(); statsJob = null
        outputsJob?.cancel(); outputsJob = null
        previewJob?.cancel(); previewJob = null
        ndiEngine?.stop(); ndiEngine = null
        _previewFrame.value = null
        val wasConnected = _state.value.status == ConnStatus.CONNECTED
        if (wasConnected && !stopRequested) {
            _state.update { it.copy(status = ConnStatus.CONNECTING, error = reason) }
        }
    }

    private suspend fun startSession() {
        // Event collector first so no event is missed during the initial fetch.
        eventJob = scope.launch { ws.events.collect { handleEvent(it) } }

        // Restore the user's fader arrangement before the first mixer build.
        mixerSlots = settings.mixerSlots.first()

        runCatching {
            val version = ws.request("GetVersion")
            _state.update {
                it.copy(
                    obsVersion = version.str("obsVersion") ?: "",
                    websocketVersion = version.str("obsWebSocketVersion") ?: "",
                )
            }
        }
        refreshScenes()
        refreshSceneItems()
        refreshInputs()
        refreshInputKinds()
        refreshAudioState()
        refreshOutputStatuses()
        refreshStats()

        runCatching {
            val studio = ws.request("GetStudioModeEnabled")
            _state.update { it.copy(studioMode = studio.bool("studioModeEnabled") ?: false) }
        }
        runCatching {
            val kinds = ws.request("GetTransitionKindList")
            _state.update { it.copy(transitionKinds = kinds.strList("transitionKinds")) }
        }
        runCatching {
            val t = ws.request("GetCurrentSceneTransition")
            _state.update {
                it.copy(
                    currentTransition = t.str("transitionName"),
                    transitionDurationMs = t.int("transitionDuration"),
                )
            }
        }

        statsJob = scope.launch {
            while (isActive) {
                delay(3_000)
                runCatching { refreshStats() }
            }
        }
        outputsJob = scope.launch {
            while (isActive) {
                delay(5_000)
                runCatching { refreshOutputStatuses() }
            }
        }

        startPreview()

        runCatching {
            app.startForegroundService(
                Intent(app, ObsService::class.java).setAction(ObsService.ACTION_START),
            )
        }
    }

    // ------------------------------------------------------------------ refreshers

    private suspend fun refreshScenes() {
        val resp = ws.request("GetSceneList")
        val scenes = resp.arr("scenes").map(Protocol::parseScene).distinctBy { it.name }
        _state.update {
            it.copy(
                scenes = scenes,
                programScene = resp.str("currentProgramSceneName") ?: it.programScene,
                previewScene = resp.str("currentPreviewSceneName"),
            )
        }
        refreshSceneItems()
    }

    private suspend fun refreshSceneItems() {
        val scene = _state.value.editScene
        if (scene == null) {
            _state.update { it.copy(sceneItems = emptyList()) }
            return
        }
        val resp = runCatching {
            ws.request("GetSceneItemList", buildJsonObject { put("sceneName", scene) })
        }.getOrNull()
        if (resp != null) {
            val items = resp.arr("sceneItems")
                .map(Protocol::parseSceneItem)
                .sortedByDescending { it.index }
            _state.update { it.copy(sceneItems = items) }
        }
    }

    private suspend fun refreshInputs() {
        val resp = ws.request("GetInputList")
        val inputs = resp.arr("inputs").mapNotNull { o ->
            val parsed = Protocol.parseInput(o)
            parsed.takeIf { it.name.isNotEmpty() }
        }
        _state.update { it.copy(inputs = inputs) }
        rebuildMixer()
    }

    private suspend fun refreshInputKinds() {
        runCatching {
            val resp = ws.request(
                "GetInputKindList",
                buildJsonObject { put("unversioned", false) },
            )
            _state.update { it.copy(inputKinds = resp.strList("inputKinds").sorted()) }
        }
        runCatching {
            val resp = ws.request("GetSpecialInputs")
            val special = buildMap {
                for (key in SPECIAL_CHANNELS) {
                    resp.str(key)?.let { put(key, it) }
                }
            }
            _state.update { it.copy(specialInputs = special) }
            rebuildMixer()
        }
    }

    private suspend fun refreshAudioState() {
        val audioInputs = _state.value.inputs.filter { it.isAudio }
        for (input in audioInputs) {
            runCatching {
                val v = ws.request("GetInputVolume", buildJsonObject { put("inputName", input.name) })
                volumeDb[input.name] = v.double("inputVolumeDb")?.toFloat() ?: 0f
            }
            runCatching {
                val m = ws.request("GetInputMute", buildJsonObject { put("inputName", input.name) })
                muteMap[input.name] = m.bool("inputMuted") ?: false
            }
            runCatching {
                val t = ws.request(
                    "GetInputAudioMonitorType",
                    buildJsonObject { put("inputName", input.name) },
                )
                monitorMap[input.name] = t.str("monitorType") ?: "OBS_MONITORING_TYPE_NONE"
            }
        }
        rebuildMixer()
    }

    private suspend fun refreshOutputStatuses() {
        runCatching {
            val s = ws.request("GetStreamStatus")
            val active = s.bool("outputActive") ?: false
            _state.update {
                it.copy(
                    stream = StreamInfo(
                        active = active,
                        reconnecting = s.bool("outputReconnecting") ?: false,
                        state = if (active) "OBS_WEBSOCKET_OUTPUT_STARTED" else "OBS_WEBSOCKET_OUTPUT_STOPPED",
                        timing = anchor(active, s.long("outputDuration") ?: 0),
                        bytes = s.long("outputBytes") ?: 0,
                        skippedFrames = s.int("outputSkippedFrames") ?: 0,
                        totalFrames = s.int("outputTotalFrames") ?: 0,
                        timecode = s.str("outputTimecode") ?: "00:00:00.000",
                    ),
                )
            }
        }
        runCatching {
            val r = ws.request("GetRecordStatus")
            val active = r.bool("outputActive") ?: false
            val paused = r.bool("outputPaused") ?: false
            _state.update {
                it.copy(
                    record = it.record.copy(
                        active = active,
                        paused = paused,
                        state = if (active) {
                            if (paused) "OBS_WEBSOCKET_OUTPUT_PAUSED" else "OBS_WEBSOCKET_OUTPUT_STARTED"
                        } else {
                            "OBS_WEBSOCKET_OUTPUT_STOPPED"
                        },
                        timing = anchor(active, r.long("outputDuration") ?: 0),
                        bytes = r.long("outputBytes") ?: 0,
                    ),
                )
            }
        }
        runCatching {
            val rb = ws.request("GetReplayBufferStatus")
            val active = rb.bool("outputActive") ?: false
            _state.update {
                it.copy(replay = ReplayInfo(active, if (active) "OBS_WEBSOCKET_OUTPUT_STARTED" else "OBS_WEBSOCKET_OUTPUT_STOPPED"))
            }
        }
        runCatching {
            val vc = ws.request("GetVirtualCamStatus")
            val active = vc.bool("outputActive") ?: false
            _state.update {
                it.copy(vcam = VcamInfo(active, if (active) "OBS_WEBSOCKET_OUTPUT_STARTED" else "OBS_WEBSOCKET_OUTPUT_STOPPED"))
            }
        }
    }

    private fun anchor(active: Boolean, durationMs: Long): OutputTiming =
        if (active) OutputTiming(true, durationMs, SystemClock.elapsedRealtime())
        else OutputTiming(false, 0, null)

    private suspend fun refreshStats() {
        val resp = ws.request("GetStats")
        _state.update {
            it.copy(
                stats = com.wolfplayz.obsremote.data.model.ObsStats(
                    cpuUsage = resp.double("cpuUsage")?.toFloat() ?: 0f,
                    activeFps = resp.double("activeFps")?.toFloat() ?: 0f,
                    memoryUsage = resp.double("memoryUsage")?.toFloat() ?: 0f,
                    // obs-websocket reports free space in MB (bytes / 1024²).
                    availableDiskSpace =
                        (resp.double("availableDiskSpace")?.toFloat() ?: 0f) / 1024f,
                    renderSkippedFrames = resp.long("renderSkippedFrames") ?: 0,
                    outputSkippedFrames = resp.long("outputSkippedFrames") ?: 0,
                ),
            )
        }
    }

    // ------------------------------------------------------------------ events

    private fun handleEvent(event: ObsEvent) {
        when (event.type) {
            "CurrentProgramSceneChanged" -> scope.launch {
                _state.update { it.copy(programScene = event.data.str("sceneName")) }
                refreshSceneItems()
            }

            "CurrentPreviewSceneChanged" -> scope.launch {
                _state.update { it.copy(previewScene = event.data.str("sceneName")) }
                refreshSceneItems()
            }

            "SceneListChanged", "SceneCreated", "SceneRemoved", "SceneNameChanged" ->
                scope.launch { refreshScenes() }

            "SceneItemEnableStateChanged" -> {
                val scene = event.data.str("sceneName")
                val id = event.data.int("sceneItemId")
                val enabled = event.data.bool("sceneItemEnabled")
                if (id != null && enabled != null && scene == _state.value.editScene) {
                    updateItem(id) { it.copy(enabled = enabled) }
                }
            }

            "SceneItemLockStateChanged" -> {
                val scene = event.data.str("sceneName")
                val id = event.data.int("sceneItemId")
                val locked = event.data.bool("sceneItemLocked")
                if (id != null && locked != null && scene == _state.value.editScene) {
                    updateItem(id) { it.copy(locked = locked) }
                }
            }

            "SceneItemCreated", "SceneItemRemoved", "SceneItemListReindexed" -> {
                if (event.data.str("sceneName") == _state.value.editScene) {
                    scope.launch { refreshSceneItems() }
                }
            }

            "InputCreated", "InputRemoved", "InputNameChanged" ->
                scope.launch { refreshInputs() }

            "InputMuteStateChanged" -> {
                val name = event.data.str("inputName") ?: return
                val muted = event.data.bool("inputMuted") ?: return
                muteMap[name] = muted
                updateMixer(name) { it.copy(muted = muted) }
            }

            "InputVolumeChanged" -> {
                val name = event.data.str("inputName") ?: return
                val db = event.data.double("inputVolumeDb")?.toFloat()
                if (db != null) {
                    volumeDb[name] = db
                    updateMixer(name) { it.copy(volumeDb = db) }
                }
            }

            "InputAudioMonitorTypeChanged" -> {
                val name = event.data.str("inputName") ?: return
                val type = event.data.str("monitorType") ?: return
                monitorMap[name] = type
                updateMixer(name) { it.copy(monitor = type) }
            }

            "InputVolumeMeters" -> {
                val now = SystemClock.elapsedRealtime()
                if (now - lastMeterEmit < 100) return
                lastMeterEmit = now
                val levels = buildMap {
                    for (o in event.data.arr("inputs")) {
                        Protocol.parseMeterLevels(o)?.let { (name, ch) -> put(name, ch) }
                    }
                }
                if (levels.isEmpty()) return
                meterMap.putAll(levels)
                _state.update { s ->
                    s.copy(
                        mixer = s.mixer.map { ch ->
                            levels[ch.name]?.let { ch.copy(levels = it) } ?: ch
                        },
                    )
                }
            }

            "StreamStateChanged" -> {
                val active = event.data.bool("outputActive") ?: false
                val outputState = event.data.str("outputState") ?: ""
                _state.update {
                    it.copy(
                        stream = it.stream.copy(
                            active = active,
                            state = outputState,
                            reconnecting = outputState == "OBS_WEBSOCKET_OUTPUT_RECONNECTING",
                            timing = if (active) {
                                if (it.stream.timing.active) it.stream.timing
                                else OutputTiming(true, 0, SystemClock.elapsedRealtime())
                            } else {
                                OutputTiming(false, 0, null)
                            },
                        ),
                    )
                }
                if (!active && outputState == "OBS_WEBSOCKET_OUTPUT_STOPPED") {
                    _alerts.tryEmit(ObsAlert.StreamStopped)
                }
            }

            "RecordStateChanged" -> {
                val active = event.data.bool("outputActive") ?: false
                val outputState = event.data.str("outputState") ?: ""
                val path = event.data.str("outputPath")
                _state.update {
                    val wasActive = it.record.active
                    it.copy(
                        record = RecordInfo(
                            active = active,
                            paused = outputState == "OBS_WEBSOCKET_OUTPUT_PAUSED",
                            state = outputState,
                            timing = if (active) {
                                if (wasActive) it.record.timing
                                else OutputTiming(true, 0, SystemClock.elapsedRealtime())
                            } else {
                                OutputTiming(false, 0, null)
                            },
                            bytes = it.record.bytes,
                            outputPath = path ?: it.record.outputPath,
                        ),
                    )
                }
                if (!active && outputState == "OBS_WEBSOCKET_OUTPUT_STOPPED") {
                    _alerts.tryEmit(ObsAlert.RecordStopped(path))
                }
            }

            "ReplayBufferStateChanged" -> {
                val active = event.data.bool("outputActive") ?: false
                val outputState = event.data.str("outputState") ?: ""
                _state.update { it.copy(replay = ReplayInfo(active, outputState)) }
            }

            "VirtualcamStateChanged" -> {
                val active = event.data.bool("outputActive") ?: false
                val outputState = event.data.str("outputState") ?: ""
                _state.update { it.copy(vcam = VcamInfo(active, outputState)) }
            }

            "StudioModeStateChanged" -> {
                val enabled = event.data.bool("studioModeEnabled") ?: false
                _state.update { it.copy(studioMode = enabled) }
                scope.launch { refreshSceneItems() }
            }

            "CurrentSceneTransitionChanged" -> {
                val name = event.data.str("transitionName") ?: return
                _state.update { it.copy(currentTransition = name) }
            }

            "CurrentSceneTransitionDurationChanged" -> {
                val duration = event.data.int("transitionDuration") ?: return
                _state.update { it.copy(transitionDurationMs = duration) }
            }

            else -> Unit
        }
    }

    private fun updateItem(id: Int, transform: (SceneItem) -> SceneItem) {
        _state.update { s ->
            s.copy(sceneItems = s.sceneItems.map { if (it.id == id) transform(it) else it })
        }
    }

    private fun updateMixer(name: String, transform: (MixerChannel) -> MixerChannel) {
        _state.update { s ->
            if (s.mixer.none { it.name == name }) s
            else s.copy(mixer = s.mixer.map { if (it.name == name) transform(it) else it })
        }
    }

    private fun rebuildMixer() {
        val s = _state.value
        val names = LinkedHashSet<String>()
        for (channel in SPECIAL_CHANNELS) {
            s.specialInputs[channel]?.let { names.add(it) }
        }
        for (input in s.inputs) {
            if (input.isAudio) names.add(input.name)
        }
        names.addAll(meterMap.keys)

        // Apply the user's fader arrangement (if any): kept slots first, in the
        // order the user left them; sources added in OBS since then are appended.
        val ordered = if (mixerSlots.isEmpty()) {
            names.toList()
        } else {
            val available = names.toSet()
            val chosen = mixerSlots.toSet()
            mixerSlots.filter { it in available } + names.filter { it !in chosen }
        }

        val byName = s.inputs.associateBy { it.name }
        val mixer = ordered.map { name ->
            MixerChannel(
                name = name,
                kind = byName[name]?.kind,
                volumeDb = volumeDb[name] ?: 0f,
                muted = muteMap[name] ?: false,
                monitor = monitorMap[name] ?: "OBS_MONITORING_TYPE_NONE",
                levels = meterMap[name] ?: emptyList(),
            )
        }
        _state.update { it.copy(mixer = mixer) }
    }

    /**
     * Point the fader currently showing [currentName] at [newName]. If the
     * target already occupies another slot the two swap, so no source is ever
     * duplicated or silently dropped. The arrangement is persisted.
     */
    fun replaceMixerSource(currentName: String, newName: String) {
        if (currentName == newName) return
        val order = _state.value.mixer.map { it.name }
        val i = order.indexOf(currentName)
        if (i < 0) return
        val next = order.toMutableList()
        val j = next.indexOf(newName)
        if (j >= 0) next[j] = currentName
        next[i] = newName
        mixerSlots = next
        rebuildMixer()
        scope.launch { runCatching { settings.setMixerSlots(next) } }
    }

    /** Restore the automatic fader order. */
    fun resetMixerSlots() {
        mixerSlots = emptyList()
        rebuildMixer()
        scope.launch { runCatching { settings.setMixerSlots(emptyList()) } }
    }

    // ------------------------------------------------------------------ controls: scenes & sources

    suspend fun setProgramScene(name: String) {
        ws.request("SetCurrentProgramScene", buildJsonObject { put("sceneName", name) })
        _state.update { it.copy(programScene = name) }
        refreshSceneItems()
    }

    suspend fun setPreviewScene(name: String) {
        ws.request("SetCurrentPreviewScene", buildJsonObject { put("sceneName", name) })
        _state.update { it.copy(previewScene = name) }
        refreshSceneItems()
    }

    /** Scene row tap: preview scene in studio mode, program scene otherwise. */
    suspend fun selectScene(name: String) {
        if (_state.value.studioMode) setPreviewScene(name) else setProgramScene(name)
    }

    suspend fun createScene(name: String) {
        ws.request("CreateScene", buildJsonObject { put("sceneName", name) })
        refreshScenes()
    }

    suspend fun removeScene(name: String) {
        ws.request("RemoveScene", buildJsonObject { put("sceneName", name) })
        refreshScenes()
    }

    suspend fun renameScene(oldName: String, newName: String) {
        ws.request(
            "SetSceneName",
            buildJsonObject {
                put("sceneName", oldName)
                put("newSceneName", newName)
            },
        )
        refreshScenes()
    }

    suspend fun setItemEnabled(item: SceneItem, enabled: Boolean) {
        val scene = _state.value.editScene ?: return
        ws.request(
            "SetSceneItemEnabled",
            buildJsonObject {
                put("sceneName", scene)
                put("sceneItemId", item.id)
                put("sceneItemEnabled", enabled)
            },
        )
        updateItem(item.id) { it.copy(enabled = enabled) }
    }

    suspend fun setItemLocked(item: SceneItem, locked: Boolean) {
        val scene = _state.value.editScene ?: return
        ws.request(
            "SetSceneItemLocked",
            buildJsonObject {
                put("sceneName", scene)
                put("sceneItemId", item.id)
                put("sceneItemLocked", locked)
            },
        )
        updateItem(item.id) { it.copy(locked = locked) }
    }

    /** delta +1 = visually up, -1 = visually down (index 0 is the bottom layer). */
    suspend fun moveItem(item: SceneItem, delta: Int) {
        val scene = _state.value.editScene ?: return
        val newIndex = item.index + delta
        if (newIndex < 0) return
        ws.request(
            "SetSceneItemIndex",
            buildJsonObject {
                put("sceneName", scene)
                put("sceneItemId", item.id)
                put("sceneItemIndex", newIndex)
            },
        )
        refreshSceneItems()
    }

    suspend fun removeSceneItem(item: SceneItem) {
        val scene = _state.value.editScene ?: return
        ws.request(
            "RemoveSceneItem",
            buildJsonObject {
                put("sceneName", scene)
                put("sceneItemId", item.id)
            },
        )
        refreshSceneItems()
    }

    suspend fun addSource(kind: String, name: String) {
        val scene = _state.value.editScene ?: error("No scene selected")
        ws.request(
            "CreateInput",
            buildJsonObject {
                put("sceneName", scene)
                put("inputName", name)
                put("inputKind", kind)
            },
        )
        refreshInputs()
        refreshSceneItems()
    }

    // ------------------------------------------------------------------ controls: source settings & filters

    suspend fun getInputSettings(inputName: String): Pair<String, JsonObject> {
        val resp = ws.request("GetInputSettings", buildJsonObject { put("inputName", inputName) })
        val settingsObj = resp.obj("inputSettings") ?: JsonObject(emptyMap())
        return (resp.str("inputKind") ?: "") to settingsObj
    }

    suspend fun setInputSettings(inputName: String, newSettings: JsonObject) {
        ws.request(
            "SetInputSettings",
            buildJsonObject {
                put("inputName", inputName)
                put("inputSettings", newSettings)
                put("overlay", true)
            },
        )
    }

    suspend fun getFilters(sourceName: String): List<SourceFilter> {
        val resp = ws.request("GetSourceFilterList", buildJsonObject { put("sourceName", sourceName) })
        return resp.arr("filters").map(Protocol::parseFilter)
    }

    suspend fun getFilterKinds(): List<String> {
        val resp = ws.request("GetSourceFilterKindList")
        return resp.strList("filterKinds").sorted()
    }

    suspend fun getFilterSettings(sourceName: String, filterName: String): JsonObject {
        val resp = ws.request(
            "GetSourceFilter",
            buildJsonObject {
                put("sourceName", sourceName)
                put("filterName", filterName)
            },
        )
        return resp.obj("filterSettings") ?: JsonObject(emptyMap())
    }

    suspend fun setFilterSettings(sourceName: String, filterName: String, newSettings: JsonObject) {
        ws.request(
            "SetSourceFilterSettings",
            buildJsonObject {
                put("sourceName", sourceName)
                put("filterName", filterName)
                put("filterSettings", newSettings)
                put("overlay", true)
            },
        )
    }

    suspend fun setFilterEnabled(sourceName: String, filterName: String, enabled: Boolean) {
        ws.request(
            "SetSourceFilterEnabled",
            buildJsonObject {
                put("sourceName", sourceName)
                put("filterName", filterName)
                put("filterEnabled", enabled)
            },
        )
    }

    suspend fun removeFilter(sourceName: String, filterName: String) {
        ws.request(
            "RemoveSourceFilter",
            buildJsonObject {
                put("sourceName", sourceName)
                put("filterName", filterName)
            },
        )
    }

    suspend fun addFilter(sourceName: String, filterName: String, filterKind: String) {
        ws.request(
            "CreateSourceFilter",
            buildJsonObject {
                put("sourceName", sourceName)
                put("filterName", filterName)
                put("filterKind", filterKind)
            },
        )
    }

    // ------------------------------------------------------------------ controls: audio

    suspend fun setInputVolumeDb(name: String, db: Float) {
        val clamped = db.coerceIn(-100f, 26f)
        volumeDb[name] = clamped
        updateMixer(name) { it.copy(volumeDb = clamped) }
        ws.request(
            "SetInputVolume",
            buildJsonObject {
                put("inputName", name)
                put("inputVolumeDb", clamped.toDouble())
            },
        )
    }

    suspend fun setMuted(name: String, muted: Boolean) {
        muteMap[name] = muted
        updateMixer(name) { it.copy(muted = muted) }
        ws.request(
            "SetInputMute",
            buildJsonObject {
                put("inputName", name)
                put("inputMuted", muted)
            },
        )
    }

    suspend fun cycleMonitor(name: String) {
        val current = monitorMap[name] ?: "OBS_MONITORING_TYPE_NONE"
        val next = when (current) {
            "OBS_MONITORING_TYPE_NONE" -> "OBS_MONITORING_TYPE_MONITOR_ONLY"
            "OBS_MONITORING_TYPE_MONITOR_ONLY" -> "OBS_MONITORING_TYPE_MONITOR_AND_OUTPUT"
            else -> "OBS_MONITORING_TYPE_NONE"
        }
        monitorMap[name] = next
        updateMixer(name) { it.copy(monitor = next) }
        ws.request(
            "SetInputAudioMonitorType",
            buildJsonObject {
                put("inputName", name)
                put("monitorType", next)
            },
        )
    }

    // ------------------------------------------------------------------ controls: outputs

    suspend fun startStream() = ws.request("StartStream")
    suspend fun stopStream() = ws.request("StopStream")

    suspend fun startRecord() = ws.request("StartRecord")
    suspend fun stopRecord() = ws.request("StopRecord")
    suspend fun pauseRecord() = ws.request("PauseRecord")
    suspend fun resumeRecord() = ws.request("ResumeRecord")

    suspend fun startReplayBuffer() = ws.request("StartReplayBuffer")
    suspend fun stopReplayBuffer() = ws.request("StopReplayBuffer")
    suspend fun saveReplayBuffer() = ws.request("SaveReplayBuffer")

    suspend fun startVirtualCam() = ws.request("StartVirtualCam")
    suspend fun stopVirtualCam() = ws.request("StopVirtualCam")

    suspend fun setStudioMode(enabled: Boolean) {
        ws.request(
            "SetStudioModeEnabled",
            buildJsonObject { put("studioModeEnabled", enabled) },
        )
        _state.update { it.copy(studioMode = enabled) }
        refreshSceneItems()
    }

    suspend fun triggerTransition() = ws.request("TriggerStudioModeTransition")

    suspend fun setTransition(name: String) {
        ws.request("SetCurrentSceneTransition", buildJsonObject { put("transitionName", name) })
        _state.update { it.copy(currentTransition = name) }
    }

    suspend fun setTransitionDuration(durationMs: Int) {
        ws.request(
            "SetCurrentSceneTransitionDuration",
            buildJsonObject { put("transitionDuration", durationMs) },
        )
        _state.update { it.copy(transitionDurationMs = durationMs) }
    }

    /** Toggles used from the widget and quick settings tile (no UI to show errors). */
    fun externalToggleRecord() {
        scope.launch {
            runCatching {
                if (_state.value.record.active) stopRecord() else startRecord()
            }.onFailure { _alerts.tryEmit(ObsAlert.RequestFailed(it.message ?: "Record toggle failed")) }
        }
    }

    fun externalToggleStream() {
        scope.launch {
            runCatching {
                if (_state.value.stream.active) stopStream() else startStream()
            }.onFailure { _alerts.tryEmit(ObsAlert.RequestFailed(it.message ?: "Stream toggle failed")) }
        }
    }

    // ------------------------------------------------------------------ preview

    fun setPreviewMode(mode: PreviewMode) {
        scope.launch {
            settings.setPreviewMode(mode)
            startPreview()
        }
    }

    fun restartPreview() {
        scope.launch { startPreview() }
    }

    private fun startPreview() {
        previewJob?.cancel()
        ndiEngine?.stop()
        ndiEngine = null
        _previewFrame.value = null
        previewJob = scope.launch {
            when (settings.previewMode.first()) {
                PreviewMode.OFF -> Unit

                PreviewMode.SCREENSHOT -> screenshotLoop()

                PreviewMode.NDI -> {
                    if (BuildConfig.HAS_NDI) {
                        val filter = settings.ndiSourceFilter.first()
                        var extraIps = settings.ndiExtraIps.first()
                            // Ignore half-typed garbage; keep only IPv4-looking tokens.
                            .split(',')
                            .map { it.trim() }
                            .filter { it.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) }
                            .joinToString(",")
                        if (extraIps.isBlank() && isEmulator()) {
                            // The emulator's NAT drops LAN broadcast/mDNS, so
                            // query the host alias directly.
                            extraIps = "10.0.2.2"
                        }
                        val engine = NdiPreviewEngine(
                            context = app,
                            sourceFilter = filter,
                            extraIps = extraIps,
                            onFrame = { frame -> _previewFrame.value = frame },
                            onError = { msg -> _alerts.tryEmit(ObsAlert.Info(msg)) },
                        )
                        ndiEngine = engine
                        engine.start(this)
                        // Keep this job alive while NDI runs; engine stops in endSession().
                        while (isActive && ndiEngine != null) delay(1_000)
                    } else {
                        _alerts.tryEmit(
                            ObsAlert.Info("NDI needs a build with the NDI SDK — using screenshot polling instead"),
                        )
                        screenshotLoop()
                    }
                }
            }
        }
    }

    /**
     * obs-websocket returns screenshot data as a data URI
     * (`data:image/jpg;base64,...`) on some builds and as bare base64 on others.
     * The raw base64 may also be unpadded, so normalize both.
     */
    private fun decodeImageData(data: String): ByteArray {
        val b64 = data.substringAfter(',', data)
        val padded = b64 + "=".repeat((4 - b64.length % 4) % 4)
        return Base64.getDecoder().decode(padded)
    }

    private fun isEmulator(): Boolean {
        val fp = Build.FINGERPRINT.lowercase()
        return fp.startsWith("generic") || fp.contains("emulator") ||
            Build.MODEL.contains("Emulator", ignoreCase = true) ||
            Build.MODEL.contains("Android SDK", ignoreCase = true) ||
            Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
            Build.HARDWARE.contains("ranchu", ignoreCase = true)
    }

    private suspend fun screenshotLoop() {
        while (currentCoroutineContext().isActive) {
            try {
                val scene = _state.value.programScene
                if (scene == null) {
                    delay(1_000)
                    continue
                }
                val fps = settings.previewFps.first()
                val quality = settings.previewQuality.first()
                val width = settings.previewWidth.first()
                val resp = ws.request(
                    "GetSourceScreenshot",
                    buildJsonObject {
                        put("sourceName", scene)
                        put("imageFormat", "jpg")
                        put("imageWidth", width)
                        put("imageCompressionQuality", quality)
                    },
                )
                val b64 = resp.str("imageData")
                if (b64 != null) {
                    val bytes = decodeImageData(b64)
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bitmap != null) _previewFrame.value = bitmap.asImageBitmap()
                }
                delay((1_000L / fps.coerceIn(1, 10)))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                delay(2_000)
            }
        }
    }

    /** Saves a full-quality screenshot of the program output to Pictures/OBSRemote. */
    suspend fun saveProgramScreenshot(): String {
        val scene = _state.value.programScene ?: error("No program scene")
        val resp = ws.request(
            "GetSourceScreenshot",
            buildJsonObject {
                put("sourceName", scene)
                put("imageFormat", "jpg")
                put("imageWidth", 1920)
                put("imageCompressionQuality", 95)
            },
        )
        val b64 = resp.str("imageData") ?: error("OBS returned no image")
        val bytes = decodeImageData(b64)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "OBS_$stamp.jpg"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/OBSRemote",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = app.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values,
            ) ?: error("Could not create media entry")
            app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("Could not open output stream")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            app.contentResolver.update(uri, values, null, null)
            return uri.toString()
        }

        @Suppress("DEPRECATION")
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "OBSRemote",
        ).apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeBytes(bytes)
        MediaScannerConnection.scanFile(app, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
        return file.absolutePath
    }

    companion object {
        private val SPECIAL_CHANNELS = listOf("desktop1", "desktop2", "mic1", "mic2", "mic3", "mic4")
    }
}
