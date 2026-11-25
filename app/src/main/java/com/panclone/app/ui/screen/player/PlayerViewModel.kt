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
)

/**
 * 播放页 ViewModel。直链有时效，进入播放页时实时获取；
 * 播放进度存在 prefs 中，二次进入续播。
 */
class PlayerViewModel : ViewModel() {
    private val app = App.instance
    private val repo = FileRepository(app.api)

    var url: String = ""
        private set
    var startPositionMs: Long = 0L
        private set

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    fun load(file: PanFile) {
        _state.value = PlayerUiState(title = file.name, preparing = true)
        startPositionMs = app.session.let { prefsProgress(file.fsId) }
        viewModelScope.launch {
            when (val r = repo.dlink(file.fsId)) {
                is FileRepository.Result.Ok -> {
                    url = r.data
                    _state.value = _state.value.copy(preparing = false)
                }
                is FileRepository.Result.Err -> _state.value =
                    _state.value.copy(preparing = false, error = r.message)
            }
        }
    }

    fun rememberProgress(position: Long, duration: Long) { /* 由 saveProgress 落盘 */ }

    fun saveProgress(position: Long, duration: Long) {
        if (duration > 0 && position > 0) {
            app.getSharedPreferences("progress", 0)
                .edit()
                .putLong("pos_$currentFsId", position)
                .apply()
        }
    }

    private var currentFsId: Long = 0L

    private fun prefsProgress(fsId: Long): Long {
        currentFsId = fsId
        return app.getSharedPreferences("progress", 0).getLong("pos_$fsId", 0L)
    }
}
