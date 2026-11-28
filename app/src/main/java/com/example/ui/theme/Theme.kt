package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.model.MaterialType
import com.example.data.model.StudyStatus
import com.example.data.model.ThemeMode

@Immutable
data class BlockExtendedColors(
    val cardBorder: Color,
    val notStudied: Color,
    val notStudiedBg: Color,
    val studied: Color,
    val studiedBg: Color,
    val revised: Color,
    val revisedBg: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val pdfAccent: Color,
    val imageAccent: Color,
    val linkAccent: Color,
    val textAccent: Color,
    val subjectSwatches: List<Color>,
    val isDark: Boolean
) {
    fun statusColor(status: StudyStatus): Color = when (status) {
        StudyStatus.NOT_STUDIED -> notStudied
        StudyStatus.STUDIED -> studied
        StudyStatus.REVISED -> revised
    }

    fun statusBg(status: StudyStatus): Color = when (status) {
        StudyStatus.NOT_STUDIED -> notStudiedBg
        StudyStatus.STUDIED -> studiedBg
        StudyStatus.REVISED -> revisedBg
    }

    fun materialAccent(type: MaterialType): Color = when (type) {
        MaterialType.PDF -> pdfAccent
        MaterialType.IMAGE -> imageAccent
        MaterialType.LINK -> linkAccent
        MaterialType.TEXT -> textAccent
    }

    fun subjectColor(index: Int): Color {
        val safeIdx = ((index % subjectSwatches.size) + subjectSwatches.size) % subjectSwatches.size
        return subjectSwatches[safeIdx]
    }
}

private val LightExtendedColors = BlockExtendedColors(
    cardBorder = HairlineBorderLight,
    notStudied = StatusNotStudiedLight,
    notStudiedBg = StatusNotStudiedBgLight,
    studied = StatusStudiedLight,
    studiedBg = StatusStudiedBgLight,
    revised = StatusRevisedLight,
    revisedBg = StatusRevisedBgLight,
    heroStart = Color(0xFF09595D),
    heroEnd = Color(0xFF13848A),
    pdfAccent = PdfAccentLight,
    imageAccent = ImageAccentLight,
    linkAccent = LinkAccentLight,
    textAccent = TextAccentLight,
    subjectSwatches = SubjectSwatchesLight,
    isDark = false
)

private val DarkExtendedColors = BlockExtendedColors(
    cardBorder = HairlineBorderDark,
    notStudied = StatusNotStudiedDark,
    notStudiedBg = StatusNotStudiedBgDark,
    studied = StatusStudiedDark,
    studiedBg = StatusStudiedBgDark,
    revised = StatusRevisedDark,
    revisedBg = StatusRevisedBgDark,
    heroStart = Color(0xFF0E3D40),
    heroEnd = Color(0xFF185E63),
    pdfAccent = PdfAccentDark,
    imageAccent = ImageAccentDark,
    linkAccent = LinkAccentDark,
    textAccent = TextAccentDark,
    subjectSwatches = SubjectSwatchesDark,
    isDark = true
)

val LocalBlockColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = CalmTealPrimary,
    onPrimary = Color.White,
    primaryContainer = CalmTealContainer,
    onPrimaryContainer = OnCalmTealContainer,
    secondary = SlateSecondary,
    onSecondary = Color.White,
    secondaryContainer = SlateSecondaryContainer,
    onSecondaryContainer = OnSlateSecondaryContainer,
    tertiary = BotanicalTertiary,
    onTertiary = Color.White,
    tertiaryContainer = BotanicalTertiaryContainer,
    onTertiaryContainer = OnBotanicalTertiaryContainer,
    background = OffWhiteBackground,
    onBackground = InkOnLight,
    surface = PureCardSurface,
    onSurface = InkOnLight,
    surfaceVariant = SoftMintSurfaceVariant,
    onSurfaceVariant = MutedInkOnLight,
    outline = SubtleOutlineLight,
    outlineVariant = HairlineBorderLight,
    error = ErrorLight,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = ErrorLight
)

private val DarkColorScheme = darkColorScheme(
    primary = LuminousTealPrimary,
    onPrimary = OnLuminousTeal,
    primaryContainer = DarkTealContainer,
    onPrimaryContainer = OnDarkTealContainer,
    secondary = DarkSecondary,
    onSecondary = CharcoalBackground,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = OnDarkSecondaryContainer,
    tertiary = DarkBotanicalTertiary,
    onTertiary = CharcoalBackground,
    tertiaryContainer = DarkBotanicalContainer,
    onTertiaryContainer = OnDarkBotanicalContainer,
    background = CharcoalBackground,
    onBackground = InkOnDark,
    surface = ElevatedDarkCard,
    onSurface = InkOnDark,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = MutedInkOnDark,
    outline = SubtleOutlineDark,
    outlineVariant = HairlineBorderDark,
    error = ErrorDark,
    onError = CharcoalBackground,
    errorContainer = ErrorContainerDark,
    onErrorContainer = ErrorDark
)

val BlockShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BlockTrackerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalBlockColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = BlockShapes,
            content = content
        )
    }
}
