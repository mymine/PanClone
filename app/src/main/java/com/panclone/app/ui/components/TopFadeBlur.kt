package com.panclone.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur

/** 只采样并模糊背后内容：无染色、折射、高光、阴影或边线。 */
@Composable
fun TopFadeBlur(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clipToBounds()
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                effects = { blur(20.dp.toPx()) },
                highlight = null,
                shadow = null,
                innerShadow = null,
                onDrawSurface = {},
            ),
    )
}
