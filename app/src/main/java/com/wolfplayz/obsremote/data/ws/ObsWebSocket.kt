package com.wolfplayz.obsremote.data.ws

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class WsState { DISCONNECTED, CONNECTING, IDENTIFIED, FAILED }

data class ObsEvent(val type: String, val data: JsonObject)

class ObsException(message: String, val code: Int = -1) : Exception(message)

class RequestResponse(
    val success: Boolean,
    val code: Int,
    val comment: String?,
    val data: JsonObject,
)

/**
 * Minimal obs-websocket v5 client: Hello/Identify handshake with auth,
 * request/response correlation by requestId, and an event stream.
 */
class ObsWebSocket {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .build()

    private val _events = MutableSharedFlow<ObsEvent>(
        extraBufferCapacity = 2048,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<ObsEvent> = _events.asSharedFlow()

    private val _state = MutableStateFlow(WsState.DISCONNECTED)
    val state: StateFlow<WsState> = _state.asStateFlow()

    private var ws: WebSocket? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<RequestResponse>>()

    /** Subscribes to all normal events plus the high-volume InputVolumeMeters event. */
    private val eventSubscriptions: Int = ALL_EVENTS or (1 shl 16)

    /**
     * Connects and completes the obs-websocket handshake.
     * @throws Exception on timeout, connection failure or auth failure.
     */
    suspend fun connect(host: String, port: Int, password: String, timeoutMs: Long = 10_000) {
        _state.value = WsState.CONNECTING
        withTimeout(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val resumed = AtomicBoolean(false)
                fun resumeOnce(block: () -> Unit) {
                    if (resumed.compareAndSet(false, true)) block()
                }
                val request = Request.Builder()
                    .url("ws://$host:$port")
                    .build()
                val listener = object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        try {
                            handleMessage(text, password, webSocket) { resumeOnce { cont.resume(Unit) } }
                        } catch (e: Throwable) {
                            resumeOnce { cont.resumeWithException(e) }
                        }
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        onMessage(webSocket, bytes.utf8())
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        failAllPending(t.message ?: "Connection failed")
                        resumeOnce {
                            _state.value = WsState.FAILED
                            cont.resumeWithException(
                                ObsException(t.message ?: "Connection failed"),
                            )
                        }
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        handleClosed()
                    }
                }
                ws = client.newWebSocket(request, listener)
                cont.invokeOnCancellation { webSocketQuietClose() }
            }
        }
    }

    private fun handleMessage(
        text: String,
        password: String,
        webSocket: WebSocket,
        onIdentified: () -> Unit,
    ) {
        val root = Protocol.json.parseToJsonElement(text) as? JsonObject ?: return
        val op = root.int("op") ?: return
        val d = root.obj("d") ?: JsonObject(emptyMap())
        when (op) {
            OP_HELLO -> {
                val auth = d.obj("authentication")
                val identify = buildJsonObject {
                    put("op", OP_IDENTIFY)
                    putJsonObject("d") {
                        put("rpcVersion", 1)
                        put("eventSubscriptions", eventSubscriptions)
                        if (auth != null && password.isNotEmpty()) {
                            val salt = auth.str("salt") ?: ""
                            val challenge = auth.str("challenge") ?: ""
                            put("authentication", Protocol.buildAuthString(password, salt, challenge))
                        }
                    }
                }
                webSocket.send(identify.toString())
            }

            OP_IDENTIFIED -> {
                _state.value = WsState.IDENTIFIED
                onIdentified()
            }

            OP_EVENT -> {
                val type = d.str("eventType") ?: return
                val data = d.obj("eventData") ?: JsonObject(emptyMap())
                _events.tryEmit(ObsEvent(type, data))
            }

            OP_REQUEST_RESPONSE -> {
                val requestId = d.str("requestId") ?: return
                val status = d.obj("requestStatus")
                val success = status?.bool("result") ?: false
                val code = status?.int("code") ?: 0
                val comment = status?.str("comment")
                val responseData = d.obj("responseData") ?: JsonObject(emptyMap())
                pending.remove(requestId)?.complete(
                    RequestResponse(success, code, comment, responseData),
                )
            }
        }
    }

    private fun handleClosed() {
        _state.value = if (_state.value == WsState.CONNECTING) WsState.FAILED else WsState.DISCONNECTED
        failAllPending("Connection closed")
    }

    private fun failAllPending(reason: String) {
        val iterator = pending.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            entry.value.complete(RequestResponse(false, -1, reason, JsonObject(emptyMap())))
            iterator.remove()
        }
    }

    /** Sends a request and suspends until its response arrives. */
    suspend fun request(type: String, data: JsonObject? = null): JsonObject {
        val socket = ws ?: throw ObsException("Not connected")
        if (_state.value != WsState.IDENTIFIED) throw ObsException("Not identified")
        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<RequestResponse>()
        pending[requestId] = deferred
        val message = buildJsonObject {
            put("op", OP_REQUEST)
            putJsonObject("d") {
                put("requestType", type)
                put("requestId", requestId)
                if (data != null) put("requestData", data)
            }
        }
        if (!socket.send(message.toString())) {
            pending.remove(requestId)
            throw ObsException("Send failed")
        }
        val response = try {
            withTimeout(20_000) { deferred.await() }
        } catch (e: Throwable) {
            pending.remove(requestId)
            throw ObsException("Timeout waiting for $type")
        }
        if (!response.success) {
            throw ObsException(
                response.comment ?: "Request $type failed",
                response.code,
            )
        }
        return response.data
    }

    fun disconnect() {
        webSocketQuietClose()
        handleClosed()
        _state.value = WsState.DISCONNECTED
    }

    private fun webSocketQuietClose() {
        try {
            ws?.close(1000, "client disconnect")
        } catch (_: Exception) {
        }
        ws = null
    }

    companion object {
        const val OP_HELLO = 0
        const val OP_IDENTIFY = 1
        const val OP_IDENTIFIED = 2
        const val OP_EVENT = 5
        const val OP_REQUEST = 6
        const val OP_REQUEST_RESPONSE = 7

        /** General|Config|Scenes|Inputs|Transitions|Filters|Outputs|SceneItems|MediaInputs|Vendors|Ui|Canvases */
        const val ALL_EVENTS = (1 shl 12) - 1
    }
}
