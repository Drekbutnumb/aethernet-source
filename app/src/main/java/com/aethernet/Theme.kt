package com.aethernet

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.aethernet.ui.theme.Typography // Make sure this import is correct

// (Your DarkColorScheme and AppColors imports are correct)
// import com.aethernet.AppColors

private val DarkColorScheme = darkColorScheme(
    primary = AppColors.CyanPrimary,
    secondary = AppColors.AccentBlue,
    tertiary = AppColors.GreenSuccess,
    background = AppColors.BackgroundDark,
    surface = AppColors.BackgroundSecondary,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = AppColors.TextPrimary,
    onSurface = AppColors.TextPrimary
)

@Composable
fun AetherNetTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = DarkColorScheme
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window

            // --- THIS IS THE FIX ---

            // 1. Tell the app to draw under the status bar and navigation bar
            WindowCompat.setDecorFitsSystemWindows(window, false)

            // 2. Make the system bars transparent
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()

            // 3. Keep the status bar icons (time, battery) light
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = false // Also for nav bar
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}