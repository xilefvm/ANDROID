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
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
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

enum class AppThemeMode(val label: Int) {
    SYSTEM(R.string.theme_system), LIGHT(R.string.theme_light), DARK(R.string.theme_dark);

    @Composable fun isDark() = when (this) {
        SYSTEM -> isSystemInDarkTheme()
        LIGHT -> false
        DARK -> true
    }
}

private val dark = darkColorScheme(
    primary = Color(0xFF9CE4C1), onPrimary = Color(0xFF082D23),
    secondary = Color(0xFFB5CEE9), onSecondary = Color(0xFF152C42),
    tertiary = Color(0xFFFFB8A3), onTertiary = Color(0xFF502417),
    background = Color(0xFF101A19), onBackground = Color(0xFFEAF4EF),
    surface = Color(0xFF182523), onSurface = Color(0xFFEAF4EF),
    surfaceContainerLowest = Color(0xFF101A19), surfaceContainerLow = Color(0xFF182523),
    surfaceContainer = Color(0xFF1C2A27), surfaceContainerHigh = Color(0xFF243631),
    surfaceContainerHighest = Color(0xFF2D4039), surfaceVariant = Color(0xFF243631),
    onSurfaceVariant = Color(0xFFABBFBA), outline = Color(0xFF7C9690), outlineVariant = Color(0xFF3A514B),
    primaryContainer = Color(0xFF254739), onPrimaryContainer = Color(0xFFD8F6E5),
    secondaryContainer = Color(0xFF263B51), onSecondaryContainer = Color(0xFFD9E9FB),
    tertiaryContainer = Color(0xFF543127), onTertiaryContainer = Color(0xFFFFDBC9),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF552725), onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFDFEBE6), inverseOnSurface = Color(0xFF1C322C), inversePrimary = Color(0xFF20684E),
)

private val light = lightColorScheme(
    primary = Color(0xFF20664F), onPrimary = Color.White,
    secondary = Color(0xFF3D6180), onSecondary = Color.White,
    tertiary = Color(0xFF983F29), onTertiary = Color.White,
    background = Color(0xFFF4F8F3), onBackground = Color(0xFF172A24),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF172A24),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F6F1),
    surfaceContainer = Color(0xFFEBF3ED), surfaceContainerHigh = Color(0xFFE3EDE6),
    surfaceContainerHighest = Color(0xFFDAE8DF), surfaceVariant = Color(0xFFE3EDE6),
    onSurfaceVariant = Color(0xFF49605A), outline = Color(0xFF657D76), outlineVariant = Color(0xFFCEDCD3),
    primaryContainer = Color(0xFFD6EDE0), onPrimaryContainer = Color(0xFF103D2D),
    secondaryContainer = Color(0xFFE1EDFA), onSecondaryContainer = Color(0xFF1D405C),
    tertiaryContainer = Color(0xFFFFE6DB), onTertiaryContainer = Color(0xFF652616),
    error = Color(0xFFA92420), onError = Color.White,
    errorContainer = Color(0xFFFCE4E0), onErrorContainer = Color(0xFF721C18),
    inverseSurface = Color(0xFF253B33), inverseOnSurface = Color(0xFFF0F7F1), inversePrimary = Color(0xFF9CE4C1),
)

val Night: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.background
val Surface: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface
val Raised: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHigh
val Line: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outlineVariant
val Amber: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary
val OnAccent: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onPrimary
val Coral: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.tertiary
val Moon: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.secondary
val Ink: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface
val Muted: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Glow: Brush @Composable get() = SolidColor(Amber)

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
fun KylqexTheme(darkTheme: Boolean, content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (darkTheme) dark else light,
    typography = type,
    shapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp),
    ),
) { CompositionLocalProvider(LocalContentColor provides Ink, content = content) }

@Composable
fun NightSky(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) =
    Box(modifier.fillMaxSize().background(Night), content = content)

@Composable
fun Modifier.panel(shape: Shape = RoundedCornerShape(20.dp), color: Color = Surface) =
    background(color, shape).border(1.dp, Line, shape)

@Composable
fun KylqexCore(size: Dp, modifier: Modifier = Modifier, energy: Float = 0f) {
    val accent = Amber
    val blue = Moon
    val muted = Muted
    val core = Color(0xFF20775B)
    val phase = if (energy > 0f) {
        val animation = rememberInfiniteTransition(label = "core")
        val turn by animation.animateFloat(0f, 360f,
            infiniteRepeatable(tween(if (energy >= 1f) 7500 else 24000, easing = LinearEasing), RepeatMode.Restart), label = "orbit")
        turn
    } else 0f
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension
        val radius = unit * 0.275f
        drawCircle(Brush.radialGradient(listOf(core.copy(alpha = 0.32f), core.copy(alpha = 0.12f), Color.Transparent),
            center, unit * 0.49f), unit * 0.49f)

        drawCircle(Brush.radialGradient(
            0f to Color(0xFF102E2A), 0.64f to Color(0xFF185241), 0.86f to Color(0xFF347F67),
            0.95f to Color(0xFF8FDCB7), 1f to Color(0xFFDAF5E9), center = center - Offset(radius * 0.08f, radius * 0.14f),
            radius = radius * 1.18f), radius)
        drawCircle(Brush.sweepGradient(listOf(blue, core, accent, core, blue), center), radius,
            style = Stroke(unit * 0.007f))

        rotate(-27f) {
            val wide = unit * 0.84f
            val high = unit * 0.36f
            val bounds = center - Offset(wide / 2f, high / 2f)
            drawOval(core.copy(0.28f), bounds, Size(wide, high), style = Stroke(unit * 0.017f))
            drawOval(Brush.sweepGradient(listOf(blue, core.copy(0.25f), accent, blue), center),
                bounds, Size(wide, high), style = Stroke(unit * 0.005f))
            drawArc(Brush.horizontalGradient(listOf(blue.copy(0.2f), Color.White, accent),
                center.x - wide / 2, center.x + wide / 2), 8f, 155f, false, bounds, Size(wide, high), style = Stroke(unit * 0.012f))
            val angle = (phase + 10f) * (Math.PI / 180)
            val position = center + Offset((cos(angle) * wide / 2f).toFloat(), (sin(angle) * high / 2f).toFloat())
            drawCircle(blue.copy(alpha = 0.32f), unit * 0.027f, position)
            drawCircle(Color.White, unit * 0.009f, position)
        }
        if (unit >= 140.dp.toPx()) {
            drawCircle(accent.copy(alpha = 0.24f), unit * 0.441f, style = Stroke(unit * 0.0025f))
            repeat(36) { index ->
                val angle = index * Math.PI / 18
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                val inner = if (index % 3 == 0) 0.458f else 0.468f
                drawLine(muted.copy(alpha = if (index % 3 == 0) 0.44f else 0.21f),
                    center + direction * (unit * inner), center + direction * (unit * 0.48f), unit * 0.0023f)
            }
        }
    }
}
