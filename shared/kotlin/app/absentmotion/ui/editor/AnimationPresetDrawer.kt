package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import android.net.Uri
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.imageLayer
import app.absentmotion.library.importFileName
import app.absentmotion.media.mediaDeclaration
import app.absentmotion.model.Scene
import app.absentmotion.platform.ActivityResultContracts
import app.absentmotion.platform.rememberLauncherForActivityResult
import app.absentmotion.ui.home.loadPresetsReported
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream
import app.absentmotion.editor.MultiSelect
import app.absentmotion.editor.applyPreset
import app.absentmotion.library.AnimationPreset
import app.absentmotion.library.AnimationPresetStore
import app.absentmotion.library.PresetStore
import app.absentmotion.library.SavedPreset
import app.absentmotion.library.PRESET_PACK_EXTENSION
import app.absentmotion.library.animationPresetFolders
import app.absentmotion.library.animationPresetScene
import app.absentmotion.library.exportPresetPack
import app.absentmotion.library.importPresetPack
import app.absentmotion.library.matchesPresetQuery
import app.absentmotion.library.insertAnimationPreset
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.editor.panels.PanelSwitch
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.Presence
import app.absentmotion.ui.theme.withUiFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AnimationPresetDrawer(state: EditorState, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { AnimationPresetStore(context) }
    val references = remember { PresetStore(context) }
    val scope = rememberCoroutineScope()
    var rev by remember { mutableIntStateOf(0) }
    val animations by produceState<List<AnimationPreset>>(emptyList(), rev) {
        value = withContext(Dispatchers.IO) { store.list() }
    }
    val saved by produceState<List<SavedPreset>>(emptyList(), rev) {
        value = loadPresetList(references, context)
    }
    var naming by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var folderFilter by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<AnimationPreset?>(null) }
    val folders = animationPresetFolders(animations)
    val visible = animations.filter {
        (folderFilter == null || it.folder == folderFilter) && it.matchesPresetQuery(query)
    }
    var renaming by remember { mutableStateOf<AnimationPreset?>(null) }
    var deleting by remember { mutableStateOf<AnimationPreset?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val selectedIds = if (MultiSelect.active) MultiSelect.ids else setOfNotNull(state.selectedId)
    val selectedLayers = state.scene.layers.filter { it.id in selectedIds }
    val savedText = stringResource(R.string.animation_preset_saved)
    val appliedText = stringResource(R.string.animation_preset_applied)
    val failedText = stringResource(R.string.preset_save_failed)
    val importFailedText = stringResource(R.string.animation_preset_import_failed)
    val importedText = stringResource(R.string.animation_preset_imported)
    val packExportedText = stringResource(R.string.animation_preset_pack_exported)
    val packFailedText = stringResource(R.string.animation_preset_pack_failed)
    val visibleNow by rememberUpdatedState(visible)
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val out = context.contentResolver.openOutputStream(uri) ?: error("no output")
                    out.use { exportPresetPack(visibleNow, it) }
                }.isSuccess
            }
            Toast.makeText(context, if (ok) packExportedText.format(visibleNow.size) else packFailedText, Toast.LENGTH_LONG).show()
        }
    }
    var importing by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty() || importing) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            var ok = 0
            for (uri in uris) {
                if (importIntoDrawer(context, state, store, uri) { rev++ }) ok++
            }
            importing = false
            rev++
            Toast.makeText(
                context,
                if (ok > 0) importedText.format(ok) else importFailedText,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    var snapToBeat by remember { mutableStateOf(true) }
    var sfxTab by remember { mutableStateOf(false) }
    val beatCount = state.scene.beatTimes.size

    fun applyAnimation(preset: AnimationPreset) {
        val atMs = if (snapToBeat) state.scene.nearestBeatMs(state.timeMs) ?: state.timeMs else state.timeMs
        state.edit { it.insertAnimationPreset(preset, atMs) }
        Toast.makeText(context, appliedText, Toast.LENGTH_SHORT).show()
        onClose()
    }

    Box(Modifier.fillMaxSize().background(Am.Scrim).clickable(onClick = onClose)) {
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(320.dp).background(Am.TopBar)
                .clickable(enabled = false) {}.padding(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.animation_presets_title), Modifier.weight(1f),
                    color = Am.OnDark, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                )
                Box(Modifier.size(40.dp).clickable(onClick = onClose), Alignment.Center) {
                    Icon(ChromeIcons.Close, stringResource(R.string.action_close), Modifier.size(22.dp), tint = Am.OnDark)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FolderChip(stringResource(R.string.drawer_tab_presets), !sfxTab) { sfxTab = false }
                FolderChip(stringResource(R.string.drawer_tab_sfx), sfxTab) { sfxTab = true }
            }
            Spacer(Modifier.height(12.dp))
            if (sfxTab) {
                SfxDrawerContent(state, snapToBeat, Modifier.weight(1f), onClose)
            } else {
            Text(stringResource(R.string.animation_presets_hint), color = Am.OnDarkDim, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(12.dp))
            Action(
                stringResource(R.string.animation_preset_save_selection), Modifier.fillMaxWidth(),
                primary = true, enabled = selectedLayers.isNotEmpty(),
            ) { naming = true }
            Spacer(Modifier.height(10.dp))
            Action(
                stringResource(R.string.animation_preset_import), Modifier.fillMaxWidth(),
                enabled = !importing,
            ) { importer.launch(arrayOf("*/*")) }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.animation_preset_import_hint), color = Am.OnDarkDim, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(10.dp))
            Action(
                stringResource(R.string.animation_preset_pack_export, visible.size), Modifier.fillMaxWidth(),
                enabled = visible.isNotEmpty(),
            ) { exporter.launch("frey-presets.$PRESET_PACK_EXTENSION") }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Am.Field).padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (query.isEmpty()) Text(stringResource(R.string.animation_preset_search_hint), color = Am.OnDarkDim, fontSize = 14.sp)
                BasicTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = TextStyle(color = Am.OnDark, fontSize = 14.sp).withUiFont(), cursorBrush = SolidColor(Am.Accent),
                )
            }
            if (folders.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FolderChip(stringResource(R.string.animation_preset_folder_all), folderFilter == null) { folderFilter = null }
                    FolderChip(stringResource(R.string.animation_preset_folder_none), folderFilter == "") { folderFilter = "" }
                    for (folder in folders) {
                        FolderChip(folder, folderFilter == folder) { folderFilter = folder }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.beat_snap_insert), color = Am.OnDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (beatCount > 0) stringResource(R.string.beat_snap_hint, beatCount)
                        else stringResource(R.string.beat_snap_none),
                        color = Am.OnDarkDim, fontSize = 12.sp, lineHeight = 16.sp,
                    )
                }
                PanelSwitch(snapToBeat && beatCount > 0) { snapToBeat = it }
            }
            Spacer(Modifier.height(16.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (visible.isEmpty()) item {
                    Text(
                        stringResource(if (animations.isEmpty()) R.string.animation_presets_empty else R.string.animation_preset_search_empty),
                        color = Am.OnDarkDim, fontSize = 14.sp, lineHeight = 20.sp,
                    )
                }
                items(visible, key = { it.id }) { preset ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Am.Button)
                            .pointerInput(preset.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragEnd = { applyAnimation(preset) },
                                    onDragCancel = {},
                                ) { change, _ -> change.consume() }
                            }
                            .clickable { applyAnimation(preset) }
                            .padding(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                preset.title.ifBlank { stringResource(R.string.animation_preset_untitled) },
                                Modifier.weight(1f), color = Am.OnDark, fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Box(Modifier.size(36.dp).clickable { menuFor = preset.id }, Alignment.Center) {
                                Icon(PanelIcons.More, stringResource(R.string.preset_more), Modifier.size(22.dp), tint = Am.OnDark)
                                Presence(menuFor == preset.id) {
                                    MenuPopup(DropOrRise, { menuFor = null }) {
                                        MenuRow(stringResource(R.string.rename)) { menuFor = null; renaming = preset }
                                        MenuRow(stringResource(R.string.animation_preset_move_folder)) { menuFor = null; moving = preset }
                                        MenuRow(stringResource(R.string.delete)) { menuFor = null; deleting = preset }
                                    }
                                }
                            }
                        }
                        Text(
                            (if (preset.folder.isBlank()) "" else preset.folder + " · ") +
                                stringResource(R.string.animation_preset_meta, preset.layers.size, "%.1f".format(preset.durationMs / 1000f)),
                            color = Am.OnDarkDim, fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        AnimatedScenePreview(state, preset.scene, 0, preset.durationMs, maxHeight = 140.dp, thumbWidth = 240)
                        Spacer(Modifier.height(8.dp))
                        MiniTimeline(preset)
                    }
                }
                if (saved.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.animation_presets_references), color = Am.OnDark, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    items(saved, key = { "ref-${it.id}" }) { preset ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Am.Button)
                                .clickable(enabled = state.selectedId != null) {
                                    state.applyPreset(preset)
                                    Toast.makeText(context, appliedText, Toast.LENGTH_SHORT).show()
                                    onClose()
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(PanelIcons.Star, null, Modifier.size(20.dp), tint = Am.Accent)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                preset.title, Modifier.weight(1f), color = Am.OnDark, fontSize = 15.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            }
        }
    }

    if (naming) {
        val fallback = selectedLayers.firstOrNull()?.label?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.animation_preset_untitled)
        RenamePresetDialog(fallback, onDone = { title ->
            naming = false
            val scene = animationPresetScene(state.scene, selectedLayers, title.ifBlank { fallback }, folder = folderFilter.orEmpty())
            scope.launch {
                val ok = scene != null && withContext(Dispatchers.IO) { runCatching { store.save(scene) }.isSuccess }
                Toast.makeText(context, if (ok) savedText else failedText, Toast.LENGTH_SHORT).show()
                rev++
            }
        }, onDismiss = { naming = false })
    }
    renaming?.let { preset ->
        RenamePresetDialog(preset.title, onDone = { title ->
            renaming = null
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { store.rename(preset.id, title) } }
                rev++
            }
        }, onDismiss = { renaming = null })
    }
    moving?.let { preset ->
        FolderDialog(preset.folder, onDone = { folder ->
            moving = null
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { store.setFolder(preset.id, folder) } }
                rev++
            }
        }, onDismiss = { moving = null })
    }
    deleting?.let { preset ->
        AppDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.template_delete_preset)) },
            confirmButton = {
                DialogPill(stringResource(R.string.delete)) {
                    deleting = null
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { store.delete(preset.id) } }
                        rev++
                    }
                }
            },
            dismissButton = { DialogPill(stringResource(R.string.cancel), primary = false, editor = true) { deleting = null } },
            containerColor = Am.Field, titleContentColor = Am.OnDark,
        )
    }
}

@Composable
private fun FolderDialog(current: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.animation_preset_move_folder)) },
        text = {
            BasicTextField(
                text, { text = it.take(40) }, Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Am.Panel).padding(12.dp),
                textStyle = TextStyle(color = Am.OnDark, fontSize = 16.sp).withUiFont(), singleLine = true, cursorBrush = SolidColor(Am.Accent),
                decorationBox = { field ->
                    Box {
                        if (text.isEmpty()) Text(stringResource(R.string.animation_preset_folder_none), color = Am.OnDarkDim, fontSize = 16.sp)
                        field()
                    }
                },
            )
        },
        confirmButton = { DialogPill(stringResource(R.string.done)) { onDone(text.trim()) } },
        dismissButton = { DialogPill(stringResource(R.string.cancel), primary = false, editor = true, onClick = onDismiss) },
        containerColor = Am.Field, titleContentColor = Am.OnDark, textContentColor = Am.OnDark,
    )
}

@Composable
private fun FolderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label, Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (selected) Am.Accent else Am.Button)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        color = if (selected) Am.OnAccent else Am.OnDark, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

@Composable
private fun MiniTimeline(preset: AnimationPreset) {
    val total = preset.durationMs.coerceAtLeast(1).toFloat()
    val accent = Am.Accent
    val track = Am.Field
    Canvas(Modifier.fillMaxWidth().height((preset.layers.size.coerceAtMost(6) * 10).dp)) {
        preset.layers.take(6).forEachIndexed { index, layer ->
            val y = index * 10.dp.toPx()
            drawRoundRect(track, Offset(0f, y), Size(size.width, 6.dp.toPx()), CornerRadius(3.dp.toPx()))
            val left = layer.startTime / total * size.width
            val width = ((layer.endTime - layer.startTime) / total * size.width).coerceAtLeast(6.dp.toPx())
            drawRoundRect(accent, Offset(left, y), Size(width, 6.dp.toPx()), CornerRadius(3.dp.toPx()))
        }
    }
}


private suspend fun importIntoDrawer(
    context: android.content.Context,
    state: EditorState,
    store: AnimationPresetStore,
    uri: Uri,
    onPresetBundle: () -> Unit,
): Boolean {
    val name = withContext(Dispatchers.IO) { importFileName(context, uri) }
    val title = name.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Preset" }
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
    val ext = name.substringAfterLast('.', "").lowercase()
    return try {
        when {
            mime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp") -> {
                val dir = File(context.filesDir, "animation-presets-media").apply { mkdirs() }
                val file = File(dir, "${UUID.randomUUID()}.${ext.ifBlank { "png" }}")
                withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: error("no input")
                    input.use { file.outputStream().use { out -> it.copyTo(out) } }
                }
                val media = mediaDeclaration(context, Uri.fromFile(file), mime.ifBlank { "image/png" }) ?: return false
                val layer = state.scene.imageLayer(media, 0, 4) ?: return false
                val scene = animationPresetScene(state.scene, listOf(layer), title, listOf(media)) ?: return false
                withContext(Dispatchers.IO) { store.save(scene) }
                true
            }
            ext == "xml" || mime in setOf("text/xml", "application/xml") -> {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } ?: return false
                saveImportedScene(store, Scene.parse(text.removePrefix("\uFEFF")), title)
            }
            ext == PRESET_PACK_EXTENSION -> {
                val count = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: return@withContext 0
                    input.use { store.importPresetPack(it, File(context.filesDir, "animation-presets-media")) }
                }
                count > 0
            }
            ext in setOf("amproj", "absproj", "zip") -> {
                val scene = withContext(Dispatchers.IO) { readZippedScene(context, uri) } ?: return false
                saveImportedScene(store, scene, title)
            }
            else -> {
                loadPresetsReported(context, uri, onPresetBundle)
                true
            }
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}

private suspend fun saveImportedScene(store: AnimationPresetStore, imported: Scene, title: String): Boolean {
    if (imported.layers.isEmpty()) return false
    val scene = animationPresetScene(imported, imported.layers, title.ifBlank { imported.title }) ?: return false
    withContext(Dispatchers.IO) { store.save(scene) }
    return true
}

private fun readZippedScene(context: android.content.Context, uri: Uri): Scene? {
    val input = context.contentResolver.openInputStream(uri) ?: return null
    var xml: String? = null
    val mediaDir = File(context.filesDir, "animation-presets-media").apply { mkdirs() }
    val remap = HashMap<String, String>()
    ZipInputStream(input).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            val entryName = entry.name
            when {
                !entry.isDirectory && entryName.endsWith(".xml", ignoreCase = true) && xml == null ->
                    xml = zip.readBytes().decodeToString()
                !entry.isDirectory && (entryName.contains("media/") || entryName.substringAfterLast('.', "").lowercase() in setOf("png", "jpg", "jpeg", "webp", "gif")) -> {
                    val file = File(mediaDir, "${UUID.randomUUID()}-${File(entryName).name}")
                    file.outputStream().use { zip.copyTo(it) }
                    remap[entryName] = Uri.fromFile(file).toString()
                    remap["amproj:$entryName"] = Uri.fromFile(file).toString()
                }
                else -> zip.readBytes()
            }
            entry = zip.nextEntry
        }
    }
    var text = xml ?: return null
    for ((from, to) in remap) text = text.replace(from, to)
    return Scene.parse(text.removePrefix("\uFEFF"))
}
