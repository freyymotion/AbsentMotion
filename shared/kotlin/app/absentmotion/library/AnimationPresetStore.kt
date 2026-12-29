package app.absentmotion.library

import app.absentmotion.model.Layer
import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.mediaUris
import app.absentmotion.model.Scene
import app.absentmotion.platform.Context
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.text.Normalizer
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class AnimationPreset(val id: String, val scene: Scene) {
    val title: String get() = scene.title
    val layers: List<Layer> get() = scene.layers
    val durationMs: Int get() = layers.maxOfOrNull { it.endTime } ?: 0
    val folder: String get() = scene.node["presetFolder"]?.trim().orEmpty()
}

fun Scene.withPresetFolder(folder: String): Scene =
    Scene(node.with("presetFolder", folder.trim().take(40).ifBlank { null }))

fun animationPresetFolders(presets: List<AnimationPreset>): List<String> =
    presets.map { it.folder }.filter { it.isNotBlank() }.distinct().sortedBy { it.lowercase() }

private fun foldSearch(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

fun AnimationPreset.matchesPresetQuery(query: String): Boolean {
    val needle = foldSearch(query.trim())
    if (needle.isEmpty()) return true
    val haystack = foldSearch(title + " " + folder + " " + layers.joinToString(" ") { it.label })
    return needle.split(Regex("\\s+")).all { it in haystack }
}

fun animationPresetScene(source: Scene, layers: List<Layer>, title: String, media: List<MediaDeclaration> = emptyList(), folder: String = ""): Scene? {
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
    return made.withPresetFolder(folder)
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

    fun setFolder(id: String, folder: String) {
        val preset = load(id) ?: throw IOException("Cannot read animation preset $id")
        writeAtomically(File(dir, "$id.xml"), write = preset.scene.withPresetFolder(folder)::writeXml)
    }

    fun delete(id: String): Boolean {
        File(dir, "$id.xml").delete()
        return !File(dir, "$id.xml").exists()
    }
}

const val PRESET_PACK_EXTENSION = "freypresets"

fun exportPresetPack(presets: List<AnimationPreset>, out: OutputStream) {
    ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry("frey-preset-pack.txt"))
        zip.write("frey-preset-pack 1\n".toByteArray())
        zip.closeEntry()
        val mediaEntries = HashMap<String, String>()
        for (preset in presets) {
            var xml = preset.scene.toXml()
            for (uri in preset.layers.flatMap { it.node.mediaUris() }.distinct()) {
                val file = runCatching { File(URI(uri)) }.getOrNull()?.takeIf { it.isFile } ?: continue
                val entry = mediaEntries.getOrPut(uri) { "media/${UUID.randomUUID()}-${file.name}" }
                xml = xml.replace(uri, "pack:$entry")
            }
            zip.putNextEntry(ZipEntry("presets/${preset.id}.xml"))
            zip.write(xml.toByteArray())
            zip.closeEntry()
        }
        for ((uri, entry) in mediaEntries) {
            val file = File(URI(uri))
            zip.putNextEntry(ZipEntry(entry))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }
}

fun AnimationPresetStore.importPresetPack(input: InputStream, mediaDir: File): Int {
    mediaDir.mkdirs()
    val presetXmls = ArrayList<String>()
    val remap = HashMap<String, String>()
    var manifest = false
    ZipInputStream(input).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            val name = entry.name
            when {
                entry.isDirectory -> Unit
                name == "frey-preset-pack.txt" -> { manifest = true; zip.readBytes() }
                name.startsWith("presets/") && name.endsWith(".xml", ignoreCase = true) ->
                    presetXmls += zip.readBytes().decodeToString()
                name.startsWith("media/") -> {
                    val file = File(mediaDir, "${UUID.randomUUID()}-${File(name).name}")
                    file.outputStream().use { zip.copyTo(it) }
                    remap["pack:$name"] = file.toURI().toString()
                }
                else -> zip.readBytes()
            }
            entry = zip.nextEntry
        }
    }
    if (!manifest) return 0
    var imported = 0
    for (xml in presetXmls) {
        var text = xml.removePrefix("\uFEFF")
        for ((from, to) in remap) text = text.replace(from, to)
        val scene = runCatching { Scene.parse(text) }.getOrNull() ?: continue
        if (scene.layers.isEmpty()) continue
        val normalized = animationPresetScene(scene, scene.layers, scene.title, folder = scene.node["presetFolder"].orEmpty()) ?: continue
        runCatching { save(normalized) }.onSuccess { imported++ }
    }
    return imported
}
