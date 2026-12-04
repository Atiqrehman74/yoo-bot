package bot.yoo.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object YooColors {
    val Bg = Color(0xFF05060A)
    val Surface = Color(0xFF0E1018)
    val Text = Color(0xFFEEF1F8)
    val Muted = Color(0xFF9AA3B8)
    val Blue = Color(0xFF5B7CFF)
    val Violet = Color(0xFFA97BFF)
    val Cyan = Color(0xFF6FE3FF)
    val Green = Color(0xFF3EE08F)
    val Red = Color(0xFFFF7A8A)
    val Line = Color(0x1FFFFFFF)
}

@Composable
fun YooTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = YooColors.Blue,
            secondary = YooColors.Violet,
            tertiary = YooColors.Cyan,
            background = YooColors.Bg,
            surface = YooColors.Surface,
            onPrimary = Color.White,
            onBackground = YooColors.Text,
            onSurface = YooColors.Text,
            error = YooColors.Red,
        ),
        content = content,
    )
}

/** Dark background with a soft blue glow at the top, like the website. */
@Composable
fun YooBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .fillMaxSize()
            .background(YooColors.Bg)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(YooColors.Blue.copy(alpha = 0.30f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.16f),
                        radius = size.width * 0.95f,
                    ),
                    radius = size.width * 0.95f,
                    center = Offset(size.width * 0.5f, size.height * 0.16f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(YooColors.Violet.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.08f),
                        radius = size.width * 0.6f,
                    ),
                    radius = size.width * 0.6f,
                    center = Offset(size.width * 0.85f, size.height * 0.08f),
                )
            },
        content = content,
    )
}
