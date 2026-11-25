package com.panclone.app.data

import android.content.Context
import com.panclone.app.data.model.TransferKind
import com.panclone.app.data.model.TransferState
import com.panclone.app.data.model.TransferTask
import com.panclone.app.data.net.PanApi
import com.panclone.app.data.store.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * 传输任务管理：多线程 Range 分段下载 + 断点续传；上传走 web 三步链（precreate → superfile2 → create）。
 * 任务持久化到 filesDir/transfers.json。
 */
class TransferManager(
    private val context: Context,
    private val api: PanApi,
    private val session: SessionStore,
    private val threads: () -> Int,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _tasks = MutableStateFlow<List<TransferTask>>(emptyList())
    val tasks: StateFlow<List<TransferTask>> = _tasks.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()

    /** 上传完成计数：文件页订阅它，每完成一个上传就刷新当前目录 */
    private val _uploadsChanged = MutableStateFlow(0)
    val uploadsChanged: StateFlow<Int> = _uploadsChanged.asStateFlow()
    private val fsIds = ConcurrentHashMap<String, Long>()
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val storeFile = File(context.filesDir, "transfers.json")

    init {
        runCatching {
            if (storeFile.exists()) {
                val list = json.decodeFromString<List<TransferTask>>(storeFile.readText())
                _tasks.value = list.map {
                    if (it.state == TransferState.RUNNING) it.copy(state = TransferState.PAUSED) else it
                }
            }
        }
    }

    private fun persist() = runCatching { storeFile.writeText(json.encodeToString(_tasks.value)) }.let { }

    private fun update(id: String, block: (TransferTask) -> TransferTask) {
        _tasks.value = _tasks.value.map { if (it.id == id) block(it) else it }
    }

    fun registerFsId(path: String, fsId: Long) { fsIds[path] = fsId }

    fun addDownload(name: String, remotePath: String, fsId: Long, size: Long, localDir: File, thumb: String = ""): TransferTask {
        val dir = if (localDir.exists() || localDir.mkdirs()) localDir else File(context.filesDir, "downloads").apply { mkdirs() }
        val target = uniqueFile(dir, name)
        fsIds[remotePath] = fsId
        val task = TransferTask(
            id = UUID.randomUUID().toString(),
            kind = TransferKind.DOWNLOAD,
            name = name,
            remotePath = remotePath,
            localPath = target.absolutePath,
            size = size,
            thumb = thumb,
        )
        _tasks.value = _tasks.value + task
        persist()
        return task
    }

    fun addUpload(localFile: File, remoteDir: String): TransferTask {
        val remote = if (remoteDir.endsWith("/")) remoteDir else "$remoteDir/"
        val task = TransferTask(
            id = UUID.randomUUID().toString(),
            kind = TransferKind.UPLOAD,
            name = localFile.name,
            remotePath = remote + localFile.name,
            localPath = localFile.absolutePath,
            size = localFile.length(),
        )
        _tasks.value = _tasks.value + task
        persist()
        return task
    }

    fun start(taskId: String) {
        val task = _tasks.value.find { it.id == taskId } ?: return
        if (jobs[taskId]?.isActive == true) return
        update(taskId) { it.copy(state = TransferState.RUNNING, error = "") }
        persist()
        jobs[taskId] = scope.launch {
            try {
                when (task.kind) {
                    TransferKind.DOWNLOAD -> download(taskId, task)
                    TransferKind.UPLOAD -> upload(taskId, task)
                }
                if (task.kind == TransferKind.UPLOAD) _uploadsChanged.value += 1
                update(taskId) { it.copy(state = TransferState.DONE) }
            } catch (e: Exception) {
                update(taskId) {
                    if (it.state == TransferState.PAUSED) it else it.copy(state = TransferState.FAILED, error = e.message ?: "失败")
                }
            }
            persist()
        }
    }

    fun pause(taskId: String) {
        update(taskId) { it.copy(state = TransferState.PAUSED) }
        jobs.remove(taskId)?.cancel()
        persist()
    }

    fun resume(taskId: String) = start(taskId)

    fun remove(taskId: String) {
        jobs.remove(taskId)?.cancel()
        _tasks.value = _tasks.value.filterNot { it.id == taskId }
        persist()
    }

    fun clearFinished() {
        _tasks.value = _tasks.value.filterNot { it.state == TransferState.DONE || it.state == TransferState.FAILED }
        persist()
    }

    /**
     * 下载调度（网页版抓包结论）：
     *  - <295MB：PCS locatedownload（预览通道）+ 分块并发（大跨度 Range 会被 CDN 403，256KB/块）
     *  - ≥295MB：官方预览通道限 300MB，走网页版 /api/download 通道（sign=base64(rc4(sign3,sign1))），单连接流式
     * 块失败两段重试（等 900ms → 刷新直链）；失败任务置 FAILED，不崩 App；断点续传。
     */
    private suspend fun download(taskId: String, task: TransferTask) {
        val total = task.size.coerceAtLeast(1)
        val target = File(task.localPath)
        val part = File(task.localPath + ".part")

        var startPos = task.done.coerceIn(0L, total)
        if (startPos <= 0L || !part.exists()) {
            startPos = 0
            part.delete()
        }
        RandomAccessFile(part, "rw").use { it.setLength(total) }
        update(taskId) { it.copy(done = startPos) }

        val fsId = fsIds[task.remotePath] ?: 0L
        val useDirect = task.size >= 295L * 1024 * 1024 && fsId > 0

        val url = if (useDirect) {
            val u = api.dlinkWeb(fsId)
            if (u.isBlank()) throw IllegalStateException("获取直链失败（大文件通道），可能登录已失效")
            u
        } else {
            val u = api.locatedownload(task.remotePath)
            if (u.isBlank()) throw IllegalStateException("获取直链失败，可能登录已失效")
            u
        }

        if (useDirect) {
            downloadDirect(taskId, task, url, part, startPos, total)
        } else {
            downloadChunked(taskId, task, url, part, startPos, total)
        }

        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        update(taskId) { it.copy(done = total) }
        persist()
    }

    /** ≥295MB：网页版 dlink 单连接流式下载（206 支持断点续传；200 则从头） */
    private suspend fun downloadDirect(taskId: String, task: TransferTask, url: String, part: File, startPos: Long, total: Long) {
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", PanApi.UA_WEB)
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=$startPos-")
                .build()
            api.downloadClient.newCall(req).execute().use { resp ->
                if (resp.code == 416) return@withContext
                if (!resp.isSuccessful) throw IllegalStateException("下载失败（HTTP ${resp.code}），链接可能过期，请暂停后重试")
                val input = resp.body?.byteStream() ?: throw IllegalStateException("空响应")
                var pos = if (resp.code == 206) startPos else 0L
                RandomAccessFile(part, "rw").use { out ->
                    out.seek(pos)
                    val buf = ByteArray(256 * 1024)
                    var lastPersist = 0L
                    while (pos < total) {
                        val want = minOf(buf.size.toLong(), total - pos).toInt()
                        val n = input.read(buf, 0, want)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        pos += n
                        update(taskId) { it.copy(done = pos) }
                        val now = System.currentTimeMillis()
                        if (now - lastPersist > 1000) { persist(); lastPersist = now }
                    }
                    if (pos < total) throw IllegalStateException("下载中断（${formatBytes(pos)}/${formatBytes(total)}），请暂停后重试")
                }
            }
        }
    }

    private fun formatBytes(b: Long): String = when {
        b >= 1L shl 30 -> String.format("%.1fGB", b.toDouble() / (1L shl 30))
        b >= 1L shl 20 -> String.format("%.1fMB", b.toDouble() / (1L shl 20))
        b >= 1L shl 10 -> String.format("%.0fKB", b.toDouble() / (1L shl 10))
        else -> "${b}B"
    }

    /** <295MB：分块并发（窗口=线程数，块大小随并发自适应，限制在途内存） */
    private suspend fun downloadChunked(taskId: String, task: TransferTask, url0: String, part: File, startPos: Long, total: Long) {
        val urlRef = java.util.concurrent.atomic.AtomicReference(url0)
        val threads = threads().coerceIn(1, 1280)
        val chunk = when {
            threads <= 64 -> 256L * 1024
            threads <= 256 -> 128L * 1024
            threads <= 512 -> 64L * 1024
            else -> 32L * 1024
        }
        val counter = AtomicLong(startPos)

        suspend fun fetch(off: Long, span: Long, u: String): ChunkRes = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(u)
                    .header("User-Agent", PanApi.UA_PCS)
                    .header("Accept-Encoding", "identity")
                    .header("Range", "bytes=$off-${off + span - 1}")
                    .build()
                api.downloadClient.newCall(req).execute().use { resp ->
                    if (resp.code == 416) return@withContext ChunkRes(off, ByteArray(0), null)
                    if (!resp.isSuccessful) return@withContext ChunkRes(off, null, "HTTP ${resp.code}")
                    val buf = ByteArray(span.toInt())
                    var got = 0
                    resp.body?.byteStream()?.use { ins ->
                        while (got < span) {
                            val n = ins.read(buf, got, (span - got).toInt())
                            if (n <= 0) break
                            got += n
                        }
                    }
                    if (got < span) ChunkRes(off, null, "连接提前结束")
                    else ChunkRes(off, buf.copyOf(got), null)
                }
            }.getOrElse { ChunkRes(off, null, it.message ?: "网络错误") }
        }

        coroutineScope {
            // 生产者：持续把块任务丢进窗口队列（容量=并发数）
            val queue = Channel<Deferred<ChunkRes>>(capacity = threads)
            launch {
                var next = startPos
                try {
                    while (next < total) {
                        val off = next
                        val span = minOf(chunk, total - off)
                        next += span
                        val u = urlRef.get()
                        queue.send(async { fetch(off, span, u) })
                    }
                } finally {
                    queue.close()
                }
            }
            // 消费者：按序写盘，断点即当前写盘位置
            RandomAccessFile(part, "rw").use { out ->
                var lastPersist = 0L
                for (deferred in queue) {
                    var res = runCatching { deferred.await() }
                        .getOrElse { ChunkRes(-1L, null, "取块失败") }
                    if (res.data == null && res.off >= 0) {
                        val span = minOf(chunk, total - res.off)
                        delay(900)
                        res = fetch(res.off, span, urlRef.get())
                        if (res.data == null) {
                            val fresh = api.locatedownload(task.remotePath)
                            if (fresh.isNotBlank()) urlRef.set(fresh)
                            res = fetch(res.off, span, urlRef.get())
                        }
                    }
                    if (res.data == null || res.off < 0) {
                        throw IllegalStateException("下载失败（${res.err ?: "未知"}），请暂停后重试以重新取链")
                    }
                    out.seek(res.off)
                    out.write(res.data)
                    val doneNow = counter.addAndGet(res.data.size.toLong())
                    update(taskId) { it.copy(done = doneNow) }
                    val now = System.currentTimeMillis()
                    if (now - lastPersist > 1000) {
                        persist()
                        lastPersist = now
                    }
                }
            }
        }
    }

    private class ChunkRes(val off: Long, val data: ByteArray?, val err: String?)

    private class ChunkRes(val off: Long, val data: ByteArray?, val err: String?)

    /** 上传：web 三步链 precreate → superfile2 → create（4MB/片，支持秒传） */
    private suspend fun upload(taskId: String, task: TransferTask) {
        val local = File(task.localPath)
        if (!local.exists()) throw IllegalStateException("本地文件不存在")
        api.uploadFile(task.remotePath, local) { n ->
            update(taskId) { it.copy(done = n) }
        }
        update(taskId) { it.copy(done = local.length()) }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (f.exists()) {
            f = File(dir, if (ext.isEmpty()) "$base($i)" else "$base($i).$ext")
            i++
        }
        return f
    }
}
