package com.panclone.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import com.panclone.app.ui.theme.LocalAppColors

/**
 * 顶部渐变模糊遮罩：内容向上滚动时渐变成背景色，形成毛玻璃顶栏。
 *
 * 用 backdrop 采样页面内容做真模糊，再叠一层自上而下的渐变把边界化开。
 */
@Composable
fun TopFadeBlur(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    height: Dp = 100.dp,
) {
    val colors = LocalAppColors.current
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RoundedCornerShape(0.dp) },
                effects = {
                    vibrancy()
                    blur(22.dp.toPx())
                },
            )
            .background(
                Brush.verticalGradient(
                    0.0f to colors.pageBackground.copy(alpha = 0.30f),
                    0.55f to colors.pageBackground.copy(alpha = 0.72f),
                    1.0f to colors.pageBackground.copy(alpha = 0.0f),
                )
            ),
    )
}
