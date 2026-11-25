package com.panclone.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.panclone.app.data.model.ThemeMode
import com.panclone.app.data.model.UiStyle
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.darkColorScheme as couiDark
import io.github.suqi8.coui.kmp.theme.lightColorScheme as couiLight
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDark
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLight

/**
 * 主题无关的语义色，供业务 UI 使用。
 * 这样同一套界面代码在 MIUI 风格与 ColorOS 风格下都能取到合适颜色。
 */
data class AppColors(
    val accent: Color,
    val accentText: Color,
    val pageBackground: Color,
    val cardBackground: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val danger: Color,
    val press: Color,
    val isDark: Boolean,
)

val LocalAppColors = staticCompositionLocalOf {
    AppColors(
        accent = Color(0xFF0080FF),
        accentText = Color.White,
        pageBackground = Color(0xFFF2F2F7),
        cardBackground = Color.White,
        textPrimary = Color(0xFF1A1A1A),
        textSecondary = Color(0xFF8A8A8E),
        divider = Color(0x14000000),
        danger = Color(0xFFDB382C),
        press = Color(0x1F000000),
        isDark = false,
    )
}

/** 大标题用文字样式，两套风格下各自取 */
val LocalTitleStyle = staticCompositionLocalOf { TextStyle.Default }

@Composable
fun AppTheme(
    uiStyle: UiStyle,
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    when (uiStyle) {
        UiStyle.MIUI -> {
            val colors = if (dark) miuixDark() else miuixLight()
            MiuixTheme(colors = colors) {
                CompositionLocalProvider(
                    LocalAppColors provides miuixAppColors(dark),
                    LocalTitleStyle provides MiuixTheme.textStyles.headline1,
                    content = content,
                )
            }
        }

        UiStyle.COLOROS -> {
            val colors = if (dark) couiDark() else couiLight()
            COUITheme(colors = colors) {
                CompositionLocalProvider(
                    LocalAppColors provides couiAppColors(dark),
                    LocalTitleStyle provides COUITheme.textStyles.headlineL,
                    content = content,
                )
            }
        }
    }
}

private fun miuixAppColors(dark: Boolean) = if (dark) {
    AppColors(
        accent = Color(0xFF3B82F6),
        accentText = Color.White,
        pageBackground = Color(0xFF000000),
        cardBackground = Color(0xFF1C1C1E),
        textPrimary = Color(0xFFEDEDED),
        textSecondary = Color(0xFF8E8E93),
        divider = Color(0x1FFFFFFF),
        danger = Color(0xFFFF453A),
        press = Color(0x33FFFFFF),
        isDark = true,
    )
} else {
    AppColors(
        accent = Color(0xFF3482FF),
        accentText = Color.White,
        pageBackground = Color(0xFFF7F7F7),
        cardBackground = Color(0xFFFFFFFF),
        textPrimary = Color(0xFF101010),
        textSecondary = Color(0xFF8C8C8C),
        divider = Color(0x14000000),
        danger = Color(0xFFE4353A),
        press = Color(0x1F000000),
        isDark = false,
    )
}

private fun couiAppColors(dark: Boolean) = if (dark) {
    AppColors(
        accent = Color(0xFF3D9BFF),
        accentText = Color.White,
        pageBackground = Color(0xFF000000),
        cardBackground = Color(0xFF1C1C1C),
        textPrimary = Color(0xFFF2F2F2),
        textSecondary = Color(0xFF8A8A8A),
        divider = Color(0x1FFFFFFF),
        danger = Color(0xFFE0473C),
        press = Color(0x33FFFFFF),
        isDark = true,
    )
} else {
    AppColors(
        accent = Color(0xFF0080FF),
        accentText = Color.White,
        pageBackground = Color(0xFFF2F2F2),
        cardBackground = Color(0xFFFFFFFF),
        textPrimary = Color(0xFF101010),
        textSecondary = Color(0xFF8A8A8A),
        divider = Color(0x0F000000),
        danger = Color(0xFFDB382C),
        press = Color(0x1F000000),
        isDark = false,
    )
}
