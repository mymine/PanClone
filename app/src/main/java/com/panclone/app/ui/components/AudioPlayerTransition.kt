package com.panclone.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

/**
 * 迷你播放器 <-> 全屏播放器的共享展开进度。
 * 0 = 完全收起为迷你条，1 = 完全展开。拖动时直接写入 progress，松手吸附到 0/1。
 */
@Stable
class AudioPlayerTransition internal constructor() {
    val progress = Animatable(0f)
    var isAnimating: Boolean = false
        private set

    suspend fun update(p: Float) {
        isAnimating = false
        progress.snapTo(p.coerceIn(0f, 1f))
    }

    suspend fun settle(expanded: Boolean) {
        isAnimating = true
        progress.animateTo(if (expanded) 1f else 0f, spring(0f, 360f))
        isAnimating = false
    }
}

@Composable
fun rememberAudioPlayerTransition(): AudioPlayerTransition = remember { AudioPlayerTransition() }
