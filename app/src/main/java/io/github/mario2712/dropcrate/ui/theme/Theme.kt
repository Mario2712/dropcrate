package io.github.mario2712.dropcrate.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Hintergrundvarianten laut Spezifikation (SET-01). Hell gibt es in v1 bewusst nicht. */
enum class BackgroundStyle { AMOLED, DARK_GREY }

@Composable
fun DropcrateTheme(
    background: BackgroundStyle = BackgroundStyle.AMOLED,
    accent: Color = AccentGreen,
    content: @Composable () -> Unit,
) {
    val base = if (background == BackgroundStyle.AMOLED) AmoledBlack else DarkGrey
    val elevated = if (background == BackgroundStyle.AMOLED) SurfaceElevatedBlack else SurfaceElevatedGrey

    val colors = darkColorScheme(
        primary = accent,
        onPrimary = Color.Black,
        primaryContainer = AccentGreenDim,
        onPrimaryContainer = TextPrimary,
        secondary = accent,
        onSecondary = Color.Black,
        background = base,
        onBackground = TextPrimary,
        surface = base,
        onSurface = TextPrimary,
        surfaceVariant = elevated,
        onSurfaceVariant = TextSecondary,
        surfaceContainer = elevated,
        surfaceContainerHigh = elevated,
        surfaceContainerHighest = elevated,
        surfaceContainerLow = base,
        surfaceContainerLowest = base,
        outline = Outline,
        outlineVariant = Outline,
        error = ErrorRed,
    )

    MaterialTheme(
        colorScheme = colors,
        typography = DropcrateTypography,
        content = content,
    )
}
