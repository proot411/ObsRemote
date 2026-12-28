package com.wolfplayz.obsremote

import com.wolfplayz.obsremote.data.ws.ObsException
import com.wolfplayz.obsremote.data.ws.ObsEvent
import com.wolfplayz.obsremote.data.ws.ObsWebSocket
import com.wolfplayz.obsremote.data.ws.Protocol
import com.wolfplayz.obsremote.data.ws.WsState
import com.wolfplayz.obsremote.data.ws.arr
import com.wolfplayz.obsremote.data.ws.int
import com.wolfplayz.obsremote.data.ws.obj
import com.wolfplayz.obsremote.data.ws.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * End-to-end test of the obs-websocket client against a scripted mock server:
 * Hello → Identify (with correct auth string) → Identified, then requests,
 * request errors and events.
 */
class ObsWebSocketMockTest {

    private lateinit var server: MockWebServer
    private var serverWebSocket: WebSocket? = null
    private var seenAuth: String? = null

    private val password = "supersecretpassword"
    private val salt = "lM1GncleQOaCu9lT1yeUZhFYnqhsLLP1G5lAGo3ixaI="
    private val challenge = "+IxH4CnCiqpX1rM9scsNynZzbOe4KhDeYcTNS3PDaeY="

    @Before
    fun setUp() {
        server = MockWebServer()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                serverWebSocket = webSocket
                webSocket.send(
                    """{"op":0,"d":{"rpcVersion":1,"negotiatedRpcVersion":1,"authentication":{"challenge":"$challenge","salt":"$salt"}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val root = Protocol.json.parseToJsonElement(text).jsonObject
                when (root.int("op")) {
                    1 -> {
                        val d = root.obj("d") ?: JsonObject(emptyMap())
                        seenAuth = d.str("authentication")
                        webSocket.send("""{"op":2,"d":{"negotiatedRpcVersion":1}}""")
                    }

                    6 -> {
                        val d = root.obj("d") ?: JsonObject(emptyMap())
                        val type = d.str("requestType") ?: return
                        val id = d.str("requestId") ?: return
                        when (type) {
                            "GetSceneList" -> webSocket.send(
                                """{"op":7,"d":{"requestType":"$type","requestId":"$id","requestStatus":{"result":true,"code":100},"responseData":{"currentProgramSceneName":"screen","currentPreviewSceneName":null,"scenes":[{"sceneName":"screen"},{"sceneName":"PNG"}]}}}""",
                            )

                            "Boom" -> webSocket.send(
                                """{"op":7,"d":{"requestType":"$type","requestId":"$id","requestStatus":{"result":false,"code":501,"comment":"Unknown request type"}}}""",
                            )

                            else -> webSocket.send(
                                """{"op":7,"d":{"requestType":"$type","requestId":"$id","requestStatus":{"result":true,"code":100}},"responseData":{}}""",
                            )
                        }
                    }
                }
            }
        }
        server.enqueue(MockResponse().withWebSocketUpgrade(listener))
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun handshakeSendsCorrectAuthStringAndIdentifies() = runBlocking {
        val client = ObsWebSocket()
        client.connect("127.0.0.1", server.port, password)

        assertEquals(WsState.IDENTIFIED, client.state.value)
        val expected = Protocol.buildAuthString(password, salt, challenge)
        assertEquals(expected, seenAuth)
        assertNotNull(seenAuth)

        client.disconnect()
        assertEquals(WsState.DISCONNECTED, client.state.value)
    }

    @Test
    fun requestReturnsResponseAndThrowsOnError() = runBlocking {
        val client = ObsWebSocket()
        client.connect("127.0.0.1", server.port, password)

        val response = client.request("GetSceneList")
        assertEquals("screen", response.str("currentProgramSceneName"))
        assertEquals(2, response.arr("scenes").size)

        try {
            client.request("Boom")
            fail("Expected ObsException for failed request")
        } catch (e: ObsException) {
            assertEquals(501, e.code)
            assertEquals("Unknown request type", e.message)
        }

        client.disconnect()
    }

    @Test
    fun eventsAreDeliveredToTheCollector() = runBlocking(Dispatchers.Default) {
        val client = ObsWebSocket()
        client.connect("127.0.0.1", server.port, password)

        val received = Channel<ObsEvent>(1)
        val collector = launch {
            client.events.collect { received.send(it) }
        }

        // The shared flow has no replay, so retry until the collector is subscribed.
        val event = withTimeout(5_000) {
            while (true) {
                serverWebSocket!!.send(
                    """{"op":5,"d":{"eventType":"CurrentProgramSceneChanged","eventData":{"sceneName":"PNG","sceneUuid":"abc"}}}""",
                )
                val result = runCatching { kotlinx.coroutines.withTimeoutOrNull(300) { received.receive() } }
                result.getOrNull()?.let { return@withTimeout it }
            }
            error("unreachable")
        }
        assertEquals("CurrentProgramSceneChanged", event.type)
        assertEquals("PNG", event.data.str("sceneName"))

        collector.cancel()
        client.disconnect()
    }

    @Test
    fun requestsFailFastWhenNotConnected() = runBlocking {
        val client = ObsWebSocket()
        try {
            client.request("GetSceneList")
            fail("Expected ObsException when not connected")
        } catch (e: ObsException) {
            // expected
        }
    }
}
