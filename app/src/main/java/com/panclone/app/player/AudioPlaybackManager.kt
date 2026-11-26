package com.panclone.app.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
 *
 * Media3 不允许空 URI 的条目，所以这里不做“占位队列”，而是**只把已经取到直链的
 * 音轨交给播放器**，并在播放时预取正在播放曲目后面 3 首，使队列长度 ≥ 2，
 * 通知栏和迷你播放器才会始终具备“上一首 / 下一首”。
 * PanFile 队列单独保存，点击列表/上一曲/下一曲时若目标还没取链，先取链再真正跳转。
 */
object AudioPlaybackManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val urls = ConcurrentHashMap<Long, String>()
    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()
    private val _artwork = MutableStateFlow<Map<Long, ByteArray>>(emptyMap())
    val artwork: StateFlow<Map<Long, ByteArray>> = _artwork.asStateFlow()

    private lateinit var appContext: Context
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var queueJob: Job? = null
    private var generation = 0L
    private var initialized = false
    private var queueFiles: List<PanFile> = emptyList()
    private var prefetchCursor = 0

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        appContext = context.applicationContext
        val token = SessionToken(appContext, ComponentName(appContext, AudioPlaybackService::class.java))
        val pending = MediaController.Builder(appContext, token).buildAsync()
        future = pending
        pending.addListener({
            runCatching { pending.get() }.onSuccess { mediaController ->
                if (controller != null) return@onSuccess
                controller = mediaController
                mediaController.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        publish()
                        // 每次切换曲目后把后面几首补进队列，保证“下一首”一直可用。
                        if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                            events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)
                        ) {
                            prefetchAhead()
                        }
                    }

                    override fun onMediaMetadataChanged(metadata: MediaMetadata) {
                        val id = mediaController.currentMediaItem?.mediaId?.toLongOrNull() ?: return
                        metadata.artworkData?.let { cacheArtwork(id, it) }
                    }
                })
                publish()
            }.onFailure {
                _state.value = _state.value.copy(error = it.message ?: "连接后台播放器失败")
            }
        }, ContextCompat.getMainExecutor(appContext))

        scope.launch {
            while (isActive) {
                // 播放中每秒刷新进度；暂停/停止时不再轮询，避免后台常驻耗电。
                if (controller?.isPlaying == true) {
                    publish()
                    delay(1_000L)
                } else {
                    delay(5_000L)
                }
            }
        }
    }

    fun playQueue(files: List<PanFile>, startIndex: Int) {
        if (files.isEmpty()) return
        initialize(App.instance)
        val thisRun = ++generation
        queueJob?.cancel()
        queueFiles = files
        val start = startIndex.coerceIn(files.indices)
        prefetchCursor = start
        _state.value = _state.value.copy(
            queue = files,
            index = start,
            count = files.size,
            loadingQueue = true,
            error = "",
        )
        queueJob = scope.launch {
            val player = awaitController()
            val current = files[start]
            val currentUrl = resolveUrl(current)
            if (currentUrl.isBlank()) {
                _state.value = _state.value.copy(loadingQueue = false, error = "获取音频播放链接失败")
                return@launch
            }

            // 先只放可播放的曲目，紧接着补后面两首，让队列立刻有“下一首”。
            val heads = nextFiles(start, 2)
            val semaphore = Semaphore(2)
            coroutineScope {
                heads.map { file ->
                    launch(Dispatchers.IO) {
                        semaphore.withPermit {
                            if (thisRun != generation) return@withPermit
                            if (resolveUrl(file).isNotBlank()) {
                                ensureArtwork(file, urls.getValue(file.fsId))
                                withContext(Dispatchers.Main) {
                                    if (thisRun == generation) {
                                        val c = controller ?: return@withContext
                                        c.addMediaItem(mediaItem(file))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (thisRun != generation) return@launch

            // 先起播当前曲；后面的预取在 addMediaItem 时自然扩展队列。
            player.setMediaItem(mediaItem(current))
            player.prepare()
            player.play()
            publish()
            ensureArtwork(current, currentUrl)

            // 继续按播放方向补满后续曲目。
            val remaining = files.drop(start + 1)
            coroutineScope {
                remaining.forEach { file ->
                    launch(Dispatchers.IO) {
                        if (thisRun != generation) return@withContext
                        if (resolveUrl(file).isNotBlank()) {
                            ensureArtwork(file, urls.getValue(file.fsId))
                            withContext(Dispatchers.Main) {
                                if (thisRun == generation) appendIfMissing(file)
                            }
                        }
                    }
                }
            }
            if (thisRun == generation) {
                _state.value = _state.value.copy(loadingQueue = false)
                publish()
            }
        }
    }

    fun playOrPause() {
        val player = controller ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun previous() = step(-1)
    fun next() = step(1)

    fun playIndex(index: Int) {
        if (index !in queueFiles.indices) return
        startAt(index)
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
    }

    /** 视频开始播放时调用：停掉音频、清空队列，迷你播放器立即消失。 */
    fun stopForVideo() {
        generation++
        queueJob?.cancel()
        controller?.run {
            pause()
            stop()
            clearMediaItems()
        }
        queueFiles = emptyList()
        urls.clear()
        _state.value = AudioPlaybackState()
    }

    /** 迷你条滑动移除：停止播放、移除迷你条并结束前台播放服务。 */
    fun dismissAndStop() {
        stopForVideo()
        runCatching {
            appContext.startService(
                Intent(appContext, AudioPlaybackService::class.java)
                    .setAction(AudioPlaybackService.ACTION_STOP_SERVICE),
            )
        }
    }

    private fun indexOfMediaItem(player: Player, mediaId: String): Int {
        for (i in 0 until player.mediaItemCount) {
            if (player.getMediaItemAt(i).mediaId == mediaId) return i
        }
        return -1
    }

    private fun nextFiles(from: Int, count: Int): List<PanFile> {
        val result = mutableListOf<PanFile>()
        for (step in 1..queueFiles.size) {
            if (result.size >= count) break
            queueFiles.getOrNull(from + step)?.let(result::add)
        }
        return result
    }

    private fun step(delta: Int) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return
        val from = player.currentMediaItemIndex.coerceIn(0, player.mediaItemCount - 1)
        val index = ((from + delta) % player.mediaItemCount + player.mediaItemCount) % player.mediaItemCount
        val file = player.getMediaItemAt(index).mediaId.toLongOrNull()
            ?.let { id -> queueFiles.indexOfFirst { it.fsId == id } }
            ?.takeIf { it >= 0 }
        if (file != null) startAt(file) else player.seekToDefaultPosition(index).also { player.play() }
    }

    private fun startAt(index: Int) {
        val file = queueFiles.getOrNull(index) ?: return
        val player = controller ?: return
        val alreadyInQueue = indexOfMediaItem(player, file.fsId.toString())
        if (urls.containsKey(file.fsId)) {
            if (alreadyInQueue >= 0) {
                player.seekToDefaultPosition(alreadyInQueue)
                player.play()
            } else {
                insertAndPlay(file)
            }
            return
        }
        queueJob?.cancel()
        queueJob = scope.launch {
            val url = resolveUrl(file)
            if (url.isBlank()) {
                _state.value = _state.value.copy(error = "该曲目取链失败")
                return@launch
            }
            ensureArtwork(file, url)
            insertAndPlay(file)
        }
    }

    private fun insertAndPlay(file: PanFile) {
        val player = controller ?: return
        if (indexOfMediaItem(player, file.fsId.toString()) < 0) {
            val at = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
            player.addMediaItem(at, mediaItem(file))
        }
        val target = indexOfMediaItem(player, file.fsId.toString())
        if (target >= 0) {
            player.seekToDefaultPosition(target)
            player.play()
        }
    }

    /** 队列里已有的条目不会重复追加；通知栏因此不会重复同名曲目。 */
    private fun appendIfMissing(file: PanFile) {
        val player = controller ?: return
        if (indexOfMediaItem(player, file.fsId.toString()) >= 0) return
        if (!urls.containsKey(file.fsId)) return
        player.addMediaItem(mediaItem(file))
    }

    /** 把当前曲目后面的几首补进队列，维持“下一首”可用。 */
    private fun prefetchAhead() {
        val player = controller ?: return
        if (queueFiles.isEmpty()) return
        val id = player.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        val at = queueFiles.indexOfFirst { it.fsId == id }
        if (at < 0) return
        for (step in 1..3) {
            val file = queueFiles.getOrNull(at + step) ?: break
            if (indexOfMediaItem(player, file.fsId.toString()) >= 0) continue
            if (urls.containsKey(file.fsId)) appendIfMissing(file) else {
                scope.launch {
                    if (resolveUrl(file).isNotBlank()) {
                        ensureArtwork(file, urls.getValue(file.fsId))
                        appendIfMissing(file)
                    }
                }
            }
            break
        }
    }

    private suspend fun awaitController(): MediaController {
        controller?.let { return it }
        val pending = future ?: error("后台播放器尚未初始化")
        return suspendCancellableCoroutine { continuation ->
            pending.addListener({
                runCatching { pending.get() }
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

    private fun metadata(file: PanFile): MediaMetadata = MediaMetadata.Builder()
        .setTitle(file.name)
        .setIsPlayable(true)
        .apply {
            _artwork.value[file.fsId]?.let {
                setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            }
        }
        .build()

    private fun mediaItem(file: PanFile): MediaItem = MediaItem.Builder()
        .setMediaId(file.fsId.toString())
        .setUri(urls.getValue(file.fsId))
        .setMediaMetadata(metadata(file))
        .build()

    private suspend fun ensureArtwork(file: PanFile, url: String): ByteArray? {
        _artwork.value[file.fsId]?.let { return it }
        val cache = artworkFile(file.fsId)
        if (cache.exists()) {
            return runCatching { cache.readBytes() }.getOrNull()?.also { putArtwork(file.fsId, it) }
        }
        val bytes = readArtwork(url) ?: return null
        runCatching {
            cache.parentFile?.mkdirs()
            cache.writeBytes(bytes)
        }
        putArtwork(file.fsId, bytes)
        return bytes
    }

    private suspend fun readArtwork(url: String): ByteArray? = withContext(Dispatchers.IO) {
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

    private fun cacheArtwork(id: Long, bytes: ByteArray) {
        putArtwork(id, bytes)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val target = artworkFile(id)
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            }
        }
    }

    private fun putArtwork(id: Long, bytes: ByteArray) {
        _artwork.value = _artwork.value + (id to bytes)
    }

    private fun artworkFile(id: Long): File = File(appContext.cacheDir, "audio_artwork/$id.img")

    private fun publish() {
        val player = controller ?: return
        val id = player.currentMediaItem?.mediaId?.toLongOrNull() ?: 0L
        _state.value = _state.value.copy(
            connected = true,
            hasMedia = player.mediaItemCount > 0,
            mediaId = id,
            title = player.mediaMetadata.title?.toString().orEmpty(),
            isPlaying = player.isPlaying,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.coerceAtLeast(0L),
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
            index = queueFiles.indexOfFirst { it.fsId == id }.takeIf { it >= 0 } ?: _state.value.index,
            count = maxOf(player.mediaItemCount, _state.value.queue.size),
        )
    }
}
