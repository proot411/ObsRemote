package com.wolfplayz.obsremote

import com.wolfplayz.obsremote.data.ws.Protocol
import com.wolfplayz.obsremote.data.ws.arr
import com.wolfplayz.obsremote.data.ws.bool
import com.wolfplayz.obsremote.data.ws.int
import com.wolfplayz.obsremote.data.ws.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ProtocolTest {

    @Test
    fun parseSceneItem_readsFieldsVerifiedFromObsWebsocketSource() {
        // Field names/shapes match obs-websocket's ArrayHelper::GetSceneItemList:
        // sourceType is the numeric obs_source_type (0=input, 1=scene).
        val json = buildJsonObject {
            put("sceneItemId", 42)
            put("sceneItemIndex", 3)
            put("sceneItemEnabled", true)
            put("sceneItemLocked", false)
            put("sourceName", "Window Capture")
            put("sourceType", 0)
            put("inputKind", "xcomposite_input")
        }
        val item = Protocol.parseSceneItem(json)
        assertEquals(42, item.id)
        assertEquals(3, item.index)
        assertTrue(item.enabled)
        assertFalse(item.locked)
        assertEquals("Window Capture", item.name)
        assertEquals("input", item.sourceType)
        assertEquals("xcomposite_input", item.inputKind)
    }

    @Test
    fun parseSceneItem_handlesSceneSourcesAndMissingFields() {
        val sceneJson = buildJsonObject {
            put("sceneItemId", 1)
            put("sceneName", "ignored")
            put("sourceName", "My Scene")
            put("sourceType", 1)
            put("isGroup", true)
        }
        val scene = Protocol.parseSceneItem(sceneJson)
        assertEquals("scene", scene.sourceType)
        assertEquals(true, scene.isGroup)
        assertNull(scene.inputKind)
        assertTrue(scene.enabled) // default when absent

        val bare = Protocol.parseSceneItem(buildJsonObject { put("sceneItemId", 7) })
        assertEquals(-0 + 7, bare.id)
        assertEquals("Unknown source", bare.name)
    }

    @Test
    fun parseInput_detectsAudioCapabilityFromCapsFlag() {
        // OBS_SOURCE_AUDIO == 1 << 1
        val audio = Protocol.parseInput(
            buildJsonObject {
                put("inputName", "Mic/Aux")
                put("inputUuid", "uuid-1")
                put("inputKind", "wasapi_input_capture")
                put("unversionedInputKind", "wasapi_input_capture")
                put("inputKindCaps", 3) // video | audio
            },
        )
        assertTrue(audio.isAudio)

        val videoOnly = Protocol.parseInput(
            buildJsonObject {
                put("inputName", "Image")
                put("inputKind", "image_source")
                put("inputKindCaps", 1) // video only
            },
        )
        assertFalse(videoOnly.isAudio)
    }

    @Test
    fun parseMeterLevels_readsMagnitudeAndPeakTriplets() {
        val json = buildJsonObject {
            put("inputName", "Desktop Audio")
            put("inputUuid", "u")
            put(
                "inputLevelsMul",
                kotlinx.serialization.json.buildJsonArray {
                    add(kotlinx.serialization.json.buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive(0.5))
                        add(kotlinx.serialization.json.JsonPrimitive(0.7))
                        add(kotlinx.serialization.json.JsonPrimitive(0.7))
                    })
                    add(kotlinx.serialization.json.buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive(0.1))
                        add(kotlinx.serialization.json.JsonPrimitive(0.2))
                        add(kotlinx.serialization.json.JsonPrimitive(0.2))
                    })
                },
            )
        }
        val (name, levels) = Protocol.parseMeterLevels(json)!!
        assertEquals("Desktop Audio", name)
        assertEquals(2, levels.size)
        assertEquals(0.5f, levels[0][0], 0.0001f)
        assertEquals(0.7f, levels[0][1], 0.0001f)
    }

    @Test
    fun mulToDb_convertsLinearToDecibels() {
        assertEquals(0f, Protocol.mulToDb(1f), 0.01f)
        assertEquals(-20f, Protocol.mulToDb(0.1f), 0.01f)
        assertEquals(-60f, Protocol.mulToDb(0f), 0.01f)
        assertEquals(-60f, Protocol.mulToDb(0.000001f), 0.01f) // clamped
    }

    @Test
    fun jsonHelpers_tolerateMissingAndNullFields() {
        val obj: JsonObject = buildJsonObject {
            put("name", "test")
            put("count", 5)
            put("flag", true)
            put("nothing", kotlinx.serialization.json.JsonNull)
        }
        assertEquals("test", obj.str("name"))
        assertEquals(5, obj.int("count"))
        assertEquals(true, obj.bool("flag"))
        assertNull(obj.str("missing"))
        assertNull(obj.str("nothing")) // explicit JSON null
        assertEquals(0, obj.arr("missing").size)
    }

    @Test
    fun parseSceneAndFilter() {
        val scene = Protocol.parseScene(buildJsonObject { put("sceneName", "Main") })
        assertEquals("Main", scene.name)

        val filter = Protocol.parseFilter(
            buildJsonObject {
                put("filterName", "Color Correction")
                put("filterKind", "color_filter_v2")
                put("filterEnabled", false)
                put("filterIndex", 1)
            },
        )
        assertEquals("Color Correction", filter.name)
        assertFalse(filter.enabled)
        assertTrue(abs(1 - filter.index) == 0)
    }
}
