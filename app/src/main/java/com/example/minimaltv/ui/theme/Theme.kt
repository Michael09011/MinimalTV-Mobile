package com.example.minimaltv.ui.theme

import android.app.Activity
import android.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFFA5B4FC),
    onPrimary = androidx.compose.ui.graphics.Color(0xFF171B35),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF282D49),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFE0E5FF),
    background = androidx.compose.ui.graphics.Color.Black,
    surface = androidx.compose.ui.graphics.Color(0xFF09090B),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF18181B),
    surfaceContainer = androidx.compose.ui.graphics.Color(0xFF18181B),
    onBackground = androidx.compose.ui.graphics.Color(0xFFF4F4F5),
    onSurface = androidx.compose.ui.graphics.Color(0xFFF4F4F5),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFA1A1AA),
    outlineVariant = androidx.compose.ui.graphics.Color(0xFF27272A)
)

private val LightColorScheme = lightColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFF424DA0),
    background = androidx.compose.ui.graphics.Color(0xFFF8F9FA),
    surface = androidx.compose.ui.graphics.Color.White
)

@Composable
fun MinimalTVTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // 상단바와 하단바를 완전히 투명하게 설정
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
            
            val insetsController = WindowCompat.getInsetsController(window, view)
            // 상태바 아이콘 색상 조절 (배경이 밝으면 어두운 아이콘, 어두우면 밝은 아이콘)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
