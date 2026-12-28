package com.wolfplayz.obsremote.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

enum class ConnStatus { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

enum class PreviewMode { OFF, SCREENSHOT, NDI }

@Serializable
data class ObsConnConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "OBS PC",
    val host: String = "",
    val port: Int = 4455,
    val password: String = "",
)

data class ObsScene(
    val name: String,
    val isGroup: Boolean = false,
)

data class SceneItem(
    val id: Int,
    val name: String,
    /** "input" or "scene" (obs_source_type as string) */
    val sourceType: String,
    val inputKind: String?,
    val isGroup: Boolean?,
    val enabled: Boolean,
    val locked: Boolean,
    val index: Int,
)

data class ObsInput(
    val name: String,
    val uuid: String,
    val kind: String,
    val unversionedKind: String,
    val caps: Int,
) {
    /** OBS_SOURCE_AUDIO == 1 << 1 */
    val isAudio: Boolean get() = caps and 0x2 != 0
}

/**
 * Timing anchor for a long-running output so the UI can tick a smooth timer
 * between authoritative status polls.
 */
data class OutputTiming(
    val active: Boolean = false,
    val baseMs: Long = 0,
    val sinceElapsed: Long? = null,
) {
    fun current(nowElapsed: Long): Long =
        if (active && sinceElapsed != null) baseMs + (nowElapsed - sinceElapsed) else baseMs
}

data class StreamInfo(
    val active: Boolean = false,
    val reconnecting: Boolean = false,
    val state: String = "OBS_WEBSOCKET_OUTPUT_STOPPED",
    val timing: OutputTiming = OutputTiming(),
    val bytes: Long = 0,
    val skippedFrames: Int = 0,
    val totalFrames: Int = 0,
    val timecode: String = "00:00:00.000",
)

data class RecordInfo(
    val active: Boolean = false,
    val paused: Boolean = false,
    val state: String = "OBS_WEBSOCKET_OUTPUT_STOPPED",
    val timing: OutputTiming = OutputTiming(),
    val bytes: Long = 0,
    val outputPath: String? = null,
)

data class ReplayInfo(
    val active: Boolean = false,
    val state: String = "OBS_WEBSOCKET_OUTPUT_STOPPED",
)

data class VcamInfo(
    val active: Boolean = false,
    val state: String = "OBS_WEBSOCKET_OUTPUT_STOPPED",
)

data class ObsStats(
    val cpuUsage: Float = 0f,
    val activeFps: Float = 0f,
    val memoryUsage: Float = 0f,
    val availableDiskSpace: Float = 0f,
    val renderSkippedFrames: Long = 0,
    val outputSkippedFrames: Long = 0,
)

data class MixerChannel(
    val name: String,
    val kind: String? = null,
    val volumeDb: Float = 0f,
    val muted: Boolean = false,
    /** OBS_MONITORING_TYPE_* */
    val monitor: String = "OBS_MONITORING_TYPE_NONE",
    /** per channel: [magnitude, peak, peak] in mul (0..1) */
    val levels: List<List<Float>> = emptyList(),
)

data class SourceFilter(
    val name: String,
    val kind: String,
    val enabled: Boolean,
    val index: Int,
)

sealed class ObsAlert {
    data class RecordStopped(val path: String?) : ObsAlert()
    data object StreamStopped : ObsAlert()
    data object ConnectionLost : ObsAlert()
    data object ConnectionRestored : ObsAlert()
    data class RequestFailed(val message: String) : ObsAlert()
    data class Info(val message: String) : ObsAlert()
}

data class ObsState(
    val status: ConnStatus = ConnStatus.DISCONNECTED,
    val error: String? = null,
    val host: String = "",
    val obsVersion: String = "",
    val websocketVersion: String = "",
    val scenes: List<ObsScene> = emptyList(),
    val programScene: String? = null,
    val previewScene: String? = null,
    val sceneItems: List<SceneItem> = emptyList(),
    val inputs: List<ObsInput> = emptyList(),
    val inputKinds: List<String> = emptyList(),
    /** special input channel -> input name (desktop1, mic1, ...) */
    val specialInputs: Map<String, String> = emptyMap(),
    val mixer: List<MixerChannel> = emptyList(),
    val stream: StreamInfo = StreamInfo(),
    val record: RecordInfo = RecordInfo(),
    val replay: ReplayInfo = ReplayInfo(),
    val vcam: VcamInfo = VcamInfo(),
    val studioMode: Boolean = false,
    val transitionKinds: List<String> = emptyList(),
    val currentTransition: String? = null,
    val transitionDurationMs: Int? = null,
    val stats: ObsStats = ObsStats(),
) {
    /** The scene whose sources are shown/edited (preview scene while studio mode is on). */
    val editScene: String?
        get() = if (studioMode) previewScene ?: programScene else programScene

    val connected: Boolean get() = status == ConnStatus.CONNECTED
}
