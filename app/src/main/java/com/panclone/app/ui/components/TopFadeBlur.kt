package com.panclone.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.panclone.app.ui.theme.LocalAppColors

/**
 * 顶部毛玻璃：与底栏完全同款（vibrancy + blur + lens + 半透明面）。
 * 无渐变、无高光、无边线。尺寸由调用方的 modifier 决定。
 */
@Composable
fun TopFadeBlur(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val isDark = colors.isDark
    val container =
        if (isDark) Color(0xFF121212).copy(alpha = 0.55f)
        else Color(0xFFFAFAFA).copy(alpha = 0.55f)

    Box(
        modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RoundedCornerShape(0.dp) },
                effects = {
                    vibrancy()
                    blur(8.dp.toPx())
                    // 夜间模式 lens 边缘折射会在四周出现「白条」，深色主题下移除
                    if (!isDark) lens(24.dp.toPx(), 24.dp.toPx())
                },
                onDrawSurface = { drawRect(container) },
            ),
    )
}
