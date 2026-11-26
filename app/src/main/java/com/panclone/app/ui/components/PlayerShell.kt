package com.panclone.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Sonify 风格播放器外壳。
 *
 * 完整照搬 dormantxxy/Sonify MainActivity.kt 的 PlayerShell 思路：
 * 一个常驻壳从迷你条位置连续变形到全屏；迷你条与播放页是同一壳内的两个内容层，
 * alpha 互补（1-p / p）；同一个竖向 draggable 同时负责上滑展开和下拉收回。
 */
@Composable
fun PlayerShell(
    transition: AudioPlayerTransition,
    miniPlayerHeight: androidx.compose.ui.unit.Dp,
    bottomInset: androidx.compose.ui.unit.Dp,
    miniContent: @Composable () -> Unit,
    playerContent: @Composable () -> Unit,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
) {
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    var parentHeightPx by remember { mutableFloatStateOf(0f) }
    var parentWidthPx by remember { mutableFloatStateOf(0f) }
    var skipFirstDelta by remember { mutableStateOf(false) }
    var lastVelocity by remember { mutableFloatStateOf(0f) }

    val miniHeightPx = with(density) { miniPlayerHeight.toPx() }
    val bottomInsetPx = with(density) { bottomInset.toPx() }
    // 与 Sonify 相同：锚点就是收起态壳顶（迷你条顶边）。
    val anchorPx = (parentHeightPx - bottomInsetPx - miniHeightPx).coerceAtLeast(0f)
    LaunchedEffect(anchorPx) { transition.setAnchor(anchorPx) }

    val p = transition.progress
    val shellTopPx = anchorPx * (1f - p)
    val shellHeightPx = (parentHeightPx - shellTopPx - bottomInsetPx).coerceAtLeast(miniHeightPx)
    // 收起态左右留白由调用方通过 miniContent 自己控制；外壳左右统一按 progress 插值到 0。
    val collapsedHorizontalPx = (parentWidthPx * 0.04f).coerceAtLeast(0f)
    val horizontalPx = collapsedHorizontalPx * (1f - p)
    val collapsedRadiusPx = miniHeightPx / 2f - 0.5f
    val radiusPx = (collapsedRadiusPx * (1f - p)).coerceAtLeast(0f)

    val draggableState = rememberDraggableState { delta ->
        if (!transition.dragging) return@rememberDraggableState
        var applied = delta
        if (skipFirstDelta) {
            skipFirstDelta = false
            applied = if (delta > 0f) (delta - touchSlop).coerceAtLeast(0f)
            else (delta + touchSlop).coerceAtMost(0f)
        }
        transition.dragBy(applied)
    }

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
                .offset { IntOffset(horizontalPx.roundToInt(), shellTopPx.roundToInt()) }
                .size(
                    width = androidx.compose.ui.unit.Dp((parentWidthPx - horizontalPx * 2f) / density.density),
                    height = androidx.compose.ui.unit.Dp(shellHeightPx / density.density),
                )
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(
                    androidx.compose.ui.unit.Dp(radiusPx / density.density)
                ))
                .background(Color(0xFF07111F))
                .draggable(
                    state = draggableState,
                    orientation = Orientation.Vertical,
                    onDragStarted = {
                        transition.startDrag()
                        skipFirstDelta = true
                        lastVelocity = 0f
                    },
                    onDragStopped = { velocity ->
                        lastVelocity = velocity
                        val vPx = with(density) { 300.dp.toPx() }
                        val expand = when {
                            velocity > vPx -> true
                            velocity < -vPx -> false
                            else -> transition.dragOffsetY >= anchorPx * 0.22f
                        }
                        transition.endDrag(expand, velocity)
                        if (expand) onExpand() else if (transition.progress < 0.02f) onCollapse()
                    },
                )
                .clickable {
                    if (transition.progress < 0.02f) onExpand()
                },
        ) {
            // 迷你条层：与 Sonify 一样按 1-progress 连续淡出，整段行程保持可见。
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (1f - p).coerceIn(0f, 1f) },
                contentAlignment = Alignment.Center,
            ) { miniContent() }

            // 全屏播放层：与迷你层互补，随行程连续显现。
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = p.coerceIn(0f, 1f) },
            ) { playerContent() }
        }
    }
}
