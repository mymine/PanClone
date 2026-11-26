package com.panclone.app.ui.screen.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.panclone.app.App
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.repo.FileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PlayerUiState(
    val title: String = "",
    val preparing: Boolean = true,
    val error: String = "",
    /** 播放地址；放进 state，加载完成后触发重组 */
    val url: String = "",
    /** 切画质后要恢复的进度 */
    val resumePositionMs: Long = 0L,
    /** 当前画质：0=原画(直连)，2160=2K，720/480/360=省流转码 */
    val quality: Int = 480,
    /** 网页支持档位（实测）：0=原画，2160=2K，720/480/360；1080 服务端不认 */
    val qualityOptions: List<Int> = listOf(0, 2160, 720, 480, 360),
)

/**
 * 播放页 ViewModel。
 * 原画用 locatedownload 直连；省流用网页版 /api/streaming 的 m3u8。
 * 默认省流 480，保证 mov 等大文件/特殊编码也能播。
 */
class PlayerViewModel : ViewModel() {
    private val app = App.instance
    private val repo = FileRepository(app.api)

    private var currentFile: PanFile? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    fun load(file: PanFile) {
        currentFile = file
        loadQuality(_state.value.quality, keepPosition = false)
    }

    /** 切换画质：保留当前进度。 */
    fun setQuality(quality: Int, currentPositionMs: Long = 0L) {
        if (quality == _state.value.quality && _state.value.url.isNotBlank()) return
        loadQuality(quality, keepPosition = true, position = currentPositionMs)
    }

    private fun loadQuality(quality: Int, keepPosition: Boolean, position: Long = 0L) {
        val file = currentFile ?: return
        _state.value = _state.value.copy(
            title = file.name,
            preparing = true,
            error = "",
            url = "",
            quality = quality,
            resumePositionMs = if (keepPosition) position else 0L,
        )
        viewModelScope.launch {
            val result = if (quality == 0) {
                runCatching { repo.dlink(file.path) }.getOrElse { FileRepository.Result.Err(it.message ?: "获取直链失败") }
            } else {
                repo.videoStream(file.path, quality)
            }
            when (result) {
                is FileRepository.Result.Ok -> _state.value = _state.value.copy(
                    preparing = false,
                    url = result.data,
                )
                is FileRepository.Result.Err -> _state.value = _state.value.copy(
                    preparing = false,
                    error = result.message,
                )
            }
        }
    }

    fun rememberProgress(position: Long, duration: Long) { /* 由 saveProgress 落盘 */ }
    fun saveProgress(position: Long, duration: Long) { /* 视频不再保存进度 */ }
}
