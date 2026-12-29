package app.absentmotion.library

import app.absentmotion.platform.Context
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.Normalizer
import java.util.UUID

data class SfxEntry(
    val id: String,
    val title: String,
    val fileName: String,
    val durationMs: Long,
    val favorite: Boolean = false,
    val lastUsedAt: Long = 0,
    val addedAt: Long = 0,
)

enum class SfxFilter { All, Favorites, Recents }

val SFX_EXTENSIONS = setOf("mp3", "wav", "m4a", "aac", "ogg", "opus", "flac", "wma", "aiff", "aif", "caf", "amr", "3gp", "mp4")

fun isSfxFile(name: String, mime: String = ""): Boolean =
    mime.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in SFX_EXTENSIONS

private fun foldSfx(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

fun List<SfxEntry>.visibleSfx(query: String, filter: SfxFilter): List<SfxEntry> {
    val needle = foldSfx(query.trim())
    val matched = filter { entry ->
        (needle.isEmpty() || needle.split(Regex("\\s+")).all { it in foldSfx(entry.title) }) &&
            when (filter) {
                SfxFilter.All -> true
                SfxFilter.Favorites -> entry.favorite
                SfxFilter.Recents -> entry.lastUsedAt > 0
            }
    }
    return when (filter) {
        SfxFilter.Recents -> matched.sortedByDescending { it.lastUsedAt }
        else -> matched.sortedWith(compareByDescending<SfxEntry> { it.favorite }.thenBy { foldSfx(it.title) })
    }
}

class SfxLibraryStore(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "sfx-library"))

    private val index get() = File(dir, "index.tsv")

    fun fileFor(entry: SfxEntry): File = File(dir, entry.fileName)

    fun list(): List<SfxEntry> {
        if (!index.isFile) return emptyList()
        return runCatching {
            index.readLines().mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 7) return@mapNotNull null
                val entry = SfxEntry(
                    id = parts[0],
                    title = URLDecoder.decode(parts[1], "UTF-8"),
                    fileName = parts[2],
                    durationMs = parts[3].toLongOrNull() ?: 0,
                    favorite = parts[4] == "1",
                    lastUsedAt = parts[5].toLongOrNull() ?: 0,
                    addedAt = parts[6].toLongOrNull() ?: 0,
                )
                entry.takeIf { fileFor(it).isFile }
            }
        }.getOrDefault(emptyList())
    }

    fun add(title: String, source: File, durationMs: Long): SfxEntry? {
        if (!source.isFile || durationMs <= 0) return null
        dir.mkdirs()
        val ext = source.extension.lowercase().ifBlank { "mp3" }
        val id = UUID.randomUUID().toString()
        val target = File(dir, "$id.$ext")
        runCatching { source.copyTo(target, overwrite = true) }.getOrNull() ?: return null
        val entry = SfxEntry(id, title.ifBlank { source.nameWithoutExtension }, target.name, durationMs, addedAt = System.currentTimeMillis())
        save(list() + entry)
        return entry
    }

    fun setFavorite(id: String, favorite: Boolean) = update(id) { it.copy(favorite = favorite) }

    fun markUsed(id: String, at: Long = System.currentTimeMillis()) = update(id) { it.copy(lastUsedAt = at) }

    fun delete(id: String) {
        val entries = list()
        entries.firstOrNull { it.id == id }?.let { runCatching { fileFor(it).delete() } }
        save(entries.filterNot { it.id == id })
    }

    private fun update(id: String, change: (SfxEntry) -> SfxEntry) = save(list().map { if (it.id == id) change(it) else it })

    private fun save(entries: List<SfxEntry>) {
        dir.mkdirs()
        val text = entries.joinToString("\n") { entry ->
            listOf(
                entry.id, URLEncoder.encode(entry.title, "UTF-8"), entry.fileName,
                entry.durationMs.toString(), if (entry.favorite) "1" else "0",
                entry.lastUsedAt.toString(), entry.addedAt.toString(),
            ).joinToString("\t")
        }
        writeFileAtomically(index, sync = false) { it.write(text.toByteArray()) }
    }
}
