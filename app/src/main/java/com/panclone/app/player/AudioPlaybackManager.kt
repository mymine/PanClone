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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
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
    private var musicPageQueue: List<PanFile> = emptyList()
    private var musicPageIndex: Int = 0
    private var musicPageMode = false
    private var oneShotMode = false
    private var resumeOnFocusGain = false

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
                        if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) extendQueue()
                        if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) &&
                            player.playbackState == Player.STATE_ENDED) {
                            onQueueEnded()
                        }
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        // 非用户主动暂停 = 被其他 App/系统打断，记录以便焦点恢复时继续
                        if (!playWhenReady && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                            resumeOnFocusGain = true
                        }
                    }

                    override fun onMediaMetadataChanged(metadata: MediaMetadata) {
                        val id = mediaController.currentMediaItem?.mediaId?.toLongOrNull() ?: return
                        metadata.artworkData?.let { cacheArtwork(id, it) }
                    }
                })
                publish()
                if (resumeOnFocusGain && mediaController.mediaItemCount > 0) {
                    mediaController.play()
                    resumeOnFocusGain = false
                }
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

    fun playQueue(files: List<PanFile>, startIndex: Int, fromMusicPage: Boolean = false) {
        if (files.isEmpty()) return
        if (fromMusicPage) {
            musicPageQueue = files
            musicPageIndex = startIndex
            musicPageMode = true
            oneShotMode = false
        } else if (musicPageMode && musicPageQueue.isNotEmpty()) {
            // 非音乐页播放，但已有音乐页队列：播完后回到音乐页队列继续
            oneShotMode = true
        } else {
            // 非音乐页播放，无音乐页队列：播完自动停止并移除
            oneShotMode = true
        }
        initialize(App.instance)
        val start = startIndex.coerceIn(files.indices)
        val target = files[start]
        val player = controller
        if (player != null && player.mediaItemCount > 0) {
            val currentId = player.currentMediaItem?.mediaId?.toLongOrNull()
            if (currentId == target.fsId) {
                // 点击当前曲目：切换播放/暂停，不重新起播
                if (player.isPlaying) player.pause() else player.play()
                return
            }
        }
        val thisRun = ++generation
        queueJob?.cancel()
        queueFiles = files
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

            // 起播当前曲，并立刻把后面 2 首取链后入队：通知栏/迷你条必须有“下一首”。
            player.setMediaItem(mediaItem(current))
            player.prepare()
            player.play()
            publish()
            ensureArtwork(current, currentUrl)
            for (file in nextFiles(start, 2)) {
                if (thisRun != generation) return@launch
                if (resolveUrl(file).isNotBlank()) {
                    ensureArtwork(file, urls.getValue(file.fsId))
                    appendIfMissing(file)
                }
            }

            if (thisRun == generation) {
                _state.value = _state.value.copy(loadingQueue = false)
                publish()
            }
        }
    }

    private fun onQueueEnded() {
        if (oneShotMode && musicPageQueue.isNotEmpty()) {
            // 临时播放结束，回到音乐页队列继续
            oneShotMode = false
            musicPageMode = true
            playQueue(musicPageQueue, musicPageIndex, fromMusicPage = true)
        } else if (oneShotMode) {
            // 临时播放结束，无音乐页队列，自动停止
            oneShotMode = false
            dismissAndStop()
        }
    }

    fun onResumeFromFocus() {
        if (resumeOnFocusGain) {
            controller?.play()
            resumeOnFocusGain = false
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

    private var sleepJob: Job? = null
    private val _sleepAt = MutableStateFlow(0L)
    /** 定时关闭：0 表示未开启；到点暂停播放，迷你条保留。 */
    val sleepAt: StateFlow<Long> = _sleepAt.asStateFlow()

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _sleepAt.value = 0L
            return
        }
        val until = System.currentTimeMillis() + minutes * 60_000L
        _sleepAt.value = until
        sleepJob = scope.launch {
            while (isActive && System.currentTimeMillis() < until) {
                delay(1_000L)
            }
            _sleepAt.value = 0L
            controller?.pause()
        }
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

    private fun nextFiles(from: Int, count: Int): List<PanFile> {
        val result = mutableListOf<PanFile>()
        for (step in 1..queueFiles.size) {
            if (result.size >= count) break
            queueFiles.getOrNull(from + step)?.let(result::add)
        }
        return result
    }

    /**
     * 上一首/下一首直接在播放器队列内跳转，保证一定有声音；
     * 到达队列末尾时，队列已由播放中的补链逻辑续上。
     */
    private fun step(delta: Int) {
        if (queueFiles.isEmpty()) return
        // 必须用完整目录队列切歌；播放器内部只保留已取链的少量条目，
        // 直接在 mediaItemCount 内取模会让上一曲/下一曲只在已入队的几首里循环。
        val currentId = controller?.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        val from = queueFiles.indexOfFirst { it.fsId == currentId }
        if (from < 0) return
        val target = ((from + delta) % queueFiles.size + queueFiles.size) % queueFiles.size
        startAt(target)
    }

    /** 真正跳到第 index 首：已在播放器队列里就 seek，否则取链后插入并播放。 */
    private fun startAt(index: Int) {
        val file = queueFiles.getOrNull(index) ?: return
        val player = controller ?: return
        if (urls.containsKey(file.fsId)) {
            val at = findIndex(player, file.fsId)
            if (at >= 0) {
                player.seekToDefaultPosition(at)
                player.play()
            } else {
                playInserted(file)
            }
            return
        }
        queueJob?.cancel()
        queueJob = scope.launch {
            if (resolveUrl(file).isBlank()) {
                _state.value = _state.value.copy(error = "该曲目取链失败")
                return@launch
            }
            ensureArtwork(file, urls.getValue(file.fsId))
            playInserted(file)
        }
    }

    private fun findIndex(player: Player, fsId: Long): Int {
        for (i in 0 until player.mediaItemCount) {
            if (player.getMediaItemAt(i).mediaId == fsId.toString()) return i
        }
        return -1
    }

    /** 插入到当前曲目后面并立即播放，同时保证它之前已入队的下一首不被挤乱。 */
    private fun playInserted(file: PanFile) {
        val player = controller ?: return
        if (!urls.containsKey(file.fsId)) return
        var at = findIndex(player, file.fsId)
        if (at < 0) {
            at = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
            player.addMediaItem(at, realItem(file))
            at = findIndex(player, file.fsId)
        }
        if (at >= 0) {
            player.seekToDefaultPosition(at)
            player.play()
        }
    }

    /** 自动续队：把当前曲目在目录里的下一首（或末尾后一首）补到队尾，最多保持 2 首待播。 */
    private fun extendQueue() {
        val player = controller ?: return
        if (queueFiles.isEmpty()) return
        if (player.mediaItemCount > 2) return
        val currentId = player.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        val at = queueFiles.indexOfFirst { it.fsId == currentId }
        if (at < 0) return
        val next = queueFiles.getOrNull(at + 1) ?: return
        if (findIndex(player, next.fsId) >= 0) return
        if (urls.containsKey(next.fsId)) {
            appendIfMissing(next)
            return
        }
        scope.launch {
            if (resolveUrl(next).isNotBlank()) {
                ensureArtwork(next, urls.getValue(next.fsId))
                appendIfMissing(next)
            }
        }
    }

    /** 只在队尾追加，不打断当前播放；已有则跳过。 */
    private fun appendIfMissing(file: PanFile) {
        val player = controller ?: return
        if (!urls.containsKey(file.fsId)) return
        if (findIndex(player, file.fsId) >= 0) return
        player.addMediaItem(realItem(file))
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

    private fun realItem(file: PanFile): MediaItem = MediaItem.Builder()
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

    private fun artworkFile(id: Long): File = com.panclone.app.data.CacheStore.artworkFile(appContext, id)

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
