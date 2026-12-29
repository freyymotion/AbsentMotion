package app.absentmotion.ui.editor

import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.audio.Waveforms
import app.absentmotion.audio.audioDeclaration
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.audioLayer
import app.absentmotion.library.SfxEntry
import app.absentmotion.library.SfxFilter
import app.absentmotion.library.SfxLibraryStore
import app.absentmotion.library.importFileName
import app.absentmotion.library.isSfxFile
import app.absentmotion.library.visibleSfx
import app.absentmotion.platform.ActivityResultContracts
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.platform.rememberLauncherForActivityResult
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.withUiFont
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SfxDrawerContent(state: EditorState, snapToBeat: Boolean, modifier: Modifier = Modifier, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SfxLibraryStore(context) }
    val scope = rememberCoroutineScope()
    var rev by remember { mutableIntStateOf(0) }
    val entries by produceState<List<SfxEntry>>(emptyList(), rev) {
        value = withContext(Dispatchers.IO) { store.list() }
    }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SfxFilter.All) }
    var importing by remember { mutableStateOf(false) }
    val preview = remember { SoundPreview(context) }
    DisposableEffect(preview) { onDispose { preview.stop() } }
    val visible = entries.visibleSfx(query, filter)
    val importedText = stringResource(R.string.sfx_imported)
    val importFailedText = stringResource(R.string.sfx_import_failed)
    val appliedText = stringResource(R.string.sfx_inserted)

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty() || importing) return
        importing = true
        scope.launch {
            var ok = 0
            for (uri in uris) if (importSfx(context, store, uri)) ok++
            importing = false
            rev++
            Toast.makeText(context, if (ok > 0) importedText.format(ok) else importFailedText, Toast.LENGTH_LONG).show()
        }
    }

    val fileImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { importUris(it) }
    val folderImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) scope.launch {
            val uris = withContext(Dispatchers.IO) { sfxInTree(context, tree) }
            importUris(uris)
        }
    }

    fun insert(entry: SfxEntry) {
        scope.launch {
            val file = store.fileFor(entry)
            val media = audioDeclaration(context, Uri.fromFile(file)) ?: return@launch
            val atMs = if (snapToBeat) state.scene.nearestBeatMs(state.timeMs) ?: state.timeMs else state.timeMs
            val layer = state.scene.audioLayer(media, state.scene.frameAt(atMs)) ?: return@launch
            state.edit { it.add(layer, listOf(media)) }
            withContext(Dispatchers.IO) { store.markUsed(entry.id) }
            preview.stop()
            Toast.makeText(context, appliedText, Toast.LENGTH_SHORT).show()
            onClose()
        }
    }

    Column(modifier) {
    Text(stringResource(R.string.sfx_hint), color = Am.OnDarkDim, fontSize = 13.sp, lineHeight = 18.sp)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action(stringResource(R.string.sfx_import_files), Modifier.weight(1f), primary = true, enabled = !importing) {
            fileImporter.launch(arrayOf("audio/*"))
        }
        Action(stringResource(R.string.sfx_import_folder), Modifier.weight(1f), enabled = !importing) {
            folderImporter.launch(null)
        }
    }
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Am.Field).padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (query.isEmpty()) Text(stringResource(R.string.sfx_search_hint), color = Am.OnDarkDim, fontSize = 14.sp)
        BasicTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            textStyle = TextStyle(color = Am.OnDark, fontSize = 14.sp).withUiFont(), cursorBrush = SolidColor(Am.Accent),
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SfxChip(stringResource(R.string.sfx_filter_all), filter == SfxFilter.All) { filter = SfxFilter.All }
        SfxChip(stringResource(R.string.sfx_filter_favorites), filter == SfxFilter.Favorites) { filter = SfxFilter.Favorites }
        SfxChip(stringResource(R.string.sfx_filter_recents), filter == SfxFilter.Recents) { filter = SfxFilter.Recents }
    }
    Spacer(Modifier.height(14.dp))
    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (visible.isEmpty()) item {
            Text(
                stringResource(if (entries.isEmpty()) R.string.sfx_empty else R.string.sfx_search_empty),
                color = Am.OnDarkDim, fontSize = 14.sp, lineHeight = 20.sp,
            )
        }
        items(visible, key = { it.id }) { entry ->
            val uri = Uri.fromFile(store.fileFor(entry)).toString()
            val playing = preview.uri == uri
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Am.Button)
                    .pointerInput(entry.id) {
                        detectDragGesturesAfterLongPress(onDragEnd = { insert(entry) }, onDragCancel = {}) { change, _ -> change.consume() }
                    }
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.title, Modifier.weight(1f), color = Am.OnDark, fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Box(Modifier.size(36.dp).clickable {
                        scope.launch {
                            withContext(Dispatchers.IO) { store.setFavorite(entry.id, !entry.favorite) }
                            rev++
                        }
                    }, Alignment.Center) {
                        Icon(
                            if (entry.favorite) PanelIcons.StarFilled else PanelIcons.Star,
                            stringResource(R.string.sfx_favorite), Modifier.size(20.dp),
                            tint = if (entry.favorite) Am.Accent else Am.OnDarkDim,
                        )
                    }
                }
                Text("%.1fs".format(entry.durationMs / 1000f), color = Am.OnDarkDim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                SfxWaveform(uri, entry.durationMs, playing) { preview.toggle(uri) }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clickable { preview.toggle(uri) }, Alignment.Center) {
                        Icon(
                            if (playing) ChromeIcons.Pause else ChromeIcons.Play,
                            stringResource(R.string.sfx_preview), Modifier.size(20.dp), tint = Am.OnDark,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Action(stringResource(R.string.sfx_insert), Modifier.weight(1f), primary = true) { insert(entry) }
                }
            }
        }
    }
    }
}

@Composable
private fun SfxWaveform(uri: String, durationMs: Long, playing: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val peaks = Waveforms.peaks(uri)
    if (peaks == null) Waveforms.request(context, uri)
    val accent = Am.Accent
    val dim = Am.OnDarkDim
    Canvas(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(8.dp)).background(Am.Field).clickable(onClick = onClick)) {
        val bars = 48
        val step = size.width / bars
        for (i in 0 until bars) {
            val from = durationMs * i / bars.toDouble()
            val to = durationMs * (i + 1) / bars.toDouble()
            val peak = peaks?.peak(from, to) ?: 0.08f
            val h = (size.height * (0.08f + 0.84f * peak)).coerceAtLeast(3.dp.toPx())
            val x = step * i + step / 2
            drawLine(
                if (playing) accent else dim,
                Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2),
                strokeWidth = 2.dp.toPx(),
            )
        }
    }
}

@Composable
private fun SfxChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label, Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (selected) Am.Accent else Am.Button)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        color = if (selected) Am.OnAccent else Am.OnDark, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

internal suspend fun importSfx(context: android.content.Context, store: SfxLibraryStore, uri: Uri): Boolean {
    val name = withContext(Dispatchers.IO) { importFileName(context, uri) }
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
    if (!isSfxFile(name, mime)) return false
    val ext = name.substringAfterLast('.', "mp3").lowercase()
    val temp = File(context.cacheDir, "sfx-import-${UUID.randomUUID()}.$ext")
    return try {
        withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri) ?: error("no input")
            input.use { temp.outputStream().use { out -> it.copyTo(out) } }
        }
        val media = audioDeclaration(context, Uri.fromFile(temp), mime.ifBlank { null }) ?: return false
        val durationMs = media.duration / 1000
        if (durationMs <= 0) return false
        val title = name.substringAfterLast('/').substringBeforeLast('.').ifBlank { "SFX" }
        withContext(Dispatchers.IO) { store.add(title, temp, durationMs) } != null
    } catch (_: Exception) {
        false
    } finally {
        runCatching { temp.delete() }
    }
}

internal fun sfxInTree(context: android.content.Context, tree: Uri, cap: Int = 500): List<Uri> {
    val found = mutableListOf<Uri>()
    val queue = ArrayDeque<String>()
    queue.add(DocumentsContract.getTreeDocumentId(tree))
    while (queue.isNotEmpty() && found.size < cap) {
        val parent = queue.removeFirst()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        runCatching {
            context.contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { cursor ->
                while (cursor.moveToNext() && found.size < cap) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1).orEmpty()
                    val mime = cursor.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) queue.add(id)
                    else if (isSfxFile(name, mime)) found.add(DocumentsContract.buildDocumentUriUsingTree(tree, id))
                }
            }
        }
    }
    return found
}
