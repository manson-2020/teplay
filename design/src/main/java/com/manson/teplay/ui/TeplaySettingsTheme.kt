// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * teplay colour tokens.
 *
 * The palette follows the CarWithin receiver UI: a dark neutral canvas, translucent cool-grey
 * panels and a red accent. Everything in the host UI and the head-unit web page uses these
 * values so the phone and the car screen look like one product.
 */
object TeplayPalette {
    val Canvas = Color(0xFF15191A)
    val Panel = Color(0xFF1D2326)
    val PanelElevated = Color(0xFF262D31)
    val PanelSubtle = Color(0xFF181D1F)
    val Divider = Color(0xFF2B3236)

    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFF9AA6B6)
    val TextTertiary = Color(0xFF697686)

    val Accent = Color(0xFFE82227)
    val AccentPressed = Color(0xFFB81B20)
    val Success = Color(0xFF30D158)
    val Warning = Color(0xFFFF9F0A)
    val Danger = Color(0xFFFF453A)

    val OnAccent = Color(0xFFFFFFFF)
    val Scrim = Color(0xCC15191A)
}

@Composable
fun TeplaySettingsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme =
            darkColorScheme(
                primary = TeplayPalette.Accent,
                onPrimary = TeplayPalette.OnAccent,
                primaryContainer = Color(0xFF4A1114),
                onPrimaryContainer = Color(0xFFFFD9D7),
                secondary = TeplayPalette.TextSecondary,
                onSecondary = TeplayPalette.Canvas,
                secondaryContainer = TeplayPalette.PanelElevated,
                onSecondaryContainer = TeplayPalette.TextPrimary,
                tertiary = TeplayPalette.Success,
                background = TeplayPalette.Canvas,
                onBackground = TeplayPalette.TextPrimary,
                surface = TeplayPalette.Canvas,
                onSurface = TeplayPalette.TextPrimary,
                surfaceVariant = TeplayPalette.Panel,
                onSurfaceVariant = TeplayPalette.TextSecondary,
                surfaceContainer = TeplayPalette.Panel,
                surfaceContainerHigh = TeplayPalette.PanelElevated,
                surfaceContainerLow = TeplayPalette.PanelSubtle,
                outline = TeplayPalette.Divider,
                outlineVariant = TeplayPalette.Divider,
                error = TeplayPalette.Danger,
                onError = TeplayPalette.OnAccent,
            ),
        content = content,
    )
}
