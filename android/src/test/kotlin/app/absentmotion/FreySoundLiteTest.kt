package app.absentmotion

import app.absentmotion.audio.LiteTrack
import app.absentmotion.audio.gainAtMs
import app.absentmotion.audio.liteClips
import app.absentmotion.audio.liteNormalizeGain
import app.absentmotion.audio.liteTrack
import app.absentmotion.audio.withLiteDucking
import app.absentmotion.audio.withLiteFade
import app.absentmotion.audio.withLiteSilence
import app.absentmotion.audio.withLiteVolume
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreySoundLiteTest {
    private fun audio(id: Long, label: String, start: Int, end: Int) = Layer(
        XmlNode("audio", mapOf("id" to "$id", "label" to label, "startTime" to "$start", "endTime" to "$end", "src" to "file:///a$id.mp3")),
    )

    private fun sceneOf(vararg layers: Layer): Scene {
        val base = Scene.create("t", 1080, 1920, 30, 10000)
        return Scene(base.node.copy(children = layers.map { it.node }))
    }

    @Test
    fun clipsGroupByTrackAndOrderByStart() {
        val scene = sceneOf(
            audio(3, "musica tema", 0, 9000),
            audio(1, "voz principal", 500, 4000),
            audio(2, "whoosh", 1000, 1600),
            Layer(XmlNode("shape", mapOf("id" to "9", "startTime" to "0", "endTime" to "9000"))),
        )
        assertEquals(listOf(1L, 3L, 2L), scene.liteClips().map { it.id })
        assertEquals(LiteTrack.Voice, scene.liteClips()[0].liteTrack)
        assertEquals(LiteTrack.Sfx, scene.liteClips()[2].liteTrack)
    }

    @Test
    fun fadeRampsFromSilenceAndBack() {
        val clip = audio(1, "musica", 1000, 5000).withLiteVolume(0.8f).withLiteFade(500, 1000)
        assertEquals(0f, clip.gainAtMs(1000), 0.01f)
        assertEquals(0.8f, clip.gainAtMs(2000), 0.01f)
        assertEquals(0.4f, clip.gainAtMs(4500), 0.02f)
        assertEquals(0f, clip.gainAtMs(5000), 0.01f)
    }

    @Test
    fun silenceOnlyInsideTheRange() {
        val clip = audio(1, "voz", 0, 6000).withLiteSilence(2000, 3000)
        assertEquals(1f, clip.gainAtMs(1000), 0.01f)
        assertEquals(0f, clip.gainAtMs(2500), 0.01f)
        assertEquals(1f, clip.gainAtMs(4000), 0.01f)
    }

    @Test
    fun duckingLowersMusicUnderVoiceRanges() {
        val scene = sceneOf(audio(1, "musica", 0, 9000), audio(2, "voz", 2000, 4000))
        val ducked = scene.withLiteDucking(1, listOf(2000..4000))
        val music = ducked.layer(1)!!
        assertEquals(1f, music.gainAtMs(500), 0.01f)
        assertEquals(0.35f, music.gainAtMs(3000), 0.01f)
        assertEquals(1f, music.gainAtMs(6000), 0.01f)
    }

    @Test
    fun normalizeTargetsThePeakAndClamps() {
        assertEquals(1.78f, liteNormalizeGain(0.5f, 1f), 0.01f)
        assertEquals(5f, liteNormalizeGain(0.05f, 1f), 0.01f)
        assertEquals(1f, liteNormalizeGain(0f, 1f), 0.01f)
        assertTrue(liteNormalizeGain(2f, 1f) < 0.5f)
    }
}
