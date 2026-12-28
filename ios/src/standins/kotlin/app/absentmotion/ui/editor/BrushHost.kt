package app.absentmotion.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import app.absentmotion.model.BrushPreset
import app.absentmotion.editor.FreehandMode
import app.absentmotion.engine.EngineThread
import app.absentmotion.ios.IosPick
import app.absentmotion.ios.screenScope
import app.absentmotion.brushes.CustomBrush
import app.absentmotion.ui.theme.Am
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BrushNotice(val title: Int, val lines: String)

class BrushTile(val key: String, val label: String?, val preset: BrushPreset?, val brush: CustomBrush?)

class BrushHost(val engine: EngineThread, val mode: FreehandMode, val close: () -> Unit) {
    private val scope = screenScope()
    private val library = app.absentmotion.brushes.BrushLibrary(android.content.Desk.context)
    private val ink = Am.OnDark.toArgb()
    private val previews = HashMap<String, ImageBitmap>()
    private val asked = HashSet<String>()
    private val revisionSeen get() = library.revision.value
    var source by mutableStateOf(BrushSource.All)
    var deleting by mutableStateOf<CustomBrush?>(null)
    var notice by mutableStateOf<BrushNotice?>(null)
    var importing by mutableStateOf(false)
    var previewRevision by mutableIntStateOf(0)
    private var installed by mutableStateOf(library.installed())
    val sources = BrushSource.entries.toList()

    val noneInstalled get() = source == BrushSource.Installed && installed.isEmpty()

    init { library.revision.let { scope.launch { it.collect { installed = withContext(Dispatchers.IO) { library.installed() } } } } }

    fun label(option: BrushSource) = option.label

    fun tiles(): List<BrushTile> = buildList {
        if (source == BrushSource.All || source == BrushSource.BuiltIn) BrushPreset.entries.forEach { add(BrushTile("preset:${it.name}", null, it, null) }
        if (source == BrushSource.All || source == BrushSource.Installed) installed.forEach { add(BrushTile("brush:${it.id}", it.name, null, it) }
    }

    fun chosen(tile: BrushTile) = when {
        tile.preset != null -> mode.custom == null && !mode.smart && mode.preset == tile.preset
        tile.brush != null -> mode.custom?.id == tile.brush.id
        else -> false
    }

    fun tap(tile: BrushTile) {
        when {
            tile.preset != null -> { mode.choose(tile.preset); close() }
            tile.brush != null -> { mode.choose(tile.brush); close() }
        }
    }

    fun askDelete(tile: BrushTile) { tile.brush?.let { deleting = it } }

    fun delete(brush: CustomBrush) {
        library.delete(brush)
        if (mode.custom?.id == brush.id) mode.choose(BrushPreset.Classic)
        deleting = null
    }

    fun pick(source: BrushSource) { this.source = source }

    fun importFiles() {
        IosPick.files(listOf("*/*"), true) { uris ->
            if (uris.isNotEmpty()) scope.launch {
                importing = true
                val (added, problem) = importBrushes(library, uris)
                importing = false
                if (problem != null) notice = BrushNotice(problem.title, problem.lines)
                added.firstOrNull()?.let { mode.choose(it) }
                if (added.isNotEmpty()) source = BrushSource.Installed
            }
        }
    }

    fun preview(tile: BrushTile): ImageBitmap? {
        previewRevision
        revisionSeen
        previews[tile.key]?.let { return it }
        if (asked.add(tile.key)) scope.launch {
            val made = when {
                tile.preset != null -> brushPreview(engine, tile.key, tile.preset.look, tile.preset.hardness, emptyMap(), ink)
                tile.brush != null -> brushPreview(engine, tile.key, tile.brush.look, tile.brush.hardness, tile.brush.images, ink)
                else -> null
            }
            if (made != null) { previews[tile.key] = made; previewRevision++ }
        }
        return null
    }

    fun stop() { scope.cancel() }
}
