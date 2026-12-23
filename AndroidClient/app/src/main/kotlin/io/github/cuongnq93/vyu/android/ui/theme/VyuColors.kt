package io.github.cuongnq93.vyu.android.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import io.github.cuongnq93.vyu.protocol.design.Palette

/**
 * The frame screens' Material 3 scheme, from [Palette]: Graphite (dark) or Silver (light). Never dynamic.
 * The design names no background or surface-variant role; Material's convention is used (background is
 * surface, surfaceVariant the highest container) so no Material default colour shows through.
 */
fun vyuColorScheme(dark: Boolean): ColorScheme =
    if (dark) darkColorScheme(
            primary = Color(Palette.primary.of(dark)),
            onPrimary = Color(Palette.onPrimary.of(dark)),
            primaryContainer = Color(Palette.primaryContainer.of(dark)),
            onPrimaryContainer = Color(Palette.onPrimaryContainer.of(dark)),
            secondary = Color(Palette.secondary.of(dark)),
            onSecondary = Color(Palette.onSecondary.of(dark)),
            secondaryContainer = Color(Palette.secondaryContainer.of(dark)),
            onSecondaryContainer = Color(Palette.onSecondaryContainer.of(dark)),
            tertiary = Color(Palette.tertiary.of(dark)),
            onTertiary = Color(Palette.onTertiary.of(dark)),
            tertiaryContainer = Color(Palette.tertiaryContainer.of(dark)),
            onTertiaryContainer = Color(Palette.onTertiaryContainer.of(dark)),
            error = Color(Palette.error.of(dark)),
            onError = Color(Palette.onError.of(dark)),
            errorContainer = Color(Palette.errorContainer.of(dark)),
            onErrorContainer = Color(Palette.onErrorContainer.of(dark)),
            surface = Color(Palette.surface.of(dark)),
            background = Color(Palette.surface.of(dark)),
            onBackground = Color(Palette.onSurface.of(dark)),
            surfaceVariant = Color(Palette.surfaceContainerHighest.of(dark)),
            surfaceTint = Color(Palette.primary.of(dark)),
            surfaceDim = Color(Palette.surfaceDim.of(dark)),
            surfaceBright = Color(Palette.surfaceBright.of(dark)),
            surfaceContainerLowest = Color(Palette.surfaceContainerLowest.of(dark)),
            surfaceContainerLow = Color(Palette.surfaceContainerLow.of(dark)),
            surfaceContainer = Color(Palette.surfaceContainer.of(dark)),
            surfaceContainerHigh = Color(Palette.surfaceContainerHigh.of(dark)),
            surfaceContainerHighest = Color(Palette.surfaceContainerHighest.of(dark)),
            onSurface = Color(Palette.onSurface.of(dark)),
            onSurfaceVariant = Color(Palette.onSurfaceVariant.of(dark)),
            outline = Color(Palette.outline.of(dark)),
            outlineVariant = Color(Palette.outlineVariant.of(dark)),
            inverseSurface = Color(Palette.inverseSurface.of(dark)),
            inverseOnSurface = Color(Palette.inverseOnSurface.of(dark)),
            inversePrimary = Color(Palette.inversePrimary.of(dark)),
            scrim = Color(Palette.scrim.of(dark)),
    ) else lightColorScheme(
            primary = Color(Palette.primary.of(dark)),
            onPrimary = Color(Palette.onPrimary.of(dark)),
            primaryContainer = Color(Palette.primaryContainer.of(dark)),
            onPrimaryContainer = Color(Palette.onPrimaryContainer.of(dark)),
            secondary = Color(Palette.secondary.of(dark)),
            onSecondary = Color(Palette.onSecondary.of(dark)),
            secondaryContainer = Color(Palette.secondaryContainer.of(dark)),
            onSecondaryContainer = Color(Palette.onSecondaryContainer.of(dark)),
            tertiary = Color(Palette.tertiary.of(dark)),
            onTertiary = Color(Palette.onTertiary.of(dark)),
            tertiaryContainer = Color(Palette.tertiaryContainer.of(dark)),
            onTertiaryContainer = Color(Palette.onTertiaryContainer.of(dark)),
            error = Color(Palette.error.of(dark)),
            onError = Color(Palette.onError.of(dark)),
            errorContainer = Color(Palette.errorContainer.of(dark)),
            onErrorContainer = Color(Palette.onErrorContainer.of(dark)),
            surface = Color(Palette.surface.of(dark)),
            background = Color(Palette.surface.of(dark)),
            onBackground = Color(Palette.onSurface.of(dark)),
            surfaceVariant = Color(Palette.surfaceContainerHighest.of(dark)),
            surfaceTint = Color(Palette.primary.of(dark)),
            surfaceDim = Color(Palette.surfaceDim.of(dark)),
            surfaceBright = Color(Palette.surfaceBright.of(dark)),
            surfaceContainerLowest = Color(Palette.surfaceContainerLowest.of(dark)),
            surfaceContainerLow = Color(Palette.surfaceContainerLow.of(dark)),
            surfaceContainer = Color(Palette.surfaceContainer.of(dark)),
            surfaceContainerHigh = Color(Palette.surfaceContainerHigh.of(dark)),
            surfaceContainerHighest = Color(Palette.surfaceContainerHighest.of(dark)),
            onSurface = Color(Palette.onSurface.of(dark)),
            onSurfaceVariant = Color(Palette.onSurfaceVariant.of(dark)),
            outline = Color(Palette.outline.of(dark)),
            outlineVariant = Color(Palette.outlineVariant.of(dark)),
            inverseSurface = Color(Palette.inverseSurface.of(dark)),
            inverseOnSurface = Color(Palette.inverseOnSurface.of(dark)),
            inversePrimary = Color(Palette.inversePrimary.of(dark)),
            scrim = Color(Palette.scrim.of(dark)),
    )
