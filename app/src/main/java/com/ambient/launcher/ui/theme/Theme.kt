package com.ambient.launcher.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ambient.launcher.R
import com.ambient.launcher.data.FontChoice
import kotlin.math.min

/**
 * Ambient lays out on a fixed 960 x 540 dp canvas (the size of a 1080p TV at xhdpi). Overriding
 * the density makes every dimension scale with the actual window, so the composition keeps the
 * reference proportions at 720p, 1080p and 4K alike.
 */
const val CANVAS_WIDTH_DP = 960f

@Composable
fun AmbientCanvas(content: @Composable () -> Unit) {
    BoxWithConstraints {
        val base = LocalDensity.current
        val widthPx = constraints.maxWidth.toFloat()
        val density = if (widthPx > 0f) widthPx / CANVAS_WIDTH_DP else base.density
        CompositionLocalProvider(
            LocalDensity provides Density(density, fontScale = min(base.fontScale, 1.3f)),
            content = content,
        )
    }
}

object AmbientFonts {
    val default = FontFamily(
        Font(R.font.ambient_text_regular, FontWeight.Normal),
        Font(R.font.ambient_text_medium, FontWeight.Medium),
        Font(R.font.ambient_text_semibold, FontWeight.SemiBold),
    )
    val montserrat = FontFamily(
        Font(R.font.montserrat_text_regular, FontWeight.Normal),
        Font(R.font.montserrat_text_medium, FontWeight.Medium),
        Font(R.font.montserrat_text_semibold, FontWeight.SemiBold),
    )

    fun family(choice: FontChoice) = if (choice == FontChoice.MONTSERRAT) montserrat else default

    /** Clock face (static instance, drawn with android.graphics). */
    fun clockRes(choice: FontChoice) = if (choice == FontChoice.MONTSERRAT) R.font.montserrat_clock else R.font.ambient_clock
}

object AmbientColors {
    val textPrimary = Color(0xF7FFFFFF)
    val textSecondary = Color(0xCCFFFFFF)
    val textTertiary = Color(0x99FFFFFF)
    val separator = Color(0x8CFFFFFF)
    val focusFill = Color(0xF5FFFFFF)
    val onFocus = Color(0xFF111114)
    val glassBorder = Color(0x1FFFFFFF)
    val glassTint = Color(0x66101014)
    /** Light frosted dock panel over the blurred wallpaper. */
    val dockTint = Color(0x30FFFFFF)
    val dockBorder = Color(0x2EFFFFFF)
    /** Dock panel when glass blur is off (no wallpaper behind it). */
    val dockFlatTint = Color(0x47C8CCD4)
    val ring = Color(0xEBFFFFFF)
    val utilityTile = Color(0xFF3A3A3E)
}

object AmbientMotion {
    /** Short, decisive ease for focus changes; never delays input. */
    val focusEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    const val FOCUS_MS = 170
    const val FADE_MS = 220

    const val WALLPAPER_MS = 900
}

/** One complete set of text styles for a font family. */
@Immutable
class TypeSet(family: FontFamily, private val scale: Float) {
    private fun size(v: Float) = (v * scale).sp

    val dateEmphasis = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Medium, fontSize = size(18f),
        color = AmbientColors.textPrimary, letterSpacing = 0.005.em,
    )
    val dateRegular = dateEmphasis.copy(fontWeight = FontWeight.Normal, color = AmbientColors.textSecondary)
    val sectionLabel = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Medium, fontSize = size(13f), color = AmbientColors.textPrimary,
    )
    val cardTitle = TextStyle(
        fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = size(14.5f), color = AmbientColors.textPrimary,
    )
    val cardSubtitle = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Normal, fontSize = size(11.5f), color = AmbientColors.textSecondary,
    )
    val provider = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Medium, fontSize = size(10.5f),
        color = AmbientColors.textSecondary, letterSpacing = 0.08.em,
    )
    val pill = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Medium, fontSize = size(11.5f), color = AmbientColors.textPrimary,
    )
    val caption = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Medium, fontSize = size(10.5f),
        color = AmbientColors.textSecondary, textAlign = TextAlign.Center,
    )
    val screenTitle = TextStyle(
        fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = size(22f), color = AmbientColors.textPrimary,
    )
    val heroTitle = screenTitle.copy(fontSize = size(30f), lineHeight = size(35f))
    val rowTitle = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Medium, fontSize = size(13f), color = AmbientColors.textPrimary,
    )
    val rowValue = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Normal, fontSize = size(12f), color = AmbientColors.textSecondary,
    )
    val body = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Normal, fontSize = size(11.5f),
        color = AmbientColors.textSecondary, lineHeight = size(16f),
    )
    val tileLabel = TextStyle(
        fontFamily = family, fontWeight = FontWeight.Medium, fontSize = size(10.5f),
        color = AmbientColors.textSecondary, textAlign = TextAlign.Center,
    )
}

/**
 * The active text styles. Backed by snapshot state, so switching the font in Settings recomposes
 * every text in the home screen and overlays immediately.
 */
object AmbientType {
    private val default = TypeSet(AmbientFonts.default, 1f)
    // Montserrat is wide with a tall x-height; set it slightly smaller for the same visual size.
    private val montserrat = TypeSet(AmbientFonts.montserrat, 0.95f)
    private var current by mutableStateOf(default)

    fun use(choice: FontChoice) {
        val next = if (choice == FontChoice.MONTSERRAT) montserrat else default
        if (next !== current) current = next
    }

    val dateEmphasis get() = current.dateEmphasis
    val dateRegular get() = current.dateRegular
    val sectionLabel get() = current.sectionLabel
    val cardTitle get() = current.cardTitle
    val cardSubtitle get() = current.cardSubtitle
    val provider get() = current.provider
    val pill get() = current.pill
    val caption get() = current.caption
    val screenTitle get() = current.screenTitle
    val heroTitle get() = current.heroTitle
    val rowTitle get() = current.rowTitle
    val rowValue get() = current.rowValue
    val body get() = current.body
    val tileLabel get() = current.tileLabel
}
