package app.absentmotion.audio

import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.finiteFloat
import app.absentmotion.model.formatFloats
import app.absentmotion.model.isKeyframed
import app.absentmotion.model.keyframes
import app.absentmotion.model.valueAt
import app.absentmotion.model.withKeyframes
import kotlin.math.abs

enum class LiteTrack { Voice, Music, Sfx, Video }

val Layer.isLiteClip: Boolean get() = soundUri != null && !hidden

val Layer.liteTrack: LiteTrack
    get() {
        if (kind != "audio") return LiteTrack.Video
        val name = label.lowercase()
        return when {
            listOf("voz", "voice", "locu", "narra", "fala", "vocal").any { it in name } -> LiteTrack.Voice
            listOf("sfx", "efeito", "whoosh", "click", "pop", "impact", "riser", "hit").any { it in name } -> LiteTrack.Sfx
            endTime - startTime <= 3000 -> LiteTrack.Sfx
            else -> LiteTrack.Music
        }
    }

fun Scene.liteClips(): List<Layer> = layers.filter { it.isLiteClip }
    .sortedWith(compareBy({ it.liteTrack.ordinal }, { it.startTime }, { it.id }))

fun Layer.gainAtMs(timeMs: Int): Float {
    val length = (endTime - startTime).coerceAtLeast(1).toFloat()
    return copy(t = (timeMs - startTime) / length).gain.coerceIn(0f, MAX_GAIN)
}

private fun Layer.withGainKeys(points: List<Pair<Float, Float>>): Layer {
    val length = (endTime - startTime).coerceAtLeast(1).toFloat()
    val sorted = points.map { (ms, gain) -> ((ms - startTime) / length).coerceIn(0f, 1f) to gain.coerceIn(0f, MAX_GAIN) }
        .sortedBy { it.first }
    val merged = mutableListOf<Pair<Float, Float>>()
    for (point in sorted) {
        if (merged.isNotEmpty() && abs(merged.last().first - point.first) < 0.0005f) merged[merged.lastIndex] = point
        else merged += point
    }
    if (merged.size == 1) {
        val node = (element(GainRef) ?: XmlNode("gain")).copy(children = emptyList())
            .copy(attrs = mapOf("value" to formatFloats(floatArrayOf(merged[0].second))))
        return withElement(GainRef, node)
    }
    val base = element(GainRef) ?: XmlNode("gain")
    val keys = merged.map { (t, gain) -> Keyframe(t, formatFloats(floatArrayOf(gain))) }
    return withElement(GainRef, base.withKeyframes(keys))
}

private fun Layer.gainPoints(): List<Pair<Float, Float>> {
    val element = element(GainRef)
    if (element == null || !element.isKeyframed) return listOf(startTime.toFloat() to gain, endTime.toFloat() to gain)
    val length = (endTime - startTime).coerceAtLeast(1).toFloat()
    return element.keyframes.map { key ->
        (startTime + key.t.coerceIn(0f, 1f) * length) to (key.v.finiteFloat() ?: 1f).coerceIn(0f, MAX_GAIN)
    }
}

fun Layer.withLiteVolume(gain: Float): Layer = withGainKeys(listOf(startTime.toFloat() to gain))

fun Layer.withLiteFade(fadeInMs: Int, fadeOutMs: Int): Layer {
    val length = (endTime - startTime).coerceAtLeast(1)
    val base = gainPoints().maxOfOrNull { it.second }?.takeIf { it > 0f } ?: gain.takeIf { it > 0f } ?: 1f
    val inMs = fadeInMs.coerceIn(0, length / 2)
    val outMs = fadeOutMs.coerceIn(0, length / 2)
    val points = mutableListOf<Pair<Float, Float>>()
    if (inMs > 0) {
        points += startTime.toFloat() to 0f
        points += (startTime + inMs).toFloat() to base
    } else points += startTime.toFloat() to base
    if (outMs > 0) {
        points += (endTime - outMs).toFloat() to base
        points += endTime.toFloat() to 0f
    } else points += endTime.toFloat() to base
    return withGainKeys(points)
}

fun Layer.withLiteRangeGain(fromMs: Int, toMs: Int, factor: Float, rampMs: Int = 120): Layer {
    val from = fromMs.coerceIn(startTime, endTime)
    val to = toMs.coerceIn(startTime, endTime)
    if (to <= from) return this
    val ramp = rampMs.coerceIn(0, 1000)
    val points = gainPoints().filter { it.first < from - ramp || it.first > to + ramp }.toMutableList()
    fun add(ms: Int, gain: Float) {
        if (ms in startTime..endTime) points += ms.toFloat() to gain.coerceIn(0f, MAX_GAIN)
    }
    add(startTime, gainAtMs(startTime))
    add(from - ramp, gainAtMs(from - ramp))
    add(from, gainAtMs(from) * factor)
    add(to, gainAtMs(to) * factor)
    add(to + ramp, gainAtMs(to + ramp))
    add(endTime, gainAtMs(endTime))
    return withGainKeys(points)
}

fun Layer.withLiteSilence(fromMs: Int, toMs: Int): Layer = withLiteRangeGain(fromMs, toMs, 0f, 30)

fun Scene.withLiteDucking(musicId: Long, voiceRanges: List<IntRange>, factor: Float = 0.35f): Scene {
    val music = layer(musicId) ?: return this
    var next = music
    for (range in voiceRanges.sortedBy { it.first }) {
        next = next.withLiteRangeGain(range.first, range.last, factor, 180)
    }
    return if (next === music) this else update(musicId) { next }
}

fun liteNormalizeGain(peak: Float, currentGain: Float, target: Float = 0.89f): Float {
    if (peak <= 0.01f || !peak.isFinite()) return currentGain.coerceIn(0f, MAX_GAIN)
    return (currentGain * target / peak).coerceIn(0.05f, MAX_GAIN)
}

fun Layer.withLiteNormalized(peak: Float): Layer = withLiteVolume(liteNormalizeGain(peak, gain))

fun Layer.litePeak(peaks: AudioPeaks?): Float {
    if (peaks == null) return 0f
    val inMs = node["inTime"]?.toDoubleOrNull() ?: 0.0
    val outMs = node["outTime"]?.toDoubleOrNull() ?: (inMs + (endTime - startTime))
    return peaks.peak(inMs, maxOf(inMs, outMs))
}
