package app.absentmotion.library

import app.absentmotion.model.Layer
import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.mediaUris
import app.absentmotion.model.Scene
import app.absentmotion.platform.Context
import java.io.File
import java.io.IOException
import java.util.UUID

data class AnimationPreset(val id: String, val scene: Scene) {
    val title: String get() = scene.title
    val layers: List<Layer> get() = scene.layers
    val durationMs: Int get() = layers.maxOfOrNull { it.endTime } ?: 0
}

fun animationPresetScene(source: Scene, layers: List<Layer>, title: String, media: List<MediaDeclaration> = emptyList()): Scene? {
    if (layers.isEmpty()) return null
    val ids = layers.map { it.id }.toSet()
    val start = layers.minOf { it.startTime }
    val base = Scene.create(title, source.width, source.height, source.fps, 0)
    var made = Scene(base.node.with("type", "animationPreset").with("ffver", "107"))
    val used = layers.flatMap { it.node.mediaUris() }.toSet()
    for (record in (source.media + media).distinctBy { it.uri }) {
        if (record.uri in used) made = made.withMedia(record)
    }
    for (layer in layers) {
        var node = layer.node.with("hidden", null)
        if (node["parent"]?.toLongOrNull() !in ids) node = node.with("parent", null)
        if (node["clippingMask"]?.toLongOrNull() !in ids) node = node.with("clippingMask", null)
        made = made.add(Layer(node).movedTo(layer.startTime - start))
    }
    return made
}

fun Scene.insertAnimationPreset(preset: AnimationPreset, atMs: Int): Scene {
    var next = this
    for (layer in preset.layers) {
        val node = layer.node.with("hidden", null).with("parent", null).with("clippingMask", null)
        val records = preset.scene.media.filter { it.uri in layer.node.mediaUris() }
        next = next.add(Layer(node).movedTo(atMs + layer.startTime), records)
    }
    return next
}

class AnimationPresetStore(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "animation-presets"))

    fun list(): List<AnimationPreset> = dir.listFiles { f -> f.extension == "xml" }.orEmpty()
        .sortedByDescending { it.savedTime() }
        .mapNotNull { load(it.nameWithoutExtension) }

    fun load(id: String): AnimationPreset? = runCatching {
        AnimationPreset(id, Scene.parse(File(dir, "$id.xml").readText()))
    }.getOrNull()?.takeIf { it.layers.isNotEmpty() }

    fun save(scene: Scene): AnimationPreset {
        val id = UUID.randomUUID().toString()
        writeAtomically(File(dir, "$id.xml"), write = scene::writeXml)
        return load(id) ?: throw IOException("Cannot save animation preset")
    }

    fun rename(id: String, title: String) {
        val preset = load(id) ?: throw IOException("Cannot read animation preset $id")
        writeAtomically(File(dir, "$id.xml"), write = preset.scene.withTitle(title)::writeXml)
    }

    fun delete(id: String): Boolean {
        File(dir, "$id.xml").delete()
        return !File(dir, "$id.xml").exists()
    }
}
