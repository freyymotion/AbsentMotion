package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.audio.LiteTrack
import app.absentmotion.audio.Waveforms
import app.absentmotion.audio.audioDeclaration
import app.absentmotion.audio.gain
import app.absentmotion.audio.gainAtMs
import app.absentmotion.audio.liteClips
import app.absentmotion.audio.litePeak
import app.absentmotion.audio.liteTrack
import app.absentmotion.audio.soundUri
import app.absentmotion.audio.withLiteDucking
import app.absentmotion.audio.withLiteFade
import app.absentmotion.audio.withLiteNormalized
import app.absentmotion.audio.withLiteSilence
import app.absentmotion.audio.withLiteVolume
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.audioLayer
import app.absentmotion.editor.split
import app.absentmotion.library.FREY_SOUND_MARKERS_EXTENSION
import app.absentmotion.library.freySoundBridge
import app.absentmotion.library.SfxEntry
import app.absentmotion.library.SfxFilter
import app.absentmotion.library.SfxLibraryStore
import app.absentmotion.library.openableUri
import app.absentmotion.library.parseFreySoundBridge
import app.absentmotion.library.withBridgeMarkers
import app.absentmotion.library.visibleSfx
import app.absentmotion.library.toJson
import app.absentmotion.model.LabelColour
import app.absentmotion.model.Layer
import app.absentmotion.model.labelColour
import app.absentmotion.model.trimmedTo
import app.absentmotion.platform.ActivityResultContracts
import app.absentmotion.platform.BackHandler
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.platform.rememberLauncherForActivityResult
import app.absentmotion.platform.shareFiles
import app.absentmotion.platform.stagedExportUri
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LiteScreen = Color(0xFF050505)
private val LiteChrome = Color(0xFF0A0A0A)
private val LiteTimelineBg = Color(0xFF070707)
private val LiteHeaderFill = Color(0xFF0D0D0D)
private val LiteHeaderSelected = Color(0xFF1C1C1C)
private val LiteClipFill = Color(0xFF151515)
private val LitePanel = Color(0xFF0D0D0D)
private val LiteStage = Color(0xFF000000)
private val LiteBorder = Color.White.copy(alpha = 0.22f)
private val LiteGrid = Color(0xFF2A2A2A)
private val LiteGridMinor = Color(0xFF171717)
private val LiteLilac = Color.White
private val LiteOnLilac = Color.Black
private val LiteSecondary = Color(0xFFB8B8B8)
private val LiteMarker = Color.White
private val LiteCut = RoundedCornerShape(topStart = 2.dp, topEnd = 10.dp, bottomEnd = 2.dp, bottomStart = 10.dp)
private val LiteCutSmall = RoundedCornerShape(topStart = 1.dp, topEnd = 6.dp, bottomEnd = 1.dp, bottomStart = 6.dp)

private fun liteMutedIcon(track: LiteTrack): Color = when (track) {
    LiteTrack.Music -> Color.White
    LiteTrack.Sfx -> Color(0xFFD8D8D8)
    LiteTrack.Voice -> Color(0xFFBFBFBF)
    LiteTrack.Video -> Color(0xFF9A9A9A)
}

private fun liteTrackIcon(track: LiteTrack): ImageVector = when (track) {
    LiteTrack.Voice -> PanelIcons.Mic
    LiteTrack.Music -> ChromeIcons.AudioTab
    LiteTrack.Sfx -> ChromeIcons.Sparkles
    LiteTrack.Video -> ChromeIcons.MediaTab
}

private val LiteUuid = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F-]{27,}$")

private fun liteClipName(clip: Layer, trackLabel: String): String {
    val raw = clip.label.substringAfterLast('/').substringBeforeLast('.').trim()
    return if (raw.isBlank() || LiteUuid.matches(raw)) trackLabel else raw
}

private fun liteTimeMs(ms: Int): String {
    val safe = ms.coerceAtLeast(0)
    return "%02d:%02d.%03d".format(safe / 60000, (safe / 1000) % 60, safe % 1000)
}

@Composable
private fun liteTrackLabel(track: LiteTrack): String = stringResource(
    when (track) {
        LiteTrack.Voice -> R.string.lite_track_voice
        LiteTrack.Music -> R.string.lite_track_music
        LiteTrack.Sfx -> R.string.lite_track_sfx
        LiteTrack.Video -> R.string.lite_track_video
    },
)

@Composable
internal fun FreySoundLiteScreen(state: EditorState, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scene = state.scene
    val clips = scene.liteClips()
    val totalMs = max(scene.totalTime, clips.maxOfOrNull { it.endTime } ?: 0).coerceAtLeast(1000)
    var selectedId by remember {
        mutableStateOf(state.selectedId?.takeIf { id -> clips.any { it.id == id } } ?: clips.firstOrNull()?.id)
    }
    val selected = clips.firstOrNull { it.id == selectedId }
    var rangeStart by remember { mutableIntStateOf(-1) }
    var rangeEnd by remember { mutableIntStateOf(-1) }
    var fullOpen by remember { mutableStateOf(false) }
    var sfxOpen by remember { mutableStateOf(false) }
    var referenceVisible by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var viewStartMs by remember { mutableIntStateOf(0) }
    val viewMs = (totalMs / zoom).roundToInt().coerceIn(200, totalMs)
    val viewStart = viewStartMs.coerceIn(0, (totalMs - viewMs).coerceAtLeast(0))
    fun applyZoom(factor: Float, anchorMs: Int, anchorFraction: Float) {
        val newZoom = (zoom * factor).coerceIn(1f, (totalMs / 200f).coerceAtLeast(1f))
        val newViewMs = (totalMs / newZoom).roundToInt().coerceIn(200, totalMs)
        zoom = newZoom
        viewStartMs = (anchorMs - anchorFraction * newViewMs).roundToInt()
            .coerceIn(0, (totalMs - newViewMs).coerceAtLeast(0))
    }
    fun zoomStep(factor: Float) = applyZoom(factor, viewStart + viewMs / 2, 0.5f)
    fun fitTimeline() { zoom = 1f; viewStartMs = 0 }
    fun panTimeline(dxPx: Float, widthPx: Float) {
        if (widthPx <= 0f || viewMs >= totalMs) return
        viewStartMs = (viewStartMs - dxPx / widthPx * viewMs).roundToInt()
            .coerceIn(0, (totalMs - viewMs).coerceAtLeast(0))
    }
    fun pinch(factor: Float, panPx: Float, centroidX: Float, widthPx: Float) {
        if (widthPx <= 0f) return
        val fraction = (centroidX / widthPx).coerceIn(0f, 1f)
        val anchorMs = viewStart + (fraction * viewMs).roundToInt()
        applyZoom(factor, anchorMs, fraction)
        val newViewMs = (totalMs / zoom).roundToInt().coerceIn(200, totalMs)
        viewStartMs = (viewStartMs - panPx / widthPx * newViewMs).roundToInt()
            .coerceIn(0, (totalMs - newViewMs).coerceAtLeast(0))
    }
    LaunchedEffect(totalMs, viewMs) {
        snapshotFlow { state.playing to state.timeMs }.collect { (playing, ms) ->
            if (playing && viewMs < totalMs && (ms < viewStartMs || ms > viewStartMs + viewMs)) {
                viewStartMs = (ms - viewMs / 10).coerceIn(0, (totalMs - viewMs).coerceAtLeast(0))
            }
        }
    }
    val bridgeFailedText = stringResource(R.string.frey_sound_bridge_failed)
    val markersImportedText = stringResource(R.string.frey_sound_markers_imported)
    val markersExportedText = stringResource(R.string.frey_sound_markers_exported)
    val markersCopiedText = stringResource(R.string.lite_markers_copied)
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    fun applyMarkersText(text: String?) {
        val bridge = text?.let { parseFreySoundBridge(it) }
        if (bridge == null) {
            Toast.makeText(context, bridgeFailedText, Toast.LENGTH_LONG).show()
            return
        }
        var count = 0
        state.edit { scene ->
            val (next, added) = scene.withBridgeMarkers(bridge, selectedId?.let { scene.layer(it) })
            count = added
            next
        }
        Toast.makeText(context, markersImportedText.format(count), Toast.LENGTH_LONG).show()
        fullOpen = false
    }
    val markersImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("no input")
                    require(bytes.size <= 2_000_000)
                    bytes.toString(Charsets.UTF_8)
                }.getOrNull()
            }
            applyMarkersText(text)
        }
    }
    val markersExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val layer = selected
        if (uri != null && layer != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bridge = state.scene.freySoundBridge(layer) ?: error("no bridge")
                    val out = context.contentResolver.openOutputStream(uri) ?: error("no output")
                    out.use { it.write(bridge.toJson().toByteArray()) }
                }.isSuccess
            }
            Toast.makeText(
                context,
                if (ok) markersExportedText else bridgeFailedText,
                Toast.LENGTH_LONG,
            ).show()
            fullOpen = false
        }
    }
    BackHandler { if (sfxOpen) sfxOpen = false else if (fullOpen) fullOpen = false else onClose() }
    LoadWaveforms(scene)

    fun seek(ms: Int) {
        state.frame = scene.frameAt(ms.coerceIn(0, totalMs)).coerceIn(0, max(scene.lastFrame, 0))
    }

    fun editClip(change: (Layer) -> Layer) {
        val id = selectedId ?: return
        state.edit { it.update(id) { layer -> change(layer) } }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(LiteScreen).windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val previewHeight = 196.dp
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(48.dp).background(LiteChrome).padding(start = 2.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).clip(LiteCutSmall).clickable(onClick = onClose), Alignment.Center) {
                    Icon(ChromeIcons.Back, stringResource(R.string.action_close), Modifier.size(21.dp), tint = Color.White)
                }
                Text(
                    stringResource(R.string.lite_title),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.height(36.dp).clip(LiteCutSmall).background(LiteLilac)
                        .clickable { fullOpen = true }.padding(horizontal = 12.dp),
                    Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.lite_full_chip),
                        color = LiteOnLilac,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                Box(Modifier.size(44.dp).clip(LiteCutSmall).clickable(onClick = onClose), Alignment.Center) {
                    Icon(ChromeIcons.Close, stringResource(R.string.action_close), Modifier.size(20.dp), tint = Color.White)
                }
            }

            Row(
                Modifier.fillMaxWidth().height(44.dp).background(LiteChrome).padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.lite_reference).uppercase(),
                    color = LiteSecondary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.1.sp,
                    maxLines = 1,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    selected?.let { liteClipName(it, liteTrackLabel(it.liteTrack)) }
                        ?: stringResource(R.string.lite_subtitle),
                    color = LiteSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (scene.beatTimes.isNotEmpty()) {
                    Text(
                        stringResource(R.string.lite_beats, scene.beatTimes.size),
                        color = LiteLilac,
                        fontSize = 10.sp,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Box(
                    Modifier.size(44.dp).clip(LiteCutSmall)
                        .clickable { referenceVisible = !referenceVisible },
                    Alignment.Center,
                ) {
                    Icon(
                        ChromeIcons.PreviewMode,
                        stringResource(R.string.lite_reference),
                        Modifier.size(18.dp),
                        tint = if (referenceVisible) LiteLilac else LiteSecondary,
                    )
                }
            }
            if (referenceVisible) {
                Box(
                    Modifier.fillMaxWidth().height(previewHeight).background(LiteStage)
                        .border(1.dp, LiteBorder),
                ) {
                    Preview(state, Modifier.fillMaxSize())
                    Box(
                        Modifier.fillMaxSize().pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                do {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                            }
                        },
                    )
                }
            }

            Column(
                Modifier.weight(1f).fillMaxWidth().background(LiteTimelineBg),
            ) {
                LiteRuler(
                    state, totalMs, viewStart, viewMs, rangeStart, rangeEnd, zoom,
                    seek = { seek(it) },
                    onZoomOut = { zoomStep(0.5f) },
                    onZoomIn = { zoomStep(2f) },
                    onFit = { fitTimeline() },
                    onPinch = { f, pan, cx, w -> pinch(f, pan, cx, w) },
                )
                Spacer(Modifier.height(4.dp))
                val laneTracks = LiteTrack.entries.filter { track -> clips.any { it.liteTrack == track } }
                    .ifEmpty { LiteTrack.entries }
                val shownTracks = if (clips.size >= 4) laneTracks
                else (laneTracks + LiteTrack.entries.filter { it !in laneTracks }).take(4)
                for (track in shownTracks) {
                    val laneClips = clips.filter { it.liteTrack == track }
                    if (laneClips.isEmpty()) {
                        LiteEmptyRow(
                            state, track, totalMs, viewStart, viewMs, Modifier.weight(1f), { seek(it) },
                            onPan = { dx, w -> panTimeline(dx, w) },
                        ) { f, pan, cx, w -> pinch(f, pan, cx, w) }
                    } else {
                        for (clip in laneClips) {
                            LiteClipRow(
                                state, clip, totalMs, viewStart, viewMs, clip.id == selectedId, rangeStart, rangeEnd,
                                modifier = Modifier.weight(1f),
                                onTap = { ms ->
                                    selectedId = clip.id
                                    state.selectedId = clip.id
                                    seek(ms)
                                },
                                onMove = { newStart ->
                                    selectedId = clip.id
                                    state.selectedId = clip.id
                                    val snapped = state.scene.nearestBeatMs(newStart, 100) ?: newStart
                                    state.edit { scene -> scene.update(clip.id) { scene.movedClip(it, snapped.coerceIn(0, totalMs)) } }
                                },
                                onTrim = { newStart, newEnd ->
                                    selectedId = clip.id
                                    state.selectedId = clip.id
                                    state.edit { scene -> scene.update(clip.id) { it.trimmedTo(newStart, newEnd) } }
                                },
                                onPan = { dx, w -> panTimeline(dx, w) },
                                onPinch = { f, pan, cx, w -> pinch(f, pan, cx, w) },
                            )
                        }
                    }
                }
                if (clips.isEmpty()) {
                    Text(
                        stringResource(R.string.lite_empty),
                        color = LiteSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(start = 80.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
                    )
                }
            }

            if (selected != null) {
                Column(
                    Modifier.fillMaxWidth().background(LitePanel).border(1.dp, LiteBorder),
                ) {
                    Row(
                        Modifier.fillMaxWidth().height(34.dp).padding(start = 12.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            liteClipName(selected, liteTrackLabel(selected.liteTrack)) +
                                "  ·  " + "%.2fs".format((selected.endTime - selected.startTime) / 1000f),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            stringResource(R.string.lite_volume),
                            color = LiteSecondary,
                            fontSize = 11.sp,
                        )
                        Spacer(Modifier.width(8.dp))
                        LiteSlider(selected.gain.coerceIn(0f, 2f) / 2f, Modifier.width(110.dp)) { fraction ->
                            editClip { it.withLiteVolume(fraction * 2f) }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${(selected.gain * 100).roundToInt()}%",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LiteToolChip(stringResource(R.string.lite_fade_in)) { editClip { it.withLiteFade(600, 0) } }
                        LiteToolChip(stringResource(R.string.lite_fade_out)) { editClip { it.withLiteFade(0, 900) } }
                        LiteToolChip(stringResource(R.string.lite_split)) {
                            state.selectedId = selected.id
                            state.split()
                        }
                        LiteToolChip(stringResource(R.string.lite_normalize)) {
                            val peak = selected.litePeak(selected.soundUri?.let { Waveforms.peaks(it) })
                            if (peak > 0f) editClip { it.withLiteNormalized(peak) }
                        }
                        LiteToolChip(stringResource(R.string.lite_range_start)) { rangeStart = state.timeMs }
                        LiteToolChip(stringResource(R.string.lite_range_end)) { rangeEnd = state.timeMs }
                        LiteToolChip(stringResource(R.string.lite_silence)) {
                            val from = if (rangeStart >= 0) rangeStart else selected.startTime
                            val to = if (rangeEnd > from) rangeEnd else selected.endTime
                            editClip { it.withLiteSilence(from, to) }
                        }
                        LiteToolChip(stringResource(R.string.lite_duck)) {
                            val voices = clips.filter { it.liteTrack == LiteTrack.Voice && it.id != selected.id }
                                .map { it.startTime..it.endTime }
                            if (voices.isNotEmpty()) state.edit { it.withLiteDucking(selected.id, voices) }
                        }
                        LiteToolChip(stringResource(R.string.delete)) {
                            state.edit { it.remove(selected.id) }
                            selectedId = clips.firstOrNull { it.id != selected.id }?.id
                        }
                        Text(
                            stringResource(R.string.color),
                            color = LiteSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        for (colour in listOf<LabelColour?>(null) + LabelColour.entries) {
                            val chosen = selected.labelColour == colour
                            Box(
                                Modifier.size(28.dp).clip(LiteCutSmall)
                                    .background(
                                        if (colour == null) Color.Black
                                        else Color(colour.start).copy(alpha = 0.45f),
                                    )
                                    .border(
                                        if (chosen) 2.dp else 1.dp,
                                        if (chosen) Color.White else Color.White.copy(alpha = 0.3f),
                                        LiteCutSmall,
                                    )
                                    .clickable { editClip { it.withLabelColour(colour) } },
                                Alignment.Center,
                            ) {
                                if (colour == null) {
                                    Icon(
                                        ChromeIcons.Close,
                                        stringResource(R.string.none),
                                        Modifier.size(13.dp),
                                        tint = LiteSecondary,
                                    )
                                }
                            }
                        }
                        if (rangeStart >= 0 || rangeEnd >= 0) {
                            Text(
                                "${liteTimeMs(max(rangeStart, 0))} → ${liteTimeMs(max(rangeEnd, 0))}",
                                color = LiteLilac,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiteTimeText(state, totalMs)
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.height(30.dp).clip(LiteCutSmall).background(Color.Black)
                        .border(
                            1.dp,
                            if (referenceVisible) LiteLilac.copy(alpha = 0.6f) else LiteGrid,
                            LiteCutSmall,
                        )
                        .clickable { referenceVisible = !referenceVisible }
                        .padding(horizontal = 11.dp),
                    Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.lite_reference),
                        color = if (referenceVisible) LiteLilac else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.weight(1f))
                LiteRoundButton(ChromeIcons.SkipBack) { seek(0) }
                Spacer(Modifier.width(2.dp))
                Box(
                    Modifier.size(50.dp).clip(LiteCut).border(1.dp, Color.White.copy(alpha = 0.45f), LiteCut),
                    Alignment.Center,
                ) {
                    Box(
                        Modifier.size(42.dp).clip(LiteCutSmall).background(LiteLilac)
                            .clickable { state.playing = !state.playing },
                        Alignment.Center,
                    ) {
                        Icon(
                            if (state.playing) ChromeIcons.Pause else ChromeIcons.Play,
                            null,
                            Modifier.size(20.dp),
                            tint = LiteOnLilac,
                        )
                    }
                }
                Spacer(Modifier.width(2.dp))
                LiteRoundButton(ChromeIcons.SkipForward) { seek(totalMs) }
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier.size(40.dp).clip(LiteCutSmall).background(Color.Black)
                        .border(1.dp, LiteGrid, LiteCutSmall)
                        .clickable { rangeStart = state.timeMs },
                    Alignment.Center,
                ) {
                    Icon(PanelIcons.Keyframe, stringResource(R.string.lite_range_start), Modifier.size(15.dp), tint = LiteSecondary)
                }
            }

            Row(
                Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiteToolAction(
                    stringResource(R.string.lite_add_sfx),
                    ChromeIcons.Plus,
                    primary = true,
                    modifier = Modifier.weight(1f),
                ) { sfxOpen = true }
                LiteToolAction(
                    stringResource(R.string.lite_markers),
                    PanelIcons.Keyframe,
                    primary = false,
                    modifier = Modifier.weight(1f),
                ) { fullOpen = true }
                LiteToolAction(
                    stringResource(R.string.media_fill_fit),
                    ChromeIcons.PreviewMode,
                    primary = false,
                    modifier = Modifier.weight(1f),
                ) { fitTimeline() }
            }
        }
    }

    if (sfxOpen) {
        LiteSfxLibrary(
            state = state,
            onClose = { sfxOpen = false },
            onInserted = { id ->
                selectedId = id
                state.selectedId = id
                sfxOpen = false
            },
        )
    }

    if (fullOpen) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable { fullOpen = false },
            Alignment.BottomCenter,
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp))
                    .background(LitePanel).clickable(enabled = false) {}.padding(20.dp),
            ) {
                Text(stringResource(R.string.lite_full_title), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.lite_full_text), color = LiteSecondary, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.lite_beats, scene.beatTimes.size),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.fillMaxWidth().height(52.dp).clip(LiteCut)
                        .background(if (selected != null) LiteLilac else LiteGrid)
                        .clickable(enabled = selected != null) {
                            val layer = selected ?: return@clickable
                            val title = context.getString(R.string.frey_sound_edit)
                            scope.launch {
                                val uris = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val bridge = state.scene.freySoundBridge(layer) ?: error("no bridge")
                                        val dir = File(context.getExternalFilesDir(null) ?: error("no staged dir"), "frey-sound-bridge").apply { mkdirs() }
                                        val ext = bridge.audioMime.substringAfter('/', "").substringBefore(';').takeIf { it.isNotBlank() && it != "*" } ?: "mp3"
                                        val safeName = bridge.audioName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "audio" }
                                            .let { if (it.contains('.')) it else "$it.$ext" }
                                        val audioFile = File(dir, safeName)
                                        val input = context.contentResolver.openInputStream(
                                            android.net.Uri.parse(openableUri(layer.soundUri!!)),
                                        ) ?: error("no audio")
                                        input.use { source -> audioFile.outputStream().use { source.copyTo(it) } }
                                        val markersFile = File(
                                            dir,
                                            safeName.substringBeforeLast('.', safeName) + "." + FREY_SOUND_MARKERS_EXTENSION,
                                        )
                                        markersFile.writeText(bridge.toJson())
                                        listOf(stagedExportUri(context, audioFile), stagedExportUri(context, markersFile))
                                    }.getOrNull()
                                }
                                if (uris == null) {
                                    Toast.makeText(context, bridgeFailedText, Toast.LENGTH_LONG).show()
                                } else {
                                    runCatching { shareFiles(context, uris, "*/*", title) }
                                        .onFailure { Toast.makeText(context, bridgeFailedText, Toast.LENGTH_LONG).show() }
                                }
                                fullOpen = false
                            }
                        }.padding(vertical = 15.dp),
                    Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.lite_send_full),
                        color = if (selected != null) LiteOnLilac else LiteSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiteSheetButton(stringResource(R.string.lite_markers_copy), Modifier.weight(1f)) {
                        val layer = selected
                        val json = layer?.let { state.scene.freySoundBridge(it)?.toJson() }
                        if (json == null) {
                            Toast.makeText(context, bridgeFailedText, Toast.LENGTH_LONG).show()
                        } else {
                            clipboard.setText(AnnotatedString(json))
                            Toast.makeText(context, markersCopiedText, Toast.LENGTH_LONG).show()
                            fullOpen = false
                        }
                    }
                    LiteSheetButton(stringResource(R.string.lite_markers_paste), Modifier.weight(1f)) {
                        applyMarkersText(clipboard.getText()?.text)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiteSheetButton(stringResource(R.string.frey_sound_import_markers), Modifier.weight(1f)) {
                        markersImporter.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                    LiteSheetButton(stringResource(R.string.frey_sound_export_markers), Modifier.weight(1f)) {
                        val name = selected?.let { state.scene.freySoundBridge(it)?.audioName }
                            ?.substringBeforeLast('.') ?: "audio"
                        markersExporter.launch(
                            name.replace(Regex("[^A-Za-z0-9._-]"), "_") + "." + FREY_SOUND_MARKERS_EXTENSION,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiteSheetButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(46.dp).clip(LiteCutSmall).background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.45f), LiteCutSmall)
            .clickable(onClick = onClick).padding(horizontal = 8.dp),
        Alignment.Center,
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LiteRoundButton(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(LiteCutSmall).background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.35f), LiteCutSmall)
            .clickable(onClick = onClick),
        Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = Color.White)
    }
}

@Composable
private fun LiteToolAction(
    label: String,
    icon: ImageVector,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val content = if (primary) LiteOnLilac else Color.White
    Column(
        modifier.fillMaxHeight().clip(LiteCut)
            .background(if (primary) LiteLilac else Color.Black)
            .border(1.dp, Color.White.copy(alpha = if (primary) 1f else 0.4f), LiteCut)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.width(18.dp).height(2.dp).background(content))
        Spacer(Modifier.height(3.dp))
        Icon(icon, label, Modifier.size(17.dp), tint = content)
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = content,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LiteToolChip(label: String, onClick: () -> Unit) {
    Row(
        Modifier.height(34.dp).clip(LiteCutSmall).background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.4f), LiteCutSmall)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(5.dp).background(Color.White))
        Spacer(Modifier.width(7.dp))
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun LiteTimeText(state: EditorState, totalMs: Int) {
    Column(Modifier.width(68.dp)) {
        Text(
            liteTimeMs(state.timeMs),
            color = LiteLilac,
            fontSize = 12.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            liteTimeMs(totalMs),
            color = LiteSecondary,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun liteGridStep(viewMs: Int): Int =
    listOf(50, 100, 250, 500, 1000, 2500, 5000, 10000, 30000, 60000)
        .firstOrNull { viewMs / it <= 12 } ?: 60000

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLitePlayhead(
    state: EditorState,
    viewStart: Int,
    viewMs: Int,
) {
    val ms = state.timeMs
    val x = size.width * (ms - viewStart) / viewMs
    if (x in 0f..size.width) {
        drawLine(Color.Black, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
        drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
    } else {
        val edge = if (x < 0f) 3.dp.toPx() else size.width - 3.dp.toPx()
        drawRect(Color.White, Offset(edge - 2.dp.toPx(), 0f), Size(4.dp.toPx(), size.height))
    }
}

@Composable
private fun LiteRuler(
    state: EditorState,
    totalMs: Int,
    viewStart: Int,
    viewMs: Int,
    rangeStart: Int,
    rangeEnd: Int,
    zoom: Float,
    seek: (Int) -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onFit: () -> Unit,
    onPinch: (Float, Float, Float, Float) -> Unit,
) {
    val marks = state.scene.bookmarkMarks
    val currentViewStart by rememberUpdatedState(viewStart)
    val currentViewMs by rememberUpdatedState(viewMs)
    val currentSeek by rememberUpdatedState(seek)
    val currentPinch by rememberUpdatedState(onPinch)
    Row(Modifier.fillMaxWidth().height(36.dp).background(LiteChrome)) {
        Row(
            Modifier.width(72.dp).fillMaxHeight().background(LiteChrome).border(1.dp, LiteBorder),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.weight(1f).fillMaxHeight().clickable(onClick = onZoomOut),
                Alignment.Center,
            ) {
                Icon(ChromeIcons.Minus, stringResource(R.string.a11y_zoom_out), Modifier.size(15.dp), tint = Color.White)
            }
            Text(
                "${(zoom * 100).roundToInt()}%",
                color = LiteSecondary,
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                modifier = Modifier.clickable(onClick = onFit).padding(vertical = 10.dp),
            )
            Box(
                Modifier.weight(1f).fillMaxHeight().clickable(onClick = onZoomIn),
                Alignment.Center,
            ) {
                Icon(ChromeIcons.Plus, stringResource(R.string.a11y_zoom_in), Modifier.size(15.dp), tint = Color.White)
            }
        }
        Canvas(
            Modifier.weight(1f).fillMaxHeight().pointerInput(totalMs) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var pinching = false
                    var scrubbing = false
                    fun msAt(x: Float) = (currentViewStart + x / size.width * currentViewMs).roundToInt().coerceIn(0, totalMs)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            pinching = true
                            val centroid = event.calculateCentroid(useCurrent = true)
                            if (centroid != Offset.Unspecified) {
                                currentPinch(event.calculateZoom(), event.calculatePan().x, centroid.x, size.width.toFloat())
                            }
                            event.changes.forEach { it.consume() }
                        } else if (!pinching && pressed.size == 1) {
                            val change = pressed.first()
                            if (abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) scrubbing = true
                            if (scrubbing) currentSeek(msAt(change.position.x))
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                    if (!pinching && !scrubbing) currentSeek(msAt(down.position.x))
                }
            },
        ) {
            val stepMs = liteGridStep(viewMs)
            var ms = (viewStart / stepMs) * stepMs
            while (ms <= viewStart + viewMs) {
                val x = size.width * (ms - viewStart) / viewMs
                if (x >= 0f) {
                    drawLine(LiteGrid, Offset(x, 0f), Offset(x, size.height), 1f)
                    drawLine(
                        LiteSecondary.copy(alpha = 0.7f),
                        Offset(x, size.height - 8.dp.toPx()),
                        Offset(x, size.height),
                        1f,
                    )
                }
                ms += stepMs
            }
            if (rangeStart >= 0 && rangeEnd > rangeStart) {
                val x1 = size.width * (rangeStart - viewStart) / viewMs
                val x2 = size.width * (rangeEnd - viewStart) / viewMs
                drawRect(LiteLilac.copy(alpha = 0.18f), Offset(x1, 0f), Size(x2 - x1, size.height))
            }
            for (mark in marks) {
                if (mark.t !in viewStart..(viewStart + viewMs)) continue
                val x = size.width * (mark.t - viewStart) / viewMs
                if (mark.beat) {
                    drawLine(LiteLilac, Offset(x, 0f), Offset(x, size.height), 1.5f)
                } else {
                    drawLine(LiteMarker, Offset(x, size.height * 0.45f), Offset(x, size.height), 1.5f)
                }
            }
            drawLitePlayhead(state, viewStart, viewMs)
            val playX = size.width * (state.timeMs - viewStart) / viewMs
            if (playX in 0f..size.width) {
                val d = 5.dp.toPx()
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(playX, size.height - d * 2)
                    lineTo(playX + d, size.height - d)
                    lineTo(playX, size.height)
                    lineTo(playX - d, size.height - d)
                    close()
                }
                drawPath(path, Color.White)
            }
        }
    }
}

@Composable
private fun LiteTrackHeader(
    track: LiteTrack,
    name: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    accent: LabelColour? = null,
) {
    Row(
        modifier.background(if (selected) LiteHeaderSelected else LiteHeaderFill)
            .border(1.dp, LiteBorder)
            .padding(start = 5.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (accent != null) {
            Box(
                Modifier.width(3.dp).fillMaxHeight().padding(vertical = 5.dp)
                    .background(Color(accent.start).copy(alpha = 0.8f)),
            )
            Spacer(Modifier.width(5.dp))
        }
        Icon(
            liteTrackIcon(track),
            liteTrackLabel(track),
            Modifier.size(14.dp),
            tint = liteMutedIcon(track).copy(alpha = 0.8f),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            name,
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 10.sp,
            lineHeight = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LiteEmptyRow(
    state: EditorState,
    track: LiteTrack,
    totalMs: Int,
    viewStart: Int,
    viewMs: Int,
    modifier: Modifier = Modifier,
    seek: (Int) -> Unit,
    onPan: (Float, Float) -> Unit,
    onPinch: (Float, Float, Float, Float) -> Unit,
) {
    val currentViewStart by rememberUpdatedState(viewStart)
    val currentViewMs by rememberUpdatedState(viewMs)
    val currentSeek by rememberUpdatedState(seek)
    val currentPan by rememberUpdatedState(onPan)
    val currentPinch by rememberUpdatedState(onPinch)
    Row(modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        LiteTrackHeader(track, liteTrackLabel(track), selected = false, Modifier.width(72.dp).fillMaxHeight())
        Canvas(
            Modifier.weight(1f).fillMaxHeight().background(LiteTimelineBg)
                .pointerInput(totalMs) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var pinching = false
                        var lanePanning = false
                        var lastX = down.position.x
                        down.consume()
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                pinching = true
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (centroid != Offset.Unspecified) {
                                    currentPinch(event.calculateZoom(), event.calculatePan().x, centroid.x, size.width.toFloat())
                                }
                                event.changes.forEach { it.consume() }
                            } else if (!pinching) {
                                val change = pressed.firstOrNull { it.id == down.id }
                                if (change != null) {
                                    val totalDx = change.position.x - down.position.x
                                    val totalDy = change.position.y - down.position.y
                                    if (!lanePanning && abs(totalDx) > viewConfiguration.touchSlop &&
                                        abs(totalDx) >= abs(totalDy)
                                    ) {
                                        lanePanning = true
                                        lastX = change.position.x
                                    } else if (lanePanning) {
                                        currentPan(change.position.x - lastX, size.width.toFloat())
                                        lastX = change.position.x
                                    }
                                    change.consume()
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        if (!pinching && !lanePanning) {
                            currentSeek((currentViewStart + down.position.x / size.width * currentViewMs).roundToInt().coerceIn(0, totalMs))
                        }
                    }
                },
        ) {
            drawLiteGrid(viewStart, viewMs)
            drawLitePlayhead(state, viewStart, viewMs)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLiteGrid(viewStart: Int, viewMs: Int) {
    val stepMs = liteGridStep(viewMs)
    var ms = (viewStart / stepMs) * stepMs
    while (ms <= viewStart + viewMs) {
        val x = size.width * (ms - viewStart) / viewMs
        if (x > 0f) drawLine(LiteGridMinor, Offset(x, 0f), Offset(x, size.height), 1f)
        ms += stepMs
    }
    drawLine(LiteGrid.copy(alpha = 0.5f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1f)
}

@Composable
private fun LiteClipRow(
    state: EditorState,
    clip: Layer,
    totalMs: Int,
    viewStart: Int,
    viewMs: Int,
    selected: Boolean,
    rangeStart: Int,
    rangeEnd: Int,
    modifier: Modifier = Modifier,
    onTap: (Int) -> Unit,
    onMove: (Int) -> Unit,
    onTrim: (Int, Int) -> Unit,
    onPan: (Float, Float) -> Unit,
    onPinch: (Float, Float, Float, Float) -> Unit,
) {
    val track = clip.liteTrack
    val trackLabel = liteTrackLabel(track)
    var dragDeltaMs by remember(clip.id) { mutableIntStateOf(0) }
    var dragMode by remember(clip.id) { mutableIntStateOf(0) }
    val shownStart = when (dragMode) {
        1, 2 -> (clip.startTime + dragDeltaMs).coerceIn(0, clip.endTime - 20)
        else -> clip.startTime
    }
    val currentViewStart by rememberUpdatedState(viewStart)
    val currentViewMs by rememberUpdatedState(viewMs)
    val currentTap by rememberUpdatedState(onTap)
    val currentMove by rememberUpdatedState(onMove)
    val currentTrim by rememberUpdatedState(onTrim)
    val currentPan by rememberUpdatedState(onPan)
    val currentPinch by rememberUpdatedState(onPinch)
    val shownEnd = when (dragMode) {
        1 -> shownStart + (clip.endTime - clip.startTime)
        3 -> (clip.endTime + dragDeltaMs).coerceAtLeast(clip.startTime + 20)
        else -> clip.endTime
    }
    Row(modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        LiteTrackHeader(
            track,
            liteClipName(clip, trackLabel),
            selected,
            Modifier.width(72.dp).fillMaxHeight(),
            accent = clip.labelColour,
        )
        Canvas(
            Modifier.weight(1f).fillMaxHeight().background(LiteTimelineBg)
                .pointerInput(clip.id, totalMs, clip.startTime, clip.endTime) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val msPerPx = currentViewMs / size.width.coerceAtLeast(1).toFloat()
                        val downMs = (currentViewStart + down.position.x * msPerPx).roundToInt()
                        val clipLeftPx = (clip.startTime - currentViewStart) / msPerPx
                        val clipRightPx = (clip.endTime - currentViewStart) / msPerPx
                        val hitHalfPx = max((clipRightPx - clipLeftPx) / 2f, 28.dp.toPx())
                        val centrePx = (clipLeftPx + clipRightPx) / 2f
                        val edgePx = 14.dp.toPx()
                        val mode = when {
                            down.position.x !in (centrePx - hitHalfPx)..(centrePx + hitHalfPx) -> 0
                            down.position.x <= centrePx - hitHalfPx + edgePx -> 2
                            down.position.x >= centrePx + hitHalfPx - edgePx -> 3
                            else -> 1
                        }
                        var totalDx = 0f
                        var dragging = false
                        var lanePanning = false
                        var lastX = down.position.x
                        var pinching = false
                        down.consume()
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                pinching = true
                                dragging = false
                                lanePanning = false
                                dragMode = 0
                                dragDeltaMs = 0
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (centroid != Offset.Unspecified) {
                                    currentPinch(event.calculateZoom(), event.calculatePan().x, centroid.x, size.width.toFloat())
                                }
                                event.changes.forEach { it.consume() }
                            } else if (!pinching) {
                                val change = pressed.firstOrNull { it.id == down.id }
                                if (change != null) {
                                    totalDx = change.position.x - down.position.x
                                    val totalDy = change.position.y - down.position.y
                                    if (mode != 0 && abs(totalDx) > viewConfiguration.touchSlop / 2 &&
                                        abs(totalDx) >= abs(totalDy)
                                    ) {
                                        dragging = true
                                        dragMode = mode
                                        dragDeltaMs = (totalDx * msPerPx).roundToInt()
                                    } else if (mode == 0 && !lanePanning &&
                                        abs(totalDx) > viewConfiguration.touchSlop &&
                                        abs(totalDx) >= abs(totalDy)
                                    ) {
                                        lanePanning = true
                                        lastX = change.position.x
                                    } else if (mode == 0 && lanePanning) {
                                        currentPan(change.position.x - lastX, size.width.toFloat())
                                        lastX = change.position.x
                                    }
                                    change.consume()
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        if (pinching || lanePanning) {

                        } else if (dragging) {
                            val delta = (totalDx * msPerPx).roundToInt()
                            when (mode) {
                                1 -> currentMove((clip.startTime + delta).coerceAtLeast(0))
                                2 -> currentTrim(
                                    (clip.startTime + delta).coerceIn(0, clip.endTime - 20),
                                    clip.endTime,
                                )
                                3 -> currentTrim(
                                    clip.startTime,
                                    (clip.endTime + delta).coerceAtLeast(clip.startTime + 20),
                                )
                            }
                        } else {
                            currentTap(downMs.coerceIn(0, totalMs))
                        }
                        dragMode = 0
                        dragDeltaMs = 0
                    }
                },
        ) {
            drawLiteGrid(viewStart, viewMs)
            val actualLeft = size.width * (shownStart - viewStart) / viewMs
            val actualRight = size.width * (shownEnd - viewStart) / viewMs
            val minWidth = 40.dp.toPx()
            val centre = (actualLeft + actualRight) / 2f
            val left = if (actualRight - actualLeft < minWidth) centre - minWidth / 2f else actualLeft
            val right = if (actualRight - actualLeft < minWidth) centre + minWidth / 2f else actualRight
            if (right > 0f && left < size.width) {
                val top = 1.dp.toPx()
                val height = size.height - 2.dp.toPx()
                drawRect(
                    if (selected) Color(0xFF242424) else LiteClipFill,
                    Offset(left, top),
                    Size(right - left, height),
                )
                clip.labelColour?.let { colour ->
                    drawRect(
                        Color(colour.start).copy(alpha = if (selected) 0.38f else 0.27f),
                        Offset(left, top),
                        Size(right - left, height),
                    )
                }
                drawRect(
                    if (selected) Color.White
                    else clip.labelColour?.let { Color(it.start).copy(alpha = 0.75f) } ?: LiteBorder,
                    Offset(left, top),
                    Size(right - left, height),
                    style = Stroke(if (selected) 1.5.dp.toPx() else 1f),
                )
                val handleW = 5.dp.toPx()
                drawRect(Color.White, Offset(left, top), Size(handleW, height))
                drawRect(Color.White, Offset(right - handleW, top), Size(handleW, height))
                drawRect(Color.Black, Offset(left + 2.dp.toPx(), top + height / 2 - 5.dp.toPx()), Size(1.dp.toPx(), 10.dp.toPx()))
                drawRect(Color.Black, Offset(right - 3.dp.toPx(), top + height / 2 - 5.dp.toPx()), Size(1.dp.toPx(), 10.dp.toPx()))
                val midY = size.height / 2
                val room = size.height / 2 - 4.dp.toPx()
                val peaks = clip.soundUri?.let { Waveforms.peaks(it) }
                val inMs = (clip.node["inTime"]?.toDoubleOrNull() ?: 0.0) + (shownStart - clip.startTime)
                val spanMs = (shownEnd - shownStart).coerceAtLeast(1).toDouble()
                val waveLeft = max(left + handleW + 2.dp.toPx(), actualLeft)
                val waveRight = minOf(right - handleW - 2.dp.toPx(), max(actualRight, waveLeft + 4.dp.toPx()))
                val column = 2.dp.toPx()
                var x = waveLeft
                while (x < waveRight) {
                    val fraction = if (actualRight > actualLeft) {
                        ((x - actualLeft) / (actualRight - actualLeft)).coerceIn(0f, 1f)
                    } else {
                        0.5f
                    }
                    val localMs = fraction * spanMs
                    val peak = peaks?.peak(
                        inMs + localMs,
                        inMs + localMs + spanMs * column / max(right - left, 1f),
                    ) ?: 0.35f
                    val half = max(2f, peak * room)
                    drawLine(
                        Color.White.copy(alpha = if (selected) 1f else 0.55f),
                        Offset(x, midY - half),
                        Offset(x, midY + half),
                        1.5f,
                    )
                    x += column
                }
                if (actualRight - actualLeft >= 56.dp.toPx()) {
                    var gx = actualLeft
                    var previous: Offset? = null
                    while (gx <= actualRight) {
                        val ms = shownStart + ((gx - actualLeft) / (actualRight - actualLeft) * spanMs).roundToInt()
                        val gain = clip.gainAtMs(ms).coerceIn(0f, 2f) / 2f
                        val point = Offset(gx, size.height - 4.dp.toPx() - gain * (size.height - 8.dp.toPx()))
                        previous?.let {
                            drawLine(Color.White.copy(alpha = 0.65f), it, point, 1f)
                        }
                        if ((gx - actualLeft) % (36.dp.toPx()) < 6.dp.toPx()) {
                            drawRect(Color.White, Offset(point.x - 2.dp.toPx(), point.y - 2.dp.toPx()), Size(4.dp.toPx(), 4.dp.toPx()))
                        }
                        previous = point
                        gx += 6.dp.toPx()
                    }
                }
            }
            if (rangeStart >= 0 && rangeEnd > rangeStart) {
                val x1 = size.width * (rangeStart - viewStart) / viewMs
                val x2 = size.width * (rangeEnd - viewStart) / viewMs
                drawRect(Color.White.copy(alpha = 0.14f), Offset(x1, 0f), Size(x2 - x1, size.height))
            }
            drawLitePlayhead(state, viewStart, viewMs)
        }
    }
}

@Composable
private fun LiteSlider(fraction: Float, modifier: Modifier, set: (Float) -> Unit) {
    Canvas(
        modifier.height(36.dp).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                fun move(x: Float) = set((x / size.width).coerceIn(0f, 1f))
                down.consume()
                move(down.position.x)
                do {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.pressed) {
                        change.consume()
                        move(change.position.x)
                    }
                } while (event.changes.any { it.pressed })
            }
        },
    ) {
        val y = size.height / 2
        val x = size.width * fraction.coerceIn(0f, 1f)
        drawLine(LiteGrid, Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(LiteLilac, Offset(0f, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
        drawRect(LiteLilac, Offset(x - 7.dp.toPx(), y - 7.dp.toPx()), Size(14.dp.toPx(), 14.dp.toPx()))
    }
}

@Composable
private fun LiteSfxLibrary(state: EditorState, onClose: () -> Unit, onInserted: (Long) -> Unit) {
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
    val insertedText = stringResource(R.string.sfx_inserted)

    fun importUris(uris: List<android.net.Uri>) {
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
            val media = audioDeclaration(context, android.net.Uri.fromFile(file)) ?: return@launch
            val atMs = state.scene.nearestBeatMs(state.timeMs) ?: state.timeMs
            val layer = (state.scene.audioLayer(media, state.scene.frameAt(atMs)) ?: return@launch).withLabel(entry.title)
            state.edit { it.add(layer, listOf(media)) }
            withContext(Dispatchers.IO) { store.markUsed(entry.id) }
            preview.stop()
            Toast.makeText(context, insertedText, Toast.LENGTH_SHORT).show()
            onInserted(layer.id)
        }
    }

    Column(
        Modifier.fillMaxSize().background(LiteScreen).windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(LiteChrome).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(LiteCutSmall).clickable(onClick = onClose), Alignment.Center) {
                Icon(ChromeIcons.Back, stringResource(R.string.action_close), Modifier.size(21.dp), tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.lite_add_sfx).uppercase(),
                    color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp, maxLines = 1,
                )
                Text(
                    stringResource(R.string.lite_title),
                    color = LiteSecondary, fontSize = 10.sp, maxLines = 1,
                )
            }
            Box(Modifier.width(26.dp).height(3.dp).background(Color.White))
            Spacer(Modifier.width(10.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LiteToolChip(stringResource(R.string.sfx_import_files)) {
                if (!importing) fileImporter.launch(arrayOf("audio/*"))
            }
            LiteToolChip(stringResource(R.string.sfx_import_folder)) {
                if (!importing) folderImporter.launch(null)
            }
        }
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp).clip(LiteCutSmall)
                .background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.4f), LiteCutSmall)
                .padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            if (query.isEmpty()) {
                Text(stringResource(R.string.sfx_search_hint), color = LiteSecondary, fontSize = 13.sp)
            }
            BasicTextField(
                query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp),
                cursorBrush = SolidColor(Color.White),
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LiteFilterChip(stringResource(R.string.sfx_filter_all), filter == SfxFilter.All) { filter = SfxFilter.All }
            LiteFilterChip(stringResource(R.string.sfx_filter_favorites), filter == SfxFilter.Favorites) { filter = SfxFilter.Favorites }
            LiteFilterChip(stringResource(R.string.sfx_filter_recents), filter == SfxFilter.Recents) { filter = SfxFilter.Recents }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (visible.isEmpty()) item {
                Text(
                    stringResource(if (entries.isEmpty()) R.string.sfx_empty else R.string.sfx_search_empty),
                    color = LiteSecondary, fontSize = 13.sp, lineHeight = 18.sp,
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            }
            items(visible, key = { it.id }) { entry ->
                val uri = android.net.Uri.fromFile(store.fileFor(entry)).toString()
                val playing = preview.uri == uri
                Column(
                    Modifier.fillMaxWidth().clip(LiteCut)
                        .background(if (playing) Color.White else Color(0xFF101010))
                        .border(1.dp, Color.White.copy(alpha = 0.45f), LiteCut)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(38.dp).clip(LiteCutSmall)
                                .background(if (playing) Color.Black else Color.White)
                                .clickable { preview.toggle(uri) },
                            Alignment.Center,
                        ) {
                            Icon(
                                if (playing) ChromeIcons.Pause else ChromeIcons.Play,
                                stringResource(R.string.sfx_preview), Modifier.size(18.dp),
                                tint = if (playing) Color.White else Color.Black,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.title,
                                color = if (playing) Color.Black else Color.White,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "%.1fs".format(entry.durationMs / 1000f),
                                color = if (playing) Color.DarkGray else LiteSecondary,
                                fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                            )
                        }
                        Box(
                            Modifier.size(38.dp).clip(LiteCutSmall)
                                .border(1.dp, if (playing) Color.Black.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.4f), LiteCutSmall)
                                .clickable {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { store.setFavorite(entry.id, !entry.favorite) }
                                        rev++
                                    }
                                },
                            Alignment.Center,
                        ) {
                            Icon(
                                if (entry.favorite) PanelIcons.StarFilled else PanelIcons.Star,
                                stringResource(R.string.sfx_favorite), Modifier.size(18.dp),
                                tint = if (playing) Color.Black else Color.White,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier.height(38.dp).clip(LiteCutSmall)
                                .background(if (playing) Color.Black else Color.White)
                                .clickable { insert(entry) }
                                .padding(horizontal = 14.dp),
                            Alignment.Center,
                        ) {
                            Text(
                                stringResource(R.string.sfx_insert),
                                color = if (playing) Color.White else Color.Black,
                                fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LiteSfxWaveform(uri, entry.durationMs, playing) { preview.toggle(uri) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LiteFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(34.dp).clip(LiteCutSmall)
            .background(if (selected) Color.White else Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.5f), LiteCutSmall)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        Alignment.Center,
    ) {
        Text(
            label.uppercase(),
            color = if (selected) Color.Black else Color.White,
            fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, maxLines = 1,
        )
    }
}

@Composable
private fun LiteSfxWaveform(uri: String, durationMs: Long, playing: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val peaks = Waveforms.peaks(uri)
    if (peaks == null) Waveforms.request(context, uri)
    Canvas(
        Modifier.fillMaxWidth().height(40.dp).clip(LiteCutSmall)
            .background(if (playing) Color(0xFFE8E8E8) else Color.Black)
            .border(1.dp, if (playing) Color.Black.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.25f), LiteCutSmall)
            .clickable(onClick = onClick),
    ) {
        val bars = 56
        val step = size.width / bars
        for (i in 0 until bars) {
            val from = durationMs * i / bars.toDouble()
            val to = durationMs * (i + 1) / bars.toDouble()
            val peak = peaks?.peak(from, to) ?: 0.08f
            val h = (size.height * (0.08f + 0.84f * peak)).coerceAtLeast(3.dp.toPx())
            val x = step * i + step / 2
            drawLine(
                if (playing) Color.Black else Color.White.copy(alpha = 0.75f),
                Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2),
                strokeWidth = 2.dp.toPx(),
            )
        }
    }
}
