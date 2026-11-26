package com.panclone.app.player

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.panclone.app.App
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.net.PanApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AudioPlaybackState(
    val connected: Boolean = false,
    val hasMedia: Boolean = false,
    val loadingQueue: Boolean = false,
    val mediaId: Long = 0L,
    val title: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val index: Int = 0,
    val count: Int = 0,
    val queue: List<PanFile> = emptyList(),
    val error: String = "",
)

/**
 * UI 与 MediaSessionService 之间唯一的音频入口。
 * 直链和内嵌封面只解析一次；封面写入磁盘缓存，后台由 Media3 原生会话继续播放。
 */
object AudioPlaybackManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val urls = ConcurrentHashMap<Long, String>()
    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()
    private val _artwork = MutableStateFlow<Map<Long, ByteArray>>(emptyMap())
    val artwork: StateFlow<Map<Long, ByteArray>> = _artwork.asStateFlow()

    private lateinit var appContext: Context
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var queueJob: Job? = null
    private var generation = 0L
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        appContext = context.applicationContext
        val token = SessionToken(appContext, ComponentName(appContext, AudioPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching { future.get() }.onSuccess { mediaController ->
                if (controller != null) return@onSuccess
                controller = mediaController
                mediaController.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) = updateState()

                    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                        val id = mediaController.currentMediaItem?.mediaId?.toLongOrNull() ?: return
                        mediaMetadata.artworkData?.let { saveArtwork(id, it) }
                    }
                })
                updateState()
            }.onFailure {
                _state.value = _state.value.copy(error = it.message ?: "连接后台播放器失败")
            }
        }, ContextCompat.getMainExecutor(appContext))

        scope.launch {
            while (isActive) {
                if (controller?.isPlaying == true) updateState()
                delay(if (controller?.isPlaying == true) 1_000L else 5_000L)
            }
        }
    }

    fun playQueue(files: List<PanFile>, startIndex: Int) {
        if (files.isEmpty()) return
        initialize(App.instance)
        generation++
        val requestGeneration = generation
        queueJob?.cancel()
        val safeIndex = startIndex.coerceIn(files.indices)
        _state.value = _state.value.copy(
            queue = files,
            index = safeIndex,
            count = files.size,
            loadingQueue = true,
            error = "",
        )
        queueJob = scope.launch {
            val mediaController = awaitController()
            val firstFile = files[safeIndex]
            val firstUrl = resolveUrl(firstFile)
            if (firstUrl.isBlank()) {
                _state.value = _state.value.copy(loadingQueue = false, error = "获取音频播放链接失败")
                return@launch
            }
            mediaController.setMediaItem(mediaItem(firstFile, firstUrl))
            mediaController.prepare()
            mediaController.play()
            updateState()

            launch {
                val art = ensureArtwork(firstFile, firstUrl)
                if (art != null && mediaController.currentMediaItem?.mediaId == firstFile.fsId.toString()) {
                    mediaController.replaceMediaItem(
                        mediaController.currentMediaItemIndex,
                        mediaItem(firstFile, firstUrl),
                    )
                }
            }

            val semaphore = Semaphore(3)
            val resolved = coroutineScope {
                files.map { file ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val url = resolveUrl(file)
                            if (url.isBlank()) null else {
                                ensureArtwork(file, url)
                                mediaItem(file, url)
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            if (requestGeneration != generation || resolved.isEmpty()) return@launch

            val currentId = mediaController.currentMediaItem?.mediaId
            val currentPosition = mediaController.currentPosition.coerceAtLeast(0L)
            val shouldPlay = mediaController.playWhenReady
            val targetIndex = resolved.indexOfFirst { it.mediaId == currentId }
                .takeIf { it >= 0 }
                ?: resolved.indexOfFirst { it.mediaId == firstFile.fsId.toString() }.coerceAtLeast(0)
            mediaController.setMediaItems(resolved, targetIndex, currentPosition)
            mediaController.prepare()
            if (shouldPlay) mediaController.play()
            _state.value = _state.value.copy(loadingQueue = false)
            updateState()
        }
    }

    fun playOrPause() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun previous() {
        controller?.seekToPreviousMediaItem()
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun playIndex(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        c.seekToDefaultPosition(index)
        c.play()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
    }

    private suspend fun awaitController(): MediaController {
        controller?.let { return it }
        val future = controllerFuture ?: error("后台播放器尚未初始化")
        return suspendCancellableCoroutine { continuation ->
            future.addListener({
                runCatching { future.get() }
                    .onSuccess { if (continuation.isActive) continuation.resume(it) }
                    .onFailure { if (continuation.isActive) continuation.resumeWithException(it) }
            }, ContextCompat.getMainExecutor(appContext))
        }
    }

    private suspend fun resolveUrl(file: PanFile): String {
        urls[file.fsId]?.let { return it }
        val url = App.instance.api.locatedownload(file.path)
        if (url.isNotBlank()) urls[file.fsId] = url
        return url
    }

    private fun mediaItem(file: PanFile, url: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(file.name)
            .setIsPlayable(true)
            .apply {
                _artwork.value[file.fsId]?.let {
                    setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(file.fsId.toString())
            .setUri(url)
            .setMediaMetadata(metadata)
            .build()
    }

    private suspend fun ensureArtwork(file: PanFile, url: String): ByteArray? {
        _artwork.value[file.fsId]?.let { return it }
        val cache = artworkFile(file.fsId)
        if (cache.exists()) {
            return runCatching { cache.readBytes() }.getOrNull()?.also { putArtwork(file.fsId, it) }
        }
        val bytes = readEmbeddedArtwork(url) ?: return null
        runCatching {
            cache.parentFile?.mkdirs()
            cache.writeBytes(bytes)
        }
        putArtwork(file.fsId, bytes)
        return bytes
    }

    private suspend fun readEmbeddedArtwork(url: String): ByteArray? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(
                url,
                mapOf(
                    "User-Agent" to PanApi.UA,
                    "Cookie" to App.instance.session.cookie,
                ),
            )
            retriever.embeddedPicture
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun saveArtwork(id: Long, bytes: ByteArray) {
        putArtwork(id, bytes)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val file = artworkFile(id)
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
            }
        }
    }

    private fun putArtwork(id: Long, bytes: ByteArray) {
        _artwork.value = _artwork.value + (id to bytes)
    }

    private fun artworkFile(id: Long): File =
        File(appContext.cacheDir, "audio_artwork/$id.img")

    private fun updateState() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId?.toLongOrNull() ?: 0L
        _state.value = _state.value.copy(
            connected = true,
            hasMedia = c.mediaItemCount > 0,
            mediaId = id,
            title = c.mediaMetadata.title?.toString().orEmpty(),
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0L),
            durationMs = c.duration.coerceAtLeast(0L),
            bufferedPositionMs = c.bufferedPosition.coerceAtLeast(0L),
            index = if (_state.value.loadingQueue && c.mediaItemCount == 1) {
                _state.value.index
            } else {
                c.currentMediaItemIndex.coerceAtLeast(0)
            },
            count = maxOf(c.mediaItemCount, _state.value.queue.size),
        )
    }
}
