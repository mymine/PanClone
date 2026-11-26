package com.panclone.app.ui.screen.preview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.panclone.app.App
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.net.PanApi
import com.panclone.app.data.repo.FileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

data class PreviewUiState(
    val title: String = "",
    val loading: Boolean = true,
    val error: String = "",
    val imageUrl: String? = null,
    val textContent: String? = null,
)

class PreviewViewModel : ViewModel() {
    private val api = App.instance.api
    private val repo = FileRepository(api)

    private val _state = MutableStateFlow(PreviewUiState())
    val state: StateFlow<PreviewUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    fun load(file: PanFile) {
        loadJob?.cancel()
        _state.value = PreviewUiState(title = file.name, loading = true)
        loadJob = viewModelScope.launch {
            val ext = file.name.substringAfterLast('.', "").lowercase()
            val isImage = ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
            val isText = ext in setOf("txt", "md", "json", "xml", "log", "csv", "kt", "java", "js", "html", "css", "yaml", "yml")

            // 图片优先用官方缩略图，加载快且不需要直链
            if (isImage) {
                val thumb = file.thumbs?.url3?.ifBlank { null }
                    ?: file.thumbs?.url2?.ifBlank { null }
                    ?: file.thumbs?.url1?.ifBlank { null }
                when (val r = repo.dlink(file.path)) {
                    is FileRepository.Result.Ok -> _state.value =
                        _state.value.copy(loading = false, imageUrl = r.data)
                    is FileRepository.Result.Err -> {
                        // 直链失败时退回缩略图
                        if (thumb != null) {
                            _state.value = _state.value.copy(loading = false, imageUrl = thumb)
                        } else {
                            _state.value = _state.value.copy(loading = false, error = r.message)
                        }
                    }
                }
                return@launch
            }

            if (isText) {
                when (val r = repo.dlink(file.path)) {
                    is FileRepository.Result.Ok -> {
                        val text = fetchText(r.data).take(200_000)
                        _state.value = _state.value.copy(loading = false, textContent = text)
                    }
                    is FileRepository.Result.Err -> _state.value =
                        _state.value.copy(loading = false, error = r.message)
                }
                return@launch
            }

            _state.value = _state.value.copy(loading = false)
        }
    }

    private suspend fun fetchText(url: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", PanApi.UA)
                .header("Cookie", App.instance.session.cookie)
                .build()
            api.downloadClient.newCall(req).execute().use { resp ->
                resp.body?.string().orEmpty()
            }
        }.getOrDefault("")
    }
}
