package com.wolfplayz.obsremote.data.ws

import com.wolfplayz.obsremote.data.model.MixerChannel
import com.wolfplayz.obsremote.data.model.ObsInput
import com.wolfplayz.obsremote.data.model.ObsScene
import com.wolfplayz.obsremote.data.model.SceneItem
import com.wolfplayz.obsremote.data.model.SourceFilter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.security.MessageDigest
import java.util.Base64

/** obs-websocket v5 protocol helpers: JSON access, auth string, parsers. */
object Protocol {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    /** Base64(SHA256(input)) — building block of the obs-websocket auth string. */
    fun sha256Base64(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest)
    }

    /**
     * From the obs-websocket docs:
     *  1. base64_secret = base64(sha256(password + salt))
     *  2. authentication = base64(sha256(base64_secret + challenge))
     */
    fun buildAuthString(password: String, salt: String, challenge: String): String {
        val secret = sha256Base64(password + salt)
        return sha256Base64(secret + challenge)
    }

    // ---------------------------------------------------------------- parsers

    /**
     * Scene item objects from GetSceneItemList. Field names verified against
     * obs-websocket's ArrayHelper::GetSceneItemList (sourceName, sourceType as
     * obs_source_type number: 0=input, 1=scene).
     */
    fun parseSceneItem(o: JsonObject): SceneItem {
        val typeNum = o.int("sourceType")
        val sourceType = when (typeNum) {
            0 -> "input"
            1 -> "scene"
            else -> o.str("sourceType") ?: "input"
        }
        return SceneItem(
            id = o.int("sceneItemId") ?: -1,
            name = o.str("sourceName") ?: "Unknown source",
            sourceType = sourceType,
            inputKind = o.str("inputKind"),
            isGroup = o.bool("isGroup"),
            enabled = o.bool("sceneItemEnabled") ?: true,
            locked = o.bool("sceneItemLocked") ?: false,
            index = o.int("sceneItemIndex") ?: 0,
        )
    }

    fun parseInput(o: JsonObject): ObsInput = ObsInput(
        name = o.str("inputName") ?: "",
        uuid = o.str("inputUuid") ?: "",
        kind = o.str("inputKind") ?: o.str("unversionedInputKind") ?: "",
        unversionedKind = o.str("unversionedKind") ?: o.str("unversionedInputKind") ?: "",
        caps = o.int("inputKindCaps") ?: 0,
    )

    fun parseScene(o: JsonObject): ObsScene = ObsScene(
        name = o.str("sceneName") ?: "",
        isGroup = o.bool("isGroup") ?: false,
    )

    fun parseFilter(o: JsonObject): SourceFilter = SourceFilter(
        name = o.str("filterName") ?: "Filter",
        kind = o.str("filterKind") ?: "",
        enabled = o.bool("filterEnabled") ?: true,
        index = o.int("filterIndex") ?: 0,
    )

    /**
     * InputVolumeMeters event entry:
     * { inputName, inputUuid, inputLevelsMul: [[magnitude, peak, peak], ...] }
     */
    fun parseMeterLevels(o: JsonObject): Pair<String, List<List<Float>>>? {
        val name = o.str("inputName") ?: return null
        val channels = (o.get("inputLevelsMul") as? JsonArray)?.mapNotNull { ch ->
            (ch as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull?.toFloat() }
                ?.takeIf { it.isNotEmpty() }
        } ?: emptyList()
        return name to channels
    }

    /** dB from a linear mul value, clamped to the -60..0 display range. */
    fun mulToDb(mul: Float): Float {
        if (mul <= 0f) return -60f
        val db = (20.0 * kotlin.math.log10(mul.toDouble())).toFloat()
        return db.coerceIn(-60f, 0f)
    }

    fun dbToMul(db: Float): Float =
        if (db <= -100f) 0f else Math.pow(10.0, db / 20.0).toFloat()

}

// ---------------------------------------------------------------- JSON helpers (top-level so they can be imported)

fun JsonObject.str(key: String): String? = get(key)?.let {
    if (it is JsonNull) null else (it as? JsonPrimitive)?.contentOrNull
}

fun JsonObject.int(key: String): Int? = get(key)?.let {
    if (it is JsonNull) null else (it as? JsonPrimitive)?.intOrNull
}

fun JsonObject.long(key: String): Long? = get(key)?.let {
    if (it is JsonNull) null else (it as? JsonPrimitive)?.longOrNull
}

fun JsonObject.double(key: String): Double? = get(key)?.let {
    if (it is JsonNull) null else (it as? JsonPrimitive)?.doubleOrNull
}

fun JsonObject.bool(key: String): Boolean? = get(key)?.let {
    if (it is JsonNull) null else (it as? JsonPrimitive)?.booleanOrNull
}

fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject

fun JsonObject.arr(key: String): List<JsonObject> =
    (get(key) as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

fun JsonObject.strList(key: String): List<String> =
    (get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

fun JsonObject.merge(other: JsonObject): JsonObject = JsonObject(toMap() + other.toMap())
