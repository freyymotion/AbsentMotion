package app.absentmotion

import app.absentmotion.library.BridgeMarkerType
import app.absentmotion.library.freySoundBridge
import app.absentmotion.library.parseFreySoundBridge
import app.absentmotion.library.toJson
import app.absentmotion.library.withBridgeMarkers
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreySoundBridgeTest {
    private val scene = Scene(
        XmlNode(
            "scene",
            mapOf("title" to "Bridge", "width" to "1080", "height" to "1920", "fps" to "30", "totalTime" to "5000"),
            listOf(
                XmlNode("media", mapOf("uri" to "file:///music/song.mp3", "filename" to "song.mp3", "type" to "audio/mpeg")),
                XmlNode("bookmark", mapOf("t" to "1500", "beat" to "1")),
                XmlNode("bookmark", mapOf("t" to "2500", "name" to "pop")),
                XmlNode("audio", mapOf("id" to "1", "startTime" to "1000", "endTime" to "5000", "src" to "file:///music/song.mp3")),
                XmlNode("shape", mapOf("id" to "2", "label" to "Hero", "startTime" to "2000", "endTime" to "3000")),
                XmlNode(
                    "text",
                    mapOf("id" to "3", "label" to "Caption 1", "startTime" to "3000", "endTime" to "3500"),
                    listOf(XmlNode("content", text = "FREY")),
                ),
            ),
        ),
    )

    @Test
    fun exportCarriesBeatSceneWordAndRelativeAudioTimes() {
        val layer = scene.layers.first { it.kind == "audio" }
        val bridge = scene.freySoundBridge(layer)!!
        assertEquals("song.mp3", bridge.audioName)
        assertEquals(
            listOf(BridgeMarkerType.Beat, BridgeMarkerType.Scene, BridgeMarkerType.Bookmark, BridgeMarkerType.Word),
            bridge.markers.map { it.type },
        )
        assertEquals(listOf(500, 1000, 1500, 2000), bridge.markers.map { it.audioMs })
        assertEquals("FREY", bridge.markers.last().label)
        val parsed = parseFreySoundBridge(bridge.toJson())!!
        assertEquals(bridge.markers, parsed.markers)
        assertTrue(bridge.toJson().contains("frey-motion/frey-sound-bridge"))
    }

    @Test
    fun importShiftsMarkersToSelectedAudioAndSkipsExisting() {
        val json = """
            {"schema":"frey-motion/frey-sound-bridge","version":1,
             "audio":{"fileName":"song.mp3","layerStartMs":1000},
             "markers":[
               {"type":"beat","timeMs":500},
               {"type":"word","timeMs":2000,"endMs":2500,"label":"FREY"},
               {"type":"scene","timeMs":1000,"label":"Hero"}
             ]}
        """.trimIndent()
        val bridge = parseFreySoundBridge(json)!!
        val layer = scene.layers.first { it.kind == "audio" }
        val (next, added) = scene.withBridgeMarkers(bridge, layer)
        assertEquals(2, added)
        assertEquals(listOf(1500, 2000, 2500, 3000), next.bookmarks)
        assertEquals(listOf(1500), next.beatTimes)
        assertEquals("FREY", next.bookmarkMarks.first { it.t == 3000 }.name)
    }

    @Test
    fun foreignOrEmptyJsonIsRefused() {
        assertNull(parseFreySoundBridge("{\"schema\":\"other\",\"markers\":[{\"timeMs\":1}]}"))
        assertNull(parseFreySoundBridge("{\"markers\":[]}"))
        assertNull(parseFreySoundBridge("not json"))
    }
}
