package com.panclone.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Sonify 风格播放器外壳（修正版）。
 *
 * 一个常驻外壳从迷你条位置连续变形到全屏；迷你条与播放页共享同一个进度 p。
 * 手势全部由外壳自己的 pointerInput 接管，避免内部 mini 手势 consume 导致外层失效。
 */
@Composable
fun PlayerShell(
    transition: AudioPlayerTransition,
    miniPlayerHeight: Dp,
    bottomInset: Dp,
    onDismiss: () -> Unit,
    onExpandRequest: () -> Unit,
    miniContent: @Composable () -> Unit,
    playerContent: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    var parentHeightPx by remember { mutableFloatStateOf(0f) }
    var parentWidthPx by remember { mutableFloatStateOf(0f) }
    var skipFirstDelta by remember { mutableFloatStateOf(false) }

    val miniHeightPx = with(density) { miniPlayerHeight.toPx() }
    val bottomInsetPx = with(density) { bottomInset.toPx() }
    val anchorPx = (parentHeightPx - bottomInsetPx - miniHeightPx).coerceAtLeast(0f)
    LaunchedEffect(anchorPx) { transition.setAnchor(anchorPx) }

    val p = transition.progress.coerceIn(0f, 1f)
    val shellTopPx = anchorPx * (1f - p)
    val shellHeightPx = (parentHeightPx - shellTopPx - bottomInsetPx).coerceAtLeast(miniHeightPx)
    // 收起态宽度与 AppRoot 里原来的 0.92 屏宽一致；展开态铺满。
    val collapsedWidthPx = parentWidthPx * 0.92f
    val shellWidthPx = collapsedWidthPx + (parentWidthPx - collapsedWidthPx) * p
    val collapsedRadiusPx = miniHeightPx / 2f - 0.5f
    val radiusPx = (collapsedRadiusPx * (1f - p)).coerceAtLeast(0f)

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged {
                parentHeightPx = it.height.toFloat()
                parentWidthPx = it.width.toFloat()
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        if (anchorPx <= 0f || parentHeightPx <= 0f) return@Box

        Box(
            Modifier
                .offset { IntOffset(0, shellTopPx.roundToInt()) }
                .size(
                    width = Dp(shellWidthPx / density.density),
                    height = Dp(shellHeightPx / density.density),
                )
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(Dp(radiusPx / density.density)))
                .graphicsLayer {
                    // 收起态不画纯黑底；展开态由播放页自身背景接管，这里只保证裁剪圆角。
                    alpha = 1f
                }
                .pointerInput(Unit) {
                    var totalX = 0f
                    var totalY = 0f
                    var decided = false
                    var horizontal = false
                    androidx.compose.foundation.gestures.detectDragGestures(
                        onDragStart = {
                            totalX = 0f; totalY = 0f; decided = false
                            horizontal = false
                            skipFirstDelta = true
                        },
                        onDrag = { change, drag ->
                            change.consume()
                            var dy = drag.y
                            if (skipFirstDelta) {
                                skipFirstDelta = false
                                dy = if (dy > 0f) (dy - touchSlop).coerceAtLeast(0f)
                                else (dy + touchSlop).coerceAtMost(0f)
                            }
                            totalX += drag.x
                            totalY += dy
                            if (!decided && (abs(totalX) > touchSlop || abs(totalY) > touchSlop)) {
                                decided = true
                                horizontal = abs(totalX) > abs(totalY)
                                if (!horizontal) transition.startDrag()
                            }
                            if (decided && horizontal) {
                                // 横向滑动只用于移除，视觉交给 miniContent 自身不需要位移。
                            } else if (decided) {
                                transition.dragBy(dy)
                            }
                        },
                        onDragEnd = {
                            if (!decided) return@detectDragGestures
                            if (horizontal) {
                                if (abs(totalX) > 150f) onDismiss()
                                return@detectDragGestures
                            }
                            val expand = transition.dragOffsetY >= anchorPx * 0.22f
                            transition.endDrag(expand)
                            if (expand) onExpandRequest()
                        },
                        onDragCancel = {
                            if (transition.dragging) transition.endDrag(transition.progress >= 0.22f)
                        },
                    )
                    detectTapGestures {
                        if (transition.progress < 0.02f) onExpandRequest()
                    }
                },
        ) {
            // 收起态：原迷你条内容，自己带 backdrop 胶囊背景。
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (1f - p).coerceIn(0f, 1f) },
                contentAlignment = Alignment.Center,
            ) { miniContent() }

            // 展开态：全屏播放页，自己铺背景。
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = p.coerceIn(0f, 1f) },
            ) { playerContent() }
        }
    }
}
