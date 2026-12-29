package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.audio.LiteTrack
import app.absentmotion.audio.Waveforms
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
import app.absentmotion.editor.split
import app.absentmotion.library.FREY_SOUND_MARKERS_EXTENSION
import app.absentmotion.library.freySoundBridge
import app.absentmotion.library.openableUri
import app.absentmotion.library.toJson
import app.absentmotion.model.Layer
import app.absentmotion.platform.BackHandler
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.platform.shareFiles
import app.absentmotion.platform.stagedExportUri
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LiteScreen = Color(0xFF08080A)
private val LiteChrome = Color(0xFF0E1116)
private val LiteTimelineBg = Color(0xFF0A0C0F)
private val LiteHeaderFill = Color(0xFF0B0F14)
private val LiteHeaderSelected = Color(0xFF141922)
private val LiteClipFill = Color(0xFF10151D)
private val LitePanel = Color(0xFF12151C)
private val LiteStage = Color(0xFF08080B)
private val LiteBorder = Color(0xFF2A3342).copy(alpha = 0.6f)
private val LiteGrid = Color(0xFF1E2530)
private val LiteGridMinor = Color(0xFF141A24)
private val LiteLilac = Color(0xFFCDB4FF)
private val LiteOnLilac = Color(0xFF14141A)
private val LiteSecondary = Color(0xFFA8B2C4)
private val LiteMarker = Color(0xFF4D7CFF)

private fun liteMutedIcon(track: LiteTrack): Color = when (track) {
    LiteTrack.Music -> Color(0xFFD98BAE)
    LiteTrack.Sfx -> Color(0xFFD9A36B)
    LiteTrack.Voice -> Color(0xFF7FA6D9)
    LiteTrack.Video -> Color(0xFF9C93C4)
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
    var referenceVisible by remember { mutableStateOf(true) }
    val bridgeFailedText = stringResource(R.string.frey_sound_bridge_failed)
    BackHandler { if (fullOpen) fullOpen = false else onClose() }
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
        val previewHeight = (maxHeight * 0.30f).coerceIn(150.dp, 250.dp)
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(48.dp).background(LiteChrome).padding(start = 2.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose), Alignment.Center) {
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
                    Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(LiteLilac)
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
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose), Alignment.Center) {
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
                    Modifier.size(44.dp).clip(CircleShape)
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
                }
            }

            Column(
                Modifier.weight(1f).fillMaxWidth().background(LiteTimelineBg)
                    .verticalScroll(rememberScrollState()),
            ) {
                LiteRuler(state, totalMs, rangeStart, rangeEnd) { seek(it) }
                Spacer(Modifier.height(4.dp))
                if (clips.isEmpty()) {
                    for (track in LiteTrack.entries) {
                        LiteEmptyRow(state, track, totalMs) { seek(it) }
                    }
                    Text(
                        stringResource(R.string.lite_empty),
                        color = LiteSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(start = 80.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
                    )
                }
                for (clip in clips) {
                    LiteClipRow(state, clip, totalMs, clip.id == selectedId, rangeStart, rangeEnd) { ms ->
                        selectedId = clip.id
                        state.selectedId = clip.id
                        seek(ms)
                    }
                }
            }

            if (selected != null) {
                Column(
                    Modifier.fillMaxWidth().background(LitePanel).border(1.dp, LiteBorder),
                ) {
                    Row(
                        Modifier.fillMaxWidth().height(40.dp).padding(start = 12.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            liteClipName(selected, liteTrackLabel(selected.liteTrack)),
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
                            .padding(horizontal = 10.dp, vertical = 6.dp),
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
                Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.height(30.dp).clip(RoundedCornerShape(50)).background(Color.Black)
                        .border(
                            1.dp,
                            if (referenceVisible) LiteLilac.copy(alpha = 0.6f) else LiteGrid,
                            RoundedCornerShape(50),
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
                    Modifier.size(50.dp).clip(CircleShape).background(LiteLilac.copy(alpha = 0.16f)),
                    Alignment.Center,
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(LiteLilac)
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
                    Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(Color.Black)
                        .border(1.dp, LiteGrid, RoundedCornerShape(13.dp))
                        .clickable { rangeStart = state.timeMs },
                    Alignment.Center,
                ) {
                    Icon(PanelIcons.Keyframe, stringResource(R.string.lite_range_start), Modifier.size(15.dp), tint = LiteSecondary)
                }
            }

            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiteToolAction(
                    stringResource(R.string.lite_add_sfx),
                    ChromeIcons.Plus,
                    primary = true,
                    modifier = Modifier.weight(1f),
                ) {
                    onClose()
                    state.animationPresetsOpen = true
                }
                LiteToolAction(
                    stringResource(R.string.lite_send_full),
                    ChromeIcons.Share,
                    primary = false,
                    modifier = Modifier.weight(1f),
                ) { fullOpen = true }
                LiteToolAction(
                    stringResource(R.string.lite_full_chip),
                    ChromeIcons.Sparkles,
                    primary = false,
                    modifier = Modifier.weight(1f),
                ) { fullOpen = true }
            }
        }
    }

    if (fullOpen) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable { fullOpen = false },
            Alignment.BottomCenter,
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(LitePanel).clickable(enabled = false) {}.padding(20.dp),
            ) {
                Text(stringResource(R.string.lite_full_title), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.lite_full_text), color = LiteSecondary, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(50))
                        .background(if (selected != null) LiteLilac else LiteGrid)
                        .clickable(enabled = selected != null) {
                            val layer = selected ?: return@clickable
                            val title = context.getString(R.string.frey_sound_edit)
                            scope.launch {
                                val uris = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val bridge = state.scene.freySoundBridge(layer) ?: error("no bridge")
                                        val dir = File(context.cacheDir, "frey-sound-bridge").apply { mkdirs() }
                                        val safeName = bridge.audioName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "audio" }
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
            }
        }
    }
}

@Composable
private fun LiteRoundButton(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Color.Black)
            .border(1.dp, LiteGrid, CircleShape)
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
    val content = if (primary) LiteOnLilac else LiteSecondary
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(50))
            .background(if (primary) LiteLilac else Color.Black)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, Modifier.size(19.dp), tint = content)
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
    Box(
        Modifier.height(44.dp).clip(RoundedCornerShape(50)).background(Color.Black)
            .border(1.dp, LiteGrid, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun LiteRuler(state: EditorState, totalMs: Int, rangeStart: Int, rangeEnd: Int, seek: (Int) -> Unit) {
    val marks = state.scene.bookmarkMarks
    Row(Modifier.fillMaxWidth().height(36.dp).background(LiteChrome)) {
        Box(Modifier.width(72.dp).fillMaxHeight().background(LiteChrome).border(1.dp, LiteBorder))
        Canvas(
            Modifier.weight(1f).fillMaxHeight().pointerInput(totalMs) {
                detectTapGestures { offset -> seek((offset.x / size.width * totalMs).roundToInt()) }
            },
        ) {
            val stepMs = when {
                totalMs <= 15000 -> 1000
                totalMs <= 60000 -> 5000
                else -> 10000
            }
            var ms = 0
            while (ms <= totalMs) {
                val x = size.width * ms / totalMs
                drawLine(LiteGrid, Offset(x, 0f), Offset(x, size.height), 1f)
                drawLine(
                    LiteSecondary.copy(alpha = 0.7f),
                    Offset(x, size.height - 8.dp.toPx()),
                    Offset(x, size.height),
                    1f,
                )
                ms += stepMs
            }
            if (rangeStart >= 0 && rangeEnd > rangeStart) {
                val x1 = size.width * rangeStart / totalMs
                val x2 = size.width * rangeEnd / totalMs
                drawRect(LiteLilac.copy(alpha = 0.18f), Offset(x1, 0f), Size(x2 - x1, size.height))
            }
            for (mark in marks) {
                if (mark.t !in 0..totalMs) continue
                val x = size.width * mark.t / totalMs
                if (mark.beat) {
                    drawLine(LiteLilac, Offset(x, 0f), Offset(x, size.height), 1.5f)
                } else {
                    drawLine(LiteMarker, Offset(x, size.height * 0.45f), Offset(x, size.height), 1.5f)
                }
            }
            val playX = size.width * state.timeMs.coerceIn(0, totalMs) / totalMs
            drawLine(Color.White.copy(alpha = 0.9f), Offset(playX, 0f), Offset(playX, size.height), 1.dp.toPx())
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

@Composable
private fun LiteTrackHeader(track: LiteTrack, name: String, selected: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier.background(if (selected) LiteHeaderSelected else LiteHeaderFill)
            .border(1.dp, LiteBorder)
            .padding(start = 8.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
private fun LiteEmptyRow(state: EditorState, track: LiteTrack, totalMs: Int, seek: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(40.dp).padding(vertical = 1.dp)) {
        LiteTrackHeader(track, liteTrackLabel(track), selected = false, Modifier.width(72.dp).fillMaxHeight())
        Canvas(
            Modifier.weight(1f).fillMaxHeight().background(LiteTimelineBg)
                .pointerInput(totalMs) {
                    detectTapGestures { offset -> seek((offset.x / size.width * totalMs).roundToInt()) }
                },
        ) {
            drawLiteGrid(totalMs)
            val playX = size.width * state.timeMs.coerceIn(0, totalMs) / totalMs
            drawLine(Color.White.copy(alpha = 0.9f), Offset(playX, 0f), Offset(playX, size.height), 1.dp.toPx())
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLiteGrid(totalMs: Int) {
    val stepMs = when {
        totalMs <= 15000 -> 1000
        totalMs <= 60000 -> 5000
        else -> 10000
    }
    var ms = stepMs
    while (ms < totalMs) {
        val x = size.width * ms / totalMs
        drawLine(LiteGridMinor, Offset(x, 0f), Offset(x, size.height), 1f)
        ms += stepMs
    }
    drawLine(LiteGrid.copy(alpha = 0.5f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1f)
}

@Composable
private fun LiteClipRow(
    state: EditorState,
    clip: Layer,
    totalMs: Int,
    selected: Boolean,
    rangeStart: Int,
    rangeEnd: Int,
    onTap: (Int) -> Unit,
) {
    val track = clip.liteTrack
    val trackLabel = liteTrackLabel(track)
    Row(
        Modifier.fillMaxWidth().height(if (selected) 64.dp else 40.dp).padding(vertical = 1.dp),
    ) {
        LiteTrackHeader(
            track,
            liteClipName(clip, trackLabel),
            selected,
            Modifier.width(72.dp).fillMaxHeight(),
        )
        Canvas(
            Modifier.weight(1f).fillMaxHeight().background(LiteTimelineBg)
                .pointerInput(clip.id, totalMs) {
                    detectTapGestures { offset -> onTap((offset.x / size.width * totalMs).roundToInt()) }
                },
        ) {
            drawLiteGrid(totalMs)
            val left = size.width * clip.startTime / totalMs
            val right = size.width * clip.endTime.coerceAtMost(totalMs) / totalMs
            if (right > left) {
                val top = 1.dp.toPx()
                val height = size.height - 2.dp.toPx()
                drawRect(
                    lerp(LiteClipFill, liteMutedIcon(track), 0.10f),
                    Offset(left, top),
                    Size(right - left, height),
                )
                drawRect(
                    LiteBorder,
                    Offset(left, top),
                    Size(right - left, height),
                    style = Stroke(1f),
                )
                drawRect(
                    liteMutedIcon(track),
                    Offset(left, top),
                    Size(4.dp.toPx().coerceAtMost(right - left), height),
                )
                val centre = size.height / 2
                val room = size.height / 2 - 3.dp.toPx()
                val peaks = clip.soundUri?.let { Waveforms.peaks(it) }
                val inMs = clip.node["inTime"]?.toDoubleOrNull() ?: 0.0
                val spanMs = (clip.endTime - clip.startTime).coerceAtLeast(1).toDouble()
                val column = 2.dp.toPx()
                var x = left + 5.dp.toPx()
                while (x < right) {
                    val localMs = (x - left) / (right - left) * spanMs
                    val peak = peaks?.peak(
                        inMs + localMs,
                        inMs + localMs + spanMs * column / (right - left),
                    ) ?: 0.18f
                    val half = max(1f, peak * room)
                    drawLine(
                        Color.White.copy(alpha = if (selected) 1f else 0.5f),
                        Offset(x, centre - half),
                        Offset(x, centre + half),
                        1.5f,
                    )
                    x += column
                }
                var gx = left
                var previous: Offset? = null
                while (gx <= right) {
                    val ms = clip.startTime + ((gx - left) / (right - left) * spanMs).roundToInt()
                    val gain = clip.gainAtMs(ms).coerceIn(0f, 2f) / 2f
                    val point = Offset(gx, size.height - 4.dp.toPx() - gain * (size.height - 8.dp.toPx()))
                    previous?.let {
                        drawLine(Color.White.copy(alpha = 0.65f), it, point, 1f)
                    }
                    if ((gx - left) % (36.dp.toPx()) < 6.dp.toPx()) {
                        drawCircle(LiteLilac, 3.dp.toPx(), point)
                    }
                    previous = point
                    gx += 6.dp.toPx()
                }
                if (selected) {
                    drawRect(
                        LiteLilac.copy(alpha = 0.8f),
                        Offset(left, top),
                        Size(right - left, height),
                        style = Stroke(1.dp.toPx()),
                    )
                }
            }
            if (rangeStart >= 0 && rangeEnd > rangeStart) {
                val x1 = size.width * rangeStart / totalMs
                val x2 = size.width * rangeEnd / totalMs
                drawRect(LiteLilac.copy(alpha = 0.14f), Offset(x1, 0f), Size(x2 - x1, size.height))
            }
            val playX = size.width * state.timeMs.coerceIn(0, totalMs) / totalMs
            drawLine(Color.White.copy(alpha = 0.9f), Offset(playX, 0f), Offset(playX, size.height), 1.dp.toPx())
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
        drawCircle(LiteLilac, 8.dp.toPx(), Offset(x, y))
    }
}
