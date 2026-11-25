package com.panclone.app.ui.screen.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.panclone.app.App
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.repo.FileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class SortField(val apiValue: String, val label: String) {
    NAME("name", "名称"),
    TIME("time", "时间"),
    SIZE("size", "大小"),
    TYPE("type", "类型"),
}

data class FilesUiState(
    val path: String = "/",
    val items: List<PanFile> = emptyList(),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: String = "",
    val sortField: SortField = SortField.NAME,
    val sortDesc: Boolean = false,
    val selecting: Boolean = false,
    val selected: Set<Long> = emptySet(),
    val authFailed: Boolean = false,
    val message: String = "",
)

class FilesViewModel : ViewModel() {
    private val repo = FileRepository(App.instance.api)

    private val _state = MutableStateFlow(FilesUiState())
    val state: StateFlow<FilesUiState> = _state.asStateFlow()

    init { load("/") }

    fun load(path: String, refresh: Boolean = false) {
        _state.value = _state.value.copy(
            loading = !refresh,
            refreshing = refresh,
            error = "",
            path = path,
            selecting = false,
            selected = emptySet(),
        )
        viewModelScope.launch {
            val s = _state.value
            when (val r = repo.list(path, order = s.sortField.apiValue, desc = s.sortDesc)) {
                is FileRepository.Result.Ok -> {
                    // 目录优先，再按当前排序
                    val sorted = r.data.sortedWith(
                        compareByDescending<PanFile> { it.isDirectory }
                    )
                    _state.value = _state.value.copy(items = sorted, loading = false, refreshing = false)
                }
                is FileRepository.Result.Err -> _state.value = _state.value.copy(
                    loading = false, refreshing = false,
                    error = r.message, authFailed = r.authFailed,
                )
            }
        }
    }

    fun refresh() = load(_state.value.path, refresh = true)

    fun enter(file: PanFile) {
        if (file.isDirectory) load(file.path)
    }

    fun goUp() {
        val p = _state.value.path
        if (p == "/") return
        load(p.substringBeforeLast('/').ifEmpty { "/" })
    }

    fun setSort(field: SortField) {
        val s = _state.value
        val desc = if (s.sortField == field) !s.sortDesc else false
        _state.value = s.copy(sortField = field, sortDesc = desc)
        load(s.path)
    }

    fun beginSelect(file: PanFile) {
        _state.value = _state.value.copy(selecting = true, selected = setOf(file.fsId))
    }

    fun toggleSelect(file: PanFile) {
        val s = _state.value
        val next = if (file.fsId in s.selected) s.selected - file.fsId else s.selected + file.fsId
        _state.value = s.copy(selected = next, selecting = next.isNotEmpty())
    }

    fun cancelSelect() {
        _state.value = _state.value.copy(selecting = false, selected = emptySet())
    }

    fun selectedFiles(): List<PanFile> {
        val s = _state.value
        return s.items.filter { it.fsId in s.selected }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            when (val r = repo.createFolder(_state.value.path, name)) {
                is FileRepository.Result.Ok -> { toast("已创建"); refresh() }
                is FileRepository.Result.Err -> toast(r.message)
            }
        }
    }

    fun rename(file: PanFile, newName: String) {
        viewModelScope.launch {
            when (val r = repo.rename(file.path, newName)) {
                is FileRepository.Result.Ok -> { toast("已重命名"); refresh() }
                is FileRepository.Result.Err -> toast(r.message)
            }
        }
    }

    fun delete(files: List<PanFile>) {
        viewModelScope.launch {
            when (val r = repo.delete(files.map { it.path })) {
                is FileRepository.Result.Ok -> { toast("已删除"); cancelSelect(); refresh() }
                is FileRepository.Result.Err -> toast(r.message)
            }
        }
    }

    fun moveOrCopy(files: List<PanFile>, dest: String, copy: Boolean) {
        viewModelScope.launch {
            when (val r = repo.moveOrCopy(files.map { it.path }, dest, copy)) {
                is FileRepository.Result.Ok -> { toast(if (copy) "已复制" else "已移动"); cancelSelect(); refresh() }
                is FileRepository.Result.Err -> toast(r.message)
            }
        }
    }

    fun share(files: List<PanFile>, withPassword: Boolean) {
        viewModelScope.launch {
            when (val r = repo.share(files.map { it.path }, withPassword)) {
                is FileRepository.Result.Ok -> {
                    com.panclone.app.ui.screen.share.recordShare(r.data.first, r.data.second)
                    toast("已创建分享，可在分享页复制链接")
                }
                is FileRepository.Result.Err -> toast(r.message)
            }
        }
    }

    fun search(key: String) {
        if (key.isBlank()) { refresh(); return }
        _state.value = _state.value.copy(loading = true, error = "")
        viewModelScope.launch {
            when (val r = repo.search(key, _state.value.path)) {
                is FileRepository.Result.Ok -> _state.value = _state.value.copy(items = r.data, loading = false)
                is FileRepository.Result.Err -> _state.value = _state.value.copy(loading = false, error = r.message)
            }
        }
    }

    fun consumeMessage() { _state.value = _state.value.copy(message = "") }

    private fun toast(msg: String) { _state.value = _state.value.copy(message = msg) }
}
