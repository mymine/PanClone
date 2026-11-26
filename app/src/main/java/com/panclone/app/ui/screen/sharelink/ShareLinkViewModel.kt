package com.panclone.app.ui.screen.sharelink

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.panclone.app.App
import com.panclone.app.data.ShareLinkRequest
import com.panclone.app.data.repo.BaiduShareRepository
import com.panclone.app.data.repo.SharePage
import com.panclone.app.data.repo.SharedFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class ShareLinkUiState(
    val request: ShareLinkRequest? = null,
    val page: SharePage? = null,
    val directoryStack: List<String> = listOf(""),
    val loading: Boolean = false,
    val error: String = "",
    val selected: Set<Long> = emptySet(),
    val pickingDestination: Boolean = false,
    val message: String = "",
)

class ShareLinkViewModel : ViewModel() {
    private val repo = BaiduShareRepository()
    private val _state = MutableStateFlow(ShareLinkUiState())
    val state: StateFlow<ShareLinkUiState> = _state.asStateFlow()

    fun open(request: ShareLinkRequest) {
        if (_state.value.request == request && _state.value.page != null) return
        _state.value = ShareLinkUiState(request = request)
        load("")
    }

    fun enter(file: SharedFile) {
        if (!file.isDirectory) return
        _state.value = _state.value.copy(
            directoryStack = _state.value.directoryStack + file.path,
            selected = emptySet(),
        )
        load(file.path)
    }

    fun goUp(): Boolean {
        val stack = _state.value.directoryStack
        if (stack.size <= 1) return false
        val next = stack.dropLast(1)
        _state.value = _state.value.copy(directoryStack = next, selected = emptySet())
        load(next.last())
        return true
    }

    fun toggle(file: SharedFile) {
        val selected = _state.value.selected
        _state.value = _state.value.copy(
            selected = if (file.fsId in selected) selected - file.fsId else selected + file.fsId,
        )
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selected = emptySet())
    }

    fun openDestination() {
        if (selectedFiles().isEmpty()) return
        _state.value = _state.value.copy(pickingDestination = true)
    }

    fun closeDestination() {
        _state.value = _state.value.copy(pickingDestination = false)
    }

    fun transfer(destination: String) {
        val page = _state.value.page ?: return
        val files = selectedFiles()
        if (files.isEmpty()) return
        _state.value = _state.value.copy(pickingDestination = false, loading = true)
        viewModelScope.launch {
            repo.transfer(page, files, destination)
                .onSuccess {
                    _state.value = _state.value.copy(
                        loading = false,
                        selected = emptySet(),
                        message = "已转存到 $destination",
                    )
                }
                .onFailure { fail(it) }
        }
    }

    fun downloadSelected() {
        val page = _state.value.page ?: return
        val files = selectedFiles().filterNot { it.isDirectory }
        if (files.isEmpty()) {
            _state.value = _state.value.copy(message = "文件夹请先转存后再下载")
            return
        }
        _state.value = _state.value.copy(loading = true)
        viewModelScope.launch {
            var added = 0
            val dir = File(App.instance.session.downloadDir)
            files.forEach { file ->
                repo.downloadUrl(page, file).onSuccess { url ->
                    val task = App.instance.transfers.addDirectDownload(
                        name = file.name,
                        url = url,
                        size = file.size,
                        localDir = dir,
                        thumb = file.thumbs?.url3.orEmpty(),
                    )
                    App.instance.transfers.start(task.id)
                    added++
                }
            }
            _state.value = _state.value.copy(
                loading = false,
                selected = emptySet(),
                message = if (added > 0) "已加入下载队列 $added 项" else "分享文件取链失败",
            )
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = "")
    }

    private fun selectedFiles(): List<SharedFile> {
        val ids = _state.value.selected
        return _state.value.page?.files.orEmpty().filter { it.fsId in ids }
    }

    private fun load(directory: String) {
        val request = _state.value.request ?: return
        if (App.instance.session.cookie.isBlank()) {
            _state.value = _state.value.copy(error = "请先登录百度网盘，再打开分享链接")
            return
        }
        _state.value = _state.value.copy(loading = true, error = "")
        viewModelScope.launch {
            repo.list(request, directory)
                .onSuccess { page ->
                    _state.value = _state.value.copy(
                        page = page,
                        loading = false,
                        error = "",
                    )
                }
                .onFailure { fail(it) }
        }
    }

    private fun fail(error: Throwable) {
        _state.value = _state.value.copy(
            loading = false,
            error = error.message ?: "操作失败",
        )
    }
}
