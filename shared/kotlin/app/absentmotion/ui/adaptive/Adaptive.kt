package app.absentmotion.ui.adaptive

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.absentmotion.ui.editor.LocalWide
import app.absentmotion.ui.theme.windowFadeIn

class AdaptiveSpace(val width: Dp, val height: Dp) {
    val landscape: Boolean get() = width > height
    val wide: Boolean get() = width >= WideFrom
    val columns: Int get() = ((width + Gap) / (ColumnMin + Gap)).toInt().coerceIn(1, 3)
}

val LocalAdaptiveSpace = staticCompositionLocalOf<AdaptiveSpace?> { null }

val WideFrom = 720.dp
private val ColumnMin = 340.dp
private val Gap = 24.dp
private val CardMaxWidth = 1100.dp
private val CardMaxHeight = 800.dp

fun adaptiveWindowSize(width: Dp, height: Dp): DpSize = DpSize(minOf(width, CardMaxWidth), minOf(height, CardMaxHeight))

@Composable
fun AdaptiveWindow(content: @Composable () -> Unit) {
    AdaptiveWindow(CardMaxWidth, CardMaxHeight, content = content)
}

@Composable
internal fun Modifier.scrimTap(onTap: () -> Unit): Modifier {
    val tap by rememberUpdatedState(onTap)
    return pointerInput(Unit) { detectTapGestures(onLongPress = {}) { if (app.absentmotion.ui.theme.Scrims.closes) tap() } }
}

@Composable
fun AdaptiveWindow(maxCardWidth: Dp, maxCardHeight: Dp, heightRatio: Float? = null, corner: Dp = 16.dp, onDismiss: (() -> Unit)? = null, dim: Float = 0.6f, content: @Composable () -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxSize().windowFadeIn().background(Color.Black.copy(alpha = dim))
            .then(if (onDismiss != null) Modifier.scrimTap(onDismiss) else Modifier.pointerInput(Unit) { detectTapGestures { } })
            .systemBarsPadding().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        val width = minOf(maxWidth, maxCardWidth)
        val height = minOf(maxHeight, maxCardHeight, heightRatio?.let { width * it } ?: maxCardHeight)
        Box(
            Modifier.size(width, height).shadow(24.dp, RoundedCornerShape(corner)).clip(RoundedCornerShape(corner))
                .then(if (onDismiss != null) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier),
        ) {
            CompositionLocalProvider(LocalWide provides false, LocalAdaptiveSpace provides AdaptiveSpace(width, height)) { content() }
        }
    }
}

private val LogoBlack = Color(0xFF000000)
private val LogoBorder = Color(0xFF3A3A3A)

internal val LogoMark: ImageVector = ImageVector.Builder("FreyMotionLogo", 72.dp, 72.dp, 72f, 72f).apply {
    listOf(
        "M33.8,8.2 L42.8,9.0 L35.0,10.2 L28.5,14.0 L24.2,19.5 L23.0,26.5 L24.2,31.5 L28.2,38.0 L39.2,47.5 L38.0,47.5 L37.0,46.5 L36.8,47.0 L39.5,47.5 L39.2,48.5 L39.8,47.5 L40.2,48.0 L34.0,52.8 L34.8,53.0 L31.8,51.5 L27.2,41.8 L29.2,42.5 L27.0,41.5 L19.8,34.5 L16.5,29.8 L14.8,25.2 L15.8,20.2 L20.5,13.8 L26.8,10.0 L33.5,8.5 L31.5,43.8 L32.2,44.2 L31.2,44.0 L36.0,46.2 L34.2,45.2 L36.0,51.8 L33.8,8.2 Z",
        "M43.0,10.0 L48.0,11.2 L53.5,14.8 L47.2,12.8 L40.8,12.5 L33.8,14.0 L32.8,15.0 L36.2,12.5 L42.0,10.2 L42.8,10.2 L31.8,15.5 L54.2,15.5 L43.0,10.0 Z",
        "M45.2,16.8 L50.2,17.0 L53.2,18.5 L55.8,21.2 L56.8,25.2 L60.0,29.5 L60.8,32.2 L57.0,29.5 L57.0,28.5 L56.0,30.2 L44.5,31.5 L34.2,40.5 L29.8,35.2 L36.5,22.2 L42.0,17.5 L45.0,17.0 L47.8,23.0 L49.8,23.8 L49.8,25.2 L48.5,26.2 L47.5,26.0 L46.8,25.0 L47.2,23.2 L55.2,30.0 L58.2,30.8 L56.8,30.0 L56.2,28.2 L53.5,27.5 L45.2,16.8 Z",
        "M11.8,24.0 L11.8,33.5 L13.8,38.5 L17.2,43.5 L23.5,49.0 L31.0,53.0 L37.0,58.0 L41.8,60.2 L47.5,61.2 L40.0,63.0 L30.0,61.8 L22.0,58.0 L16.2,53.0 L11.2,45.2 L9.5,39.2 L9.5,31.0 L11.8,24.0 Z",
        "M46.0,39.0 L40.5,45.0 L47.8,50.2 L51.5,54.5 L46.2,39.2 L52.2,55.8 L46.0,39.0 Z",
    ).forEach { addPath(addPathNodes(it), fill = SolidColor(Color.White)) }
}.build()

@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).background(LogoBlack).border(1.dp, LogoBorder, RoundedCornerShape(size * 0.22f))) {
        Image(LogoMark, null, Modifier.fillMaxSize())
    }
}

@Composable
fun adaptiveWindowIsWide(): Boolean {
    val screen = LocalConfiguration.current
    return screen.screenWidthDp > screen.screenHeightDp && screen.screenWidthDp.dp - 48.dp >= WideFrom
}
