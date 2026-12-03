// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.manson.teplay.ui.TeplaySettingsTheme

/**
 * Typography follows the iOS-style hierarchy CarWithin uses: tight, semibold titles and a smaller
 * secondary line, so a 10-inch dashboard and a phone read the same way.
 */
private val TeplayTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
)

@Composable
internal fun TeplayTheme(content: @Composable () -> Unit) {
    // The type scale is calibrated for a ~410dp wide window. Narrow phones (360dp covers most
    // Huawei devices at 480dpi) would otherwise render the same sp much larger relative to the
    // screen, wrapping titles and values, so the text shrinks with the window. A phone font
    // scale above 1× is also clamped: the fixed two-column settings rows only fit at design size.
    val density = LocalDensity.current
    val widthFactor = (LocalConfiguration.current.screenWidthDp / 410f).coerceIn(0.85f, 1f)
    val cappedDensity =
        Density(density.density, minOf(density.fontScale, 1f) * widthFactor)
    CompositionLocalProvider(LocalDensity provides cappedDensity) {
        TeplaySettingsTheme {
            MaterialTheme(typography = TeplayTypography, content = content)
        }
    }
}
