package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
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
import app.absentmotion.platform.stagedExportUri
import app.absentmotion.library.toJson
import app.absentmotion.model.Layer
import app.absentmotion.platform.BackHandler
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.platform.shareFiles
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LiteBg = Color(0xFF0B0E14)
private val LitePanel = Color(0xFF161C28)
private val LitePanelHi = Color(0xFF1E2635)
private val LiteLilac = Color(0xFFC4B0F0)
private val LiteOnLilac = Color(0xFF0B0E14)
private val LiteText = Color(0xFFFFFFFF)
private val LiteDim = Color(0x99FFFFFF)
private val LiteBorder = Color(0xFF2A3448)
private val LitePink = Color(0xFFF2A7A7)
private val LiteClip = Color(0xFF232D3F)

private fun liteTrackColor(track: LiteTrack): Color = when (track) {
    LiteTrack.Voice -> Color(0xFFFFFFFF)
    LiteTrack.Music -> LiteLilac
    LiteTrack.Sfx -> Color(0xFF9D86D8)
    LiteTrack.Video -> Color(0xFF8E8EA3)
}

private val LiteUuid = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F-]{27,}$")

private fun liteClipName(clip: Layer, trackLabel: String): String {
    val raw = clip.label.substringAfterLast('/').substringBeforeLast('.').trim()
    return if (raw.isBlank() || LiteUuid.matches(raw)) trackLabel else raw
}

private fun liteTime(ms: Int): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    return "%d:%02d".format(total / 60, total % 60)
}

private fun liteTimeMs(ms: Int): String {
    val safe = ms.coerceAtLeast(0)
    return "%02d:%02d.%03d".format(safe / 60000, (safe / 1000) % 60, safe % 1000)
}

@Composable
internal fun FreySoundLiteScreen(state: EditorState, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scene = state.scene
    val clips = scene.liteClips()
    val totalMs = max(scene.totalTime, clips.maxOfOrNull { it.endTime } ?: 0).coerceAtLeast(1000)
    var selectedId by remember { mutableStateOf(state.selectedId?.takeIf { id -> clips.any { it.id == id } } ?: clips.firstOrNull()?.id) }
    val selected = clips.firstOrNull { it.id == selectedId }
    var rangeStart by remember { mutableIntStateOf(-1) }
    var rangeEnd by remember { mutableIntStateOf(-1) }
    var fullOpen by remember { mutableStateOf(false) }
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

    Column(Modifier.fillMaxSize().background(LiteBg).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.lite_title), color = LiteText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
                Text(stringResource(R.string.lite_subtitle), color = LiteDim, fontSize = 13.sp)
            }
            Box(
                Modifier.clip(RoundedCornerShape(50)).border(1.dp, LiteLilac, RoundedCornerShape(50))
                    .clickable { fullOpen = true }.padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.lite_full_chip), color = LiteLilac, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(50)).background(LitePanel).clickable(onClick = onClose), Alignment.Center) {
                Icon(ChromeIcons.Close, stringResource(R.string.action_close), Modifier.size(20.dp), tint = LiteText)
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(LiteText))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.lite_reference).uppercase(), color = LiteText, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
            if (scene.beatTimes.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.lite_beats, scene.beatTimes.size), color = LiteLilac, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(190.dp).background(Color.Black)) {
            Preview(state, Modifier.fillMaxSize())
        }
        Canvas(Modifier.fillMaxWidth().height(3.dp)) {
            drawRect(LitePink.copy(alpha = 0.35f), size = size)
            val done = size.width * state.timeMs.coerceIn(0, totalMs) / totalMs
            drawRect(LitePink, size = Size(done, size.height))
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            LiteRuler(state, totalMs, rangeStart, rangeEnd) { seek(it) }
            if (clips.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(24.dp)).background(LitePanel).border(1.dp, LiteBorder, RoundedCornerShape(24.dp)).padding(18.dp), Alignment.Center) {
                    Text(stringResource(R.string.lite_empty), color = LiteDim, fontSize = 14.sp)
                }
            }
            for (clip in clips) {
                LiteClipRow(state, clip, totalMs, clip.id == selectedId, rangeStart, rangeEnd) { ms ->
                    selectedId = clip.id
                    state.selectedId = clip.id
                    seek(ms)
                }
                Spacer(Modifier.height(6.dp))
            }

            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(LitePanel).border(1.dp, LiteBorder, RoundedCornerShape(24.dp)).padding(16.dp)) {
                Column {
                    Text(
                        selected?.let { liteClipName(it, stringResource(when (it.liteTrack) {
                            LiteTrack.Voice -> R.string.lite_track_voice
                            LiteTrack.Music -> R.string.lite_track_music
                            LiteTrack.Sfx -> R.string.lite_track_sfx
                            LiteTrack.Video -> R.string.lite_track_video
                        })) } ?: stringResource(R.string.lite_selected_none),
                        color = LiteText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (selected != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.lite_volume), color = LiteDim, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                            LiteSlider(selected.gain.coerceIn(0f, 2f) / 2f, Modifier.weight(1f)) { fraction ->
                                editClip { it.withLiteVolume(fraction * 2f) }
                            }
                            Text("${(selected.gain * 100).roundToInt()}%", color = LiteText, fontSize = 12.sp, modifier = Modifier.width(48.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        LiteButtonRow(
                            listOf(
                                stringResource(R.string.lite_fade_in) to { editClip { it.withLiteFade(600, 0) } },
                                stringResource(R.string.lite_fade_out) to { editClip { it.withLiteFade(0, 900) } },
                            ),
                        )
                        Spacer(Modifier.height(8.dp))
                        LiteButtonRow(
                            listOf(
                                stringResource(R.string.lite_split) to {
                                    state.selectedId = selected.id
                                    state.split()
                                },
                                stringResource(R.string.lite_normalize) to {
                                    val peak = selected.litePeak(selected.soundUri?.let { Waveforms.peaks(it) })
                                    if (peak > 0f) editClip { it.withLiteNormalized(peak) }
                                },
                            ),
                        )
                        Spacer(Modifier.height(8.dp))
                        LiteButtonRow(
                            listOf(
                                stringResource(R.string.lite_range_start) to { rangeStart = state.timeMs },
                                stringResource(R.string.lite_range_end) to { rangeEnd = state.timeMs },
                            ),
                        )
                        Spacer(Modifier.height(8.dp))
                        LiteButtonRow(
                            listOf(
                                stringResource(R.string.lite_silence) to {
                                    val from = if (rangeStart >= 0) rangeStart else selected.startTime
                                    val to = if (rangeEnd > from) rangeEnd else selected.endTime
                                    editClip { it.withLiteSilence(from, to) }
                                },
                                stringResource(R.string.lite_duck) to {
                                    val voices = clips.filter { it.liteTrack == LiteTrack.Voice && it.id != selected.id }
                                        .map { it.startTime..it.endTime }
                                    if (voices.isNotEmpty()) state.edit { it.withLiteDucking(selected.id, voices) }
                                },
                            ),
                        )
                        if (rangeStart >= 0 || rangeEnd >= 0) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "${liteTime(max(rangeStart, 0))} → ${liteTime(max(rangeEnd, 0))}",
                                color = LiteLilac, fontSize = 12.sp,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(LitePanelHi).border(1.dp, LiteBorder, RoundedCornerShape(16.dp))
                        .clickable { onClose(); state.animationPresetsOpen = true }.padding(vertical = 14.dp),
                    Alignment.Center,
                ) {
                    Text(stringResource(R.string.lite_add_sfx), color = LiteText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(LiteLilac)
                        .clickable { fullOpen = true }.padding(vertical = 14.dp),
                    Alignment.Center,
                ) {
                    Text(stringResource(R.string.lite_send_full), color = LiteOnLilac, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF0D1119)).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(liteTimeMs(state.timeMs), color = LiteText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(liteTimeMs(totalMs), color = LiteDim, fontSize = 12.sp)
            }
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(50)).background(LitePanelHi).clickable { seek(state.timeMs - 5000) }, Alignment.Center) {
                Text("<", color = LiteText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(62.dp).clip(RoundedCornerShape(50)).background(Color.White)
                    .clickable { state.playing = !state.playing },
                Alignment.Center,
            ) {
                Icon(if (state.playing) ChromeIcons.Pause else ChromeIcons.Play, null, Modifier.size(28.dp), tint = Color.Black)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(50)).background(LitePanelHi).clickable { seek(state.timeMs + 5000) }, Alignment.Center) {
                Text(">", color = LiteText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (fullOpen) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable { fullOpen = false }, Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(LitePanel)
                    .clickable(enabled = false) {}.padding(20.dp),
            ) {
                Text(stringResource(R.string.lite_full_title), color = LiteText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.lite_full_text), color = LiteDim, fontSize = 14.sp)
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LiteLilac)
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
                                        val input = context.contentResolver.openInputStream(android.net.Uri.parse(openableUri(layer.soundUri!!)))
                                            ?: error("no audio")
                                        input.use { source -> audioFile.outputStream().use { source.copyTo(it) } }
                                        val markersFile = File(dir, safeName.substringBeforeLast('.', safeName) + "." + FREY_SOUND_MARKERS_EXTENSION)
                                        markersFile.writeText(bridge.toJson())
                                        listOf(stagedExportUri(context, audioFile), stagedExportUri(context, markersFile))
                                    }.getOrNull()
                                }
                                if (uris == null) Toast.makeText(context, bridgeFailedText, Toast.LENGTH_LONG).show()
                                else runCatching { shareFiles(context, uris, "*/*", title) }
                                    .onFailure { Toast.makeText(context, bridgeFailedText, Toast.LENGTH_LONG).show() }
                                fullOpen = false
                            }
                        }.padding(vertical = 15.dp),
                    Alignment.Center,
                ) {
                    Text(stringResource(R.string.lite_send_full), color = LiteOnLilac, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun LiteRuler(state: EditorState, totalMs: Int, rangeStart: Int, rangeEnd: Int, seek: (Int) -> Unit) {
    val marks = state.scene.bookmarkMarks
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(84.dp))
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
                drawLine(LiteDim.copy(alpha = 0.5f), Offset(x, size.height - 10.dp.toPx()), Offset(x, size.height), 1.dp.toPx())
                ms += stepMs
            }
            if (rangeStart >= 0 && rangeEnd > rangeStart) {
                val x1 = size.width * rangeStart / totalMs
                val x2 = size.width * rangeEnd / totalMs
                drawRect(LiteLilac.copy(alpha = 0.35f), Offset(x1, 2.dp.toPx()), Size(x2 - x1, size.height - 4.dp.toPx()))
            }
            for (mark in marks) {
                if (mark.t !in 0..totalMs) continue
                val x = size.width * mark.t / totalMs
                val color = if (mark.beat) LiteLilac else Color.White.copy(alpha = 0.5f)
                drawLine(color, Offset(x, 0f), Offset(x, if (mark.beat) size.height else size.height * 0.55f), if (mark.beat) 2.dp.toPx() else 1.5.dp.toPx())
            }
            val playX = size.width * state.timeMs.coerceIn(0, totalMs) / totalMs
            drawLine(Color.White, Offset(playX, 0f), Offset(playX, size.height), 2.dp.toPx())
        }
    }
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
    val color = liteTrackColor(track)
    val trackLabel = stringResource(
        when (track) {
            LiteTrack.Voice -> R.string.lite_track_voice
            LiteTrack.Music -> R.string.lite_track_music
            LiteTrack.Sfx -> R.string.lite_track_sfx
            LiteTrack.Video -> R.string.lite_track_video
        },
    )
    Row(Modifier.fillMaxWidth().height(76.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(84.dp).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(LitePanel).border(1.dp, LiteBorder, RoundedCornerShape(4.dp)).padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(color))
                Spacer(Modifier.width(6.dp))
                Text(trackLabel.uppercase(), color = LiteText, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, maxLines = 1)
            }
            Spacer(Modifier.height(4.dp))
            Text(liteClipName(clip, trackLabel), color = if (selected) LiteLilac else LiteDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(liteTime(clip.endTime - clip.startTime), color = LiteDim, fontSize = 11.sp)
        }
        Canvas(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(Color(0xFF10151F)).border(1.dp, if (selected) LiteLilac else LiteBorder, RoundedCornerShape(4.dp))
                .pointerInput(clip.id, totalMs) {
                    detectTapGestures { offset -> onTap((offset.x / size.width * totalMs).roundToInt()) }
                },
        ) {
            val left = size.width * clip.startTime / totalMs
            val right = size.width * clip.endTime.coerceAtMost(totalMs) / totalMs
            if (right <= left) return@Canvas
            drawRoundRect(
                LiteClip,
                Offset(left, 4.dp.toPx()),
                Size(right - left, size.height - 8.dp.toPx()),
                CornerRadius(3.dp.toPx()),
            )
            drawCircle(LiteLilac, 3.5.dp.toPx(), Offset(right - 10.dp.toPx(), 12.dp.toPx()))
            if (selected) {
                drawRoundRect(
                    color, Offset(left, 4.dp.toPx()), Size(right - left, size.height - 8.dp.toPx()),
                    CornerRadius(3.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()),
                )
            }
            val centre = size.height / 2
            val room = size.height / 2 - 8.dp.toPx()
            val peaks = clip.soundUri?.let { Waveforms.peaks(it) }
            val inMs = clip.node["inTime"]?.toDoubleOrNull() ?: 0.0
            val spanMs = (clip.endTime - clip.startTime).coerceAtLeast(1).toDouble()
            val column = 3.dp.toPx()
            var x = left
            while (x < right) {
                val localMs = (x - left) / (right - left) * spanMs
                val peak = peaks?.peak(inMs + localMs, inMs + localMs + spanMs * column / (right - left)) ?: 0.18f
                val half = max(1.dp.toPx(), peak * room)
                drawLine(Color.White.copy(alpha = 0.92f), Offset(x, centre - half), Offset(x, centre + half), 2.dp.toPx(), StrokeCap.Round)
                x += column
            }
            var gx = left
            var previous: Offset? = null
            while (gx <= right) {
                val ms = clip.startTime + ((gx - left) / (right - left) * spanMs).roundToInt()
                val gain = clip.gainAtMs(ms).coerceIn(0f, 2f) / 2f
                val point = Offset(gx, size.height - 6.dp.toPx() - gain * (size.height - 12.dp.toPx()))
                previous?.let { drawLine(Color.White.copy(alpha = 0.85f), it, point, 1.5.dp.toPx()) }
                previous = point
                gx += 6.dp.toPx()
            }
            if (rangeStart >= 0 && rangeEnd > rangeStart) {
                val x1 = size.width * rangeStart / totalMs
                val x2 = size.width * rangeEnd / totalMs
                drawRect(LiteLilac.copy(alpha = 0.22f), Offset(x1, 0f), Size(x2 - x1, size.height))
            }
            val playX = size.width * state.timeMs.coerceIn(0, totalMs) / totalMs
            drawLine(Color.White, Offset(playX, 0f), Offset(playX, size.height), 2.dp.toPx())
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
                try {
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            change.consume()
                            move(change.position.x)
                        }
                    } while (event.changes.any { it.pressed })
                } finally {
                }
            }
        },
    ) {
        val y = size.height / 2
        val x = size.width * fraction.coerceIn(0f, 1f)
        drawLine(LitePanelHi, Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(LiteLilac, Offset(0f, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
        drawCircle(LiteLilac, 8.dp.toPx(), Offset(x, y))
    }
}

@Composable
private fun LiteButtonRow(buttons: List<Pair<String, () -> Unit>>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, action) in buttons) {
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(LitePanelHi)
                    .border(1.dp, LiteBorder, RoundedCornerShape(16.dp))
                    .clickable(onClick = action).padding(horizontal = 8.dp, vertical = 13.dp),
                Alignment.Center,
            ) {
                Text(label, color = LiteText, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}
