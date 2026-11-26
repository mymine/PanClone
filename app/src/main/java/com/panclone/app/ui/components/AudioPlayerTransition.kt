package com.panclone.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Sonify 风格播放器外壳状态。
 *
 * 借鉴仓库 dormantxxy/Sonify MainActivity.kt 的 PlayerShell：
 * - offsetY 是唯一位移源，范围 0..anchor；
 * - progress = currentOffset / anchor；
 * - dragOffsetY 在拖拽期间直接跟手，松手后 snap 回 offsetY 再动画落位；
 * - 落位用 spring(400, 1f)，避免尾部龟速爬行。
 */
@Stable
class AudioPlayerTransition internal constructor() {
    val offsetY = Animatable(0f)
    var dragOffsetY by mutableFloatStateOf(0f)
        private set
    var dragging by mutableStateOf(false)
        private set
    var anchorPx by mutableFloatStateOf(0f)
        private set
    var motionJob: Job? by mutableStateOf(null)
        private set

    val progress: Float
        get() = if (anchorPx <= 0f) 0f else ((if (dragging) dragOffsetY else offsetY.value) / anchorPx).coerceIn(0f, 1f)

    fun setAnchor(px: Float) {
        if (px <= 0f) return
        val was = anchorPx
        anchorPx = px
        offsetY.updateBounds(0f, px)
        if (was > 0f && !dragging && motionJob == null) {
            val p = (offsetY.value / was).coerceIn(0f, 1f)
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                offsetY.snapTo(p * px)
            }
        }
    }

    fun startDrag() {
        dragging = true
        dragOffsetY = offsetY.value.coerceIn(0f, anchorPx)
    }

    fun dragBy(delta: Float) {
        if (!dragging || anchorPx <= 0f) return
        dragOffsetY = (dragOffsetY + delta).coerceIn(0f, anchorPx)
    }

    fun setDragOffset(value: Float) {
        if (!dragging || anchorPx <= 0f) return
        dragOffsetY = value.coerceIn(0f, anchorPx)
    }

    fun endDrag(expand: Boolean, initialVelocity: Float = 0f) {
        if (!dragging) return
        dragging = false
        val from = dragOffsetY
        val target = if (expand) anchorPx else 0f
        if (anchorPx <= 0f || (target == 0f && from <= 0f) || (target > 0f && from >= anchorPx)) {
            motionJob = null
            return
        }
        motionJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            try {
                offsetY.snapTo(from)
                offsetY.animateTo(
                    targetValue = target,
                    initialVelocity = initialVelocity,
                    animationSpec = spring(
                        stiffness = 400f,
                        dampingRatio = 1f,
                        visibilityThreshold = 1f,
                    ),
                )
                offsetY.snapTo(target)
            } finally {
                motionJob = null
            }
        }
    }

    fun animateTo(expand: Boolean) {
        if (anchorPx <= 0f) return
        motionJob?.cancel()
        val target = if (expand) anchorPx else 0f
        motionJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            try {
                offsetY.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        stiffness = 400f,
                        dampingRatio = 1f,
                        visibilityThreshold = 1f,
                    ),
                )
                offsetY.snapTo(target)
            } finally {
                motionJob = null
            }
        }
    }
}

@Composable
fun rememberAudioPlayerTransition(): AudioPlayerTransition = remember { AudioPlayerTransition() }
