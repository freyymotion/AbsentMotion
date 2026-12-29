package app.absentmotion.ui.editor

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.model.Scene
import app.absentmotion.platform.LocalContext
import app.absentmotion.ui.theme.Am
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
internal fun AnimatedScenePreview(
    state: EditorState,
    scene: Scene,
    startMs: Int,
    endMs: Int,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 220.dp,
    thumbWidth: Int = 360,
) {
    val context = LocalContext.current
    var frame by remember(scene.node) { mutableStateOf<ImageBitmap?>(null) }
    val span = (endMs - startMs).coerceAtLeast(1)
    LaunchedEffect(scene.node, startMs, endMs) {
        val width = thumbWidth
        val height = (width.toLong() * scene.height / scene.width.coerceAtLeast(1)).toInt().coerceIn(1, 640)
        val file = File(context.cacheDir, "scene-preview-${System.nanoTime()}.png")
        try {
            var step = 0
            while (isActive) {
                val at = startMs + (span.toLong() * (step % 12) / 12).toInt()
                val ok = runCatching { state.engine.stillPng(scene, at, width, height, file) }.getOrDefault(false)
                if (ok) {
                    val bitmap = withContext(Dispatchers.IO) {
                        runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                    }
                    if (bitmap != null) frame = bitmap.asImageBitmap()
                }
                step++
                delay(if (frame == null) 250 else 160)
            }
        } finally {
            file.delete()
        }
    }
    val ratio = scene.width.toFloat() / scene.height.coerceAtLeast(1)
    Box(
        modifier.fillMaxWidth().height(maxHeight).clip(RoundedCornerShape(12.dp)).background(Am.PreviewBg),
        Alignment.Center,
    ) {
        val shown = frame
        if (shown == null) {
            Text(stringResource(R.string.animation_preset_preview_loading), color = Am.OnDarkDim, fontSize = 13.sp)
        } else {
            Image(
                shown, null,
                Modifier.aspectRatio(ratio).fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}
