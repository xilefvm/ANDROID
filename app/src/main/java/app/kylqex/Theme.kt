package app.kylqex

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

val Night = Color(0xFF090A13)
val Surface = Color(0xFF121423)
val Raised = Color(0xFF1D2037)
val Line = Color(0xFF363A56)
val Amber = Color(0xFFCAB6FF)
val Coral = Color(0xFFFFA09C)
val Moon = Color(0xFF80F2E2)
val Ink = Color(0xFFF4F3FF)
val Muted = Color(0xFFADB0CB)
val Glow = Brush.linearGradient(listOf(Color(0xFFE9DBFF), Color(0xFFAA91FF)))
private val Iris = Color(0xFF7963F5)

// ---------- tipografía: Bricolage Grotesque para títulos (variable), Roboto del sistema para leer ----------
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun bricolage(weight: Int, opsz: Float, width: Float = 100f) = Font(
    R.font.bricolage, FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", opsz), FontVariation.width(width)),
)

val Display = FontFamily(bricolage(700, 72f, 92f))
val Title = FontFamily(bricolage(600, 24f))
private val TitleBold = FontFamily(bricolage(700, 18f))

private val type = Typography(
    displayMedium = TextStyle(fontFamily = Display, fontSize = 49.sp, lineHeight = 49.sp, letterSpacing = (-1.9).sp),
    displaySmall = TextStyle(fontFamily = Display, fontSize = 36.sp, lineHeight = 39.sp, letterSpacing = (-1.1).sp),
    headlineSmall = TextStyle(fontFamily = Title, fontSize = 26.sp, lineHeight = 31.sp, letterSpacing = (-0.6).sp),
    titleLarge = TextStyle(fontFamily = Title, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = TitleBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = TitleBold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun KylqexTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Amber, onPrimary = Night, secondary = Moon, onSecondary = Night, tertiary = Coral,
        background = Night, onBackground = Ink, surface = Surface, onSurface = Ink, onSurfaceVariant = Muted,
        surfaceContainer = Surface, surfaceContainerHigh = Raised, surfaceContainerHighest = Raised,
        surfaceContainerLow = Surface, surfaceVariant = Raised, outline = Line, outlineVariant = Line,
        secondaryContainer = Raised, onSecondaryContainer = Ink, error = Color(0xFFFF8A8A),
    ),
    typography = type,
    shapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp),
    ),
) { CompositionLocalProvider(LocalContentColor provides Ink, content = content) }

@Composable
fun NightSky(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) = Box(
    modifier.fillMaxSize().background(Night).drawBehind {
        val origin = Offset(size.width * 0.82f, 0f)
        val glowRadius = size.width * 1.15f
        drawCircle(Brush.radialGradient(listOf(Iris.copy(alpha = 0.18f), Color.Transparent), origin, glowRadius), glowRadius, origin)
    },
    content = content,
)

fun Modifier.panel(shape: Shape = RoundedCornerShape(20.dp), color: Color = Surface) =
    background(color, shape).border(1.dp, if (color == Amber || color == Moon) color else Line.copy(alpha = 0.65f), shape)

@Composable
fun KylqexCore(size: Dp, modifier: Modifier = Modifier, energy: Float = 0f) {
    val phase = if (energy > 0f) {
        val animation = rememberInfiniteTransition(label = "core")
        val turn by animation.animateFloat(0f, 360f,
            infiniteRepeatable(tween(if (energy >= 1f) 7500 else 24000, easing = LinearEasing), RepeatMode.Restart), label = "orbit")
        turn
    } else 0f
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension
        val radius = unit * 0.275f
        drawCircle(Brush.radialGradient(listOf(Iris.copy(alpha = 0.56f), Iris.copy(alpha = 0.16f), Color.Transparent),
            center, unit * 0.49f), unit * 0.49f)

        drawCircle(Brush.radialGradient(
            0f to Color(0xFF0B0B1D), 0.64f to Color(0xFF191342), 0.86f to Color(0xFF5038A4),
            0.95f to Color(0xFF9B80FE), 1f to Color(0xFFE4DBFF), center = center - Offset(radius * 0.08f, radius * 0.14f),
            radius = radius * 1.18f), radius)
        drawCircle(Brush.sweepGradient(listOf(Moon, Color(0xFF43327D), Amber, Iris, Moon), center), radius,
            style = Stroke(unit * 0.007f))

        rotate(-27f) {
            val wide = unit * 0.84f
            val high = unit * 0.36f
            val bounds = center - Offset(wide / 2f, high / 2f)
            drawOval(Iris.copy(0.28f), bounds, Size(wide, high), style = Stroke(unit * 0.017f))
            drawOval(Brush.sweepGradient(listOf(Moon, Iris.copy(0.25f), Amber, Moon), center),
                bounds, Size(wide, high), style = Stroke(unit * 0.005f))
            drawArc(Brush.horizontalGradient(listOf(Moon.copy(0.2f), Color.White, Amber),
                center.x - wide / 2, center.x + wide / 2), 8f, 155f, false, bounds, Size(wide, high), style = Stroke(unit * 0.012f))
            val angle = (phase + 10f) * (Math.PI / 180)
            val position = center + Offset((cos(angle) * wide / 2f).toFloat(), (sin(angle) * high / 2f).toFloat())
            drawCircle(Moon.copy(alpha = 0.32f), unit * 0.027f, position)
            drawCircle(Color.White, unit * 0.009f, position)
        }
        if (unit >= 140.dp.toPx()) {
            drawCircle(Amber.copy(alpha = 0.24f), unit * 0.441f, style = Stroke(unit * 0.0025f))
            repeat(36) { index ->
                val angle = index * Math.PI / 18
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                val inner = if (index % 3 == 0) 0.458f else 0.468f
                drawLine(Muted.copy(alpha = if (index % 3 == 0) 0.44f else 0.21f),
                    center + direction * (unit * inner), center + direction * (unit * 0.48f), unit * 0.0023f)
            }
        }
    }
}
