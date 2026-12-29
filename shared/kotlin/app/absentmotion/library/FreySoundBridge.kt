package app.absentmotion.library

import app.absentmotion.audio.soundUri
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.content
import app.absentmotion.model.mediaName
import org.json.JSONArray
import org.json.JSONObject

enum class BridgeMarkerType { Beat, Scene, Word, Bookmark }

data class BridgeMarker(
    val type: BridgeMarkerType,
    val timelineMs: Int,
    val audioMs: Int,
    val endMs: Int? = null,
    val label: String = "",
    val colour: String? = null,
)

data class FreySoundBridge(
    val audioName: String,
    val audioMime: String,
    val layerStartMs: Int,
    val layerEndMs: Int,
    val markers: List<BridgeMarker>,
)

const val FREY_SOUND_BRIDGE_SCHEMA = "frey-motion/frey-sound-bridge"
const val FREY_SOUND_BRIDGE_VERSION = 1
const val FREY_SOUND_MARKERS_EXTENSION = "frey-markers.json"

fun Scene.freySoundBridge(layer: Layer): FreySoundBridge? {
    val uri = layer.soundUri ?: return null
    val media = media(uri)
    val marks = ArrayList<BridgeMarker>()
    fun add(type: BridgeMarkerType, timelineMs: Int, endMs: Int? = null, label: String = "", colour: String? = null) {
        if (timelineMs < 0) return
        marks += BridgeMarker(type, timelineMs, timelineMs - layer.startTime, endMs, label.take(120), colour)
    }
    bookmarkMarks.forEach { mark ->
        add(if (mark.beat) BridgeMarkerType.Beat else BridgeMarkerType.Bookmark, mark.t, label = mark.name, colour = mark.colour)
    }
    layers.filter { !it.hidden && it.kind != "audio" }.forEach { visual ->
        if (visual.kind == "text" && visual.content.isNotBlank()) {
            add(BridgeMarkerType.Word, visual.startTime, visual.endTime, visual.content.trim())
        } else {
            add(BridgeMarkerType.Scene, visual.startTime, visual.endTime, visual.label)
        }
    }
    val deduped = marks.distinctBy { listOf(it.type, it.timelineMs, it.label) }
        .sortedWith(compareBy<BridgeMarker> { it.timelineMs }.thenBy { it.type.ordinal }.thenBy { it.label })
    return FreySoundBridge(
        audioName = mediaName(uri),
        audioMime = media?.type?.takeIf { it.isNotBlank() } ?: "audio/*",
        layerStartMs = layer.startTime,
        layerEndMs = layer.endTime,
        markers = deduped,
    )
}

fun FreySoundBridge.toJson(): String {
    val markerArray = JSONArray()
    markers.forEach { marker ->
        markerArray.put(
            JSONObject()
                .put("type", marker.type.name.lowercase())
                .put("timeMs", marker.audioMs)
                .put("timelineMs", marker.timelineMs)
                .apply {
                    marker.endMs?.let { put("endMs", it - layerStartMs); put("timelineEndMs", it) }
                    if (marker.label.isNotBlank()) put("label", marker.label)
                    marker.colour?.let { put("color", it) }
                },
        )
    }
    return JSONObject()
        .put("schema", FREY_SOUND_BRIDGE_SCHEMA)
        .put("version", FREY_SOUND_BRIDGE_VERSION)
        .put("source", "Frey Motion")
        .put("target", "FREY SOUND")
        .put(
            "audio",
            JSONObject()
                .put("fileName", audioName)
                .put("mime", audioMime)
                .put("layerStartMs", layerStartMs)
                .put("layerEndMs", layerEndMs),
        )
        .put("markers", markerArray)
        .toString(2)
}

fun parseFreySoundBridge(text: String): FreySoundBridge? = runCatching {
    val root = JSONObject(text.removePrefix("\uFEFF"))
    val schema = root.optString("schema")
    if (schema.isNotBlank() && schema != FREY_SOUND_BRIDGE_SCHEMA) return null
    val audio = root.optJSONObject("audio") ?: JSONObject()
    val layerStart = audio.optInt("layerStartMs", root.optInt("layerStartMs", 0))
    val array = root.optJSONArray("markers") ?: root.optJSONArray("items") ?: return null
    val markers = ArrayList<BridgeMarker>()
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        val type = when (item.optString("type", item.optString("kind", "bookmark")).lowercase()) {
            "beat", "batida" -> BridgeMarkerType.Beat
            "scene", "cut", "cena", "corte" -> BridgeMarkerType.Scene
            "word", "caption", "palavra", "legenda" -> BridgeMarkerType.Word
            else -> BridgeMarkerType.Bookmark
        }
        val audioMs = when {
            item.has("timeMs") -> item.optInt("timeMs", Int.MIN_VALUE)
            item.has("atMs") -> item.optInt("atMs", Int.MIN_VALUE)
            item.has("startMs") -> item.optInt("startMs", Int.MIN_VALUE)
            item.has("ms") -> item.optInt("ms", Int.MIN_VALUE)
            else -> Int.MIN_VALUE
        }
        if (audioMs == Int.MIN_VALUE || audioMs < -layerStart) continue
        val timelineMs = if (item.has("timelineMs")) item.optInt("timelineMs", layerStart + audioMs) else layerStart + audioMs
        if (timelineMs < 0) continue
        val endMs = when {
            item.has("timelineEndMs") -> item.optInt("timelineEndMs", -1).takeIf { it >= timelineMs }
            item.has("endMs") -> (layerStart + item.optInt("endMs", -1)).takeIf { it >= timelineMs }
            else -> null
        }
        val label = listOf("label", "name", "text").firstNotNullOfOrNull { key ->
            item.optString(key).trim().takeIf { it.isNotEmpty() }
        }.orEmpty().take(120)
        val colour = listOf("color", "colour").firstNotNullOfOrNull { key ->
            item.optString(key).trim().takeIf { it.isNotEmpty() }
        }
        markers += BridgeMarker(type, timelineMs, audioMs, endMs, label, colour)
    }
    if (markers.isEmpty()) return null
    FreySoundBridge(
        audioName = audio.optString("fileName", audio.optString("name", "")),
        audioMime = audio.optString("mime", "audio/*"),
        layerStartMs = layerStart,
        layerEndMs = audio.optInt("layerEndMs", root.optInt("layerEndMs", layerStart)),
        markers = markers.distinctBy { listOf(it.type, it.timelineMs, it.label) }
            .sortedWith(compareBy<BridgeMarker> { it.timelineMs }.thenBy { it.type.ordinal }),
    )
}.getOrNull()

fun Scene.withBridgeMarkers(bridge: FreySoundBridge, audioLayer: Layer? = null): Pair<Scene, Int> {
    val shift = if (audioLayer == null) 0 else audioLayer.startTime - bridge.layerStartMs
    val existing = bookmarkMarks.associateBy { it.t }
    val additions = bridge.markers.mapNotNull { marker ->
        val at = marker.timelineMs + shift
        if (at < 0 || at in existing) return@mapNotNull null
        XmlNode(
            "bookmark",
            buildMap {
                put("t", "$at")
                if (marker.type == BridgeMarkerType.Beat) put("beat", "1")
                val label = when {
                    marker.label.isNotBlank() -> marker.label
                    marker.type == BridgeMarkerType.Scene -> "Cena"
                    marker.type == BridgeMarkerType.Word -> "Palavra"
                    else -> ""
                }
                if (label.isNotBlank()) put("name", label.take(40))
                marker.colour?.let { put("color", it) }
            },
        )
    }.distinctBy { it["t"] }
    if (additions.isEmpty()) return this to 0
    val kept = node.children.filter { it.name != "bookmark" }
    val all = (node.children.filter { it.name == "bookmark" } + additions)
        .sortedBy { it["t"]?.toIntOrNull() ?: 0 }
    val index = kept.indexOfFirst { it.name in Scene.LAYER_TAGS }.let { if (it < 0) kept.size else it }
    return Scene(node.copy(children = kept.take(index) + all + kept.drop(index))) to additions.size
}
