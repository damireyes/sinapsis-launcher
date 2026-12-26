package com.damianrdev.sinapsis.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.data.ThemeMode

/** Google Sans viene instalada en los Pixel; en otros equipos cae en la tipografía del sistema. */
val PixelFont = FontFamily(
    Font(DeviceFontFamilyName("google-sans-text"), FontWeight.Normal),
    Font(DeviceFontFamilyName("google-sans-text-medium"), FontWeight.Medium),
    Font(DeviceFontFamilyName("google-sans-text-bold"), FontWeight.Bold)
)

@Composable
fun isDark() = when (Prefs.theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }

@Composable
fun PixelTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme: ColorScheme = if (isDark()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    val t = Typography()
    fun androidx.compose.ui.text.TextStyle.g() = copy(fontFamily = PixelFont)
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(
            t.displayLarge.g(), t.displayMedium.g(), t.displaySmall.g(), t.headlineLarge.g(), t.headlineMedium.g(), t.headlineSmall.g(),
            t.titleLarge.g(), t.titleMedium.g(), t.titleSmall.g(), t.bodyLarge.g(), t.bodyMedium.g(), t.bodySmall.g(),
            t.labelLarge.g(), t.labelMedium.g(), t.labelSmall.g()
        ),
        content = content
    )
}
