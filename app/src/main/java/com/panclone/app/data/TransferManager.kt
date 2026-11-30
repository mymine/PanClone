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

    /** 目录下载时最多同时进行的下载任务数（单任务内部还有自己的分块并发）。 */
    private val maxConcurrentDownloads = 3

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

    /**
     * @param queue 目录下载批量入队：先置 PENDING，由 [pumpDownloads] 按并发上限逐个启动，
     *              避免整目录上千个文件同时开下载把带宽和线程池挤爆。
     */
    fun addDownload(
        name: String,
        remotePath: String,
        fsId: Long,
        size: Long,
        localDir: File,
        thumb: String = "",
        queue: Boolean = false,
    ): TransferTask {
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
        if (queue) pumpDownloads()
        return task
    }

    /** 目录下载的并发闸门：同时只跑 [maxConcurrentDownloads] 个下载任务，完成一个补一个。 */
    private fun pumpDownloads() {
        var running = _tasks.value.count {
            it.kind == TransferKind.DOWNLOAD && it.state == TransferState.RUNNING
        }
        if (running >= maxConcurrentDownloads) return
        _tasks.value
            .filter { it.kind == TransferKind.DOWNLOAD && it.state == TransferState.PENDING }
            .forEach { t ->
                if (running >= maxConcurrentDownloads) return@forEach
                start(t.id)
                running++
            }
    }

    fun addDirectDownload(
        name: String,
        url: String,
        size: Long,
        localDir: File,
        thumb: String = "",
        cookies: String = "",
        queue: Boolean = false,
    ): TransferTask {
        val dir = if (localDir.exists() || localDir.mkdirs()) localDir
        else File(context.filesDir, "downloads").apply { mkdirs() }
        val task = TransferTask(
            id = UUID.randomUUID().toString(),
            kind = TransferKind.DOWNLOAD,
            name = name,
            remotePath = "share://$name",
            localPath = uniqueFile(dir, name).absolutePath,
            size = size,
            thumb = thumb,
            directUrl = url,
            cookies = cookies,
        )
        _tasks.value = _tasks.value + task
        persist()
        if (queue) pumpDownloads()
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

    /** 第三方分享上传：只记录 URI，上传时原位读取。 */
    fun addUploadUri(uri: android.net.Uri, name: String, size: Long, remoteDir: String): TransferTask {
        val remote = if (remoteDir.endsWith("/")) remoteDir else "$remoteDir/"
        val task = TransferTask(
            id = UUID.randomUUID().toString(),
            kind = TransferKind.UPLOAD,
            name = name,
            remotePath = remote + name,
            localPath = "",
            size = size,
            sourceUri = uri.toString(),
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
                update(taskId) { it.copy(state = TransferState.DONE, doneAt = System.currentTimeMillis() / 1000) }
            } catch (e: Exception) {
                update(taskId) {
                    if (it.state == TransferState.PAUSED) it else it.copy(state = TransferState.FAILED, error = e.message ?: "失败")
                }
            }
            persist()
            // 队列里还有等待的下载：任一任务让出并发位就补一个
            if (task.kind == TransferKind.DOWNLOAD) pumpDownloads()
        }
    }

    fun pause(taskId: String) {
        update(taskId) { it.copy(state = TransferState.PAUSED) }
        jobs.remove(taskId)?.cancel()
        persist()
        pumpDownloads()
    }

    fun resume(taskId: String) = start(taskId)

    fun remove(taskId: String) {
        jobs.remove(taskId)?.cancel()
        _tasks.value = _tasks.value.filterNot { it.id == taskId }
        persist()
        pumpDownloads()
    }

    /**
     * 批量删除任务（传输页长按多选）。
     *
     * @param deleteLocal 是否同时删除本地已下载的文件（仅 DOWNLOAD 任务；上传任务的 localPath
     *                    是用户原始文件，永不在这个入口删除）。
     * 未完成的下载分片 `.part` 无论是否勾选都会清理，避免残留占用空间。
     */
    fun removeMany(ids: Collection<String>, deleteLocal: Boolean = false) {
        if (ids.isEmpty()) return
        val idSet = ids.toSet()
        val removed = _tasks.value.filter { it.id in idSet }
        idSet.forEach { jobs.remove(it)?.cancel() }
        _tasks.value = _tasks.value.filterNot { it.id in idSet }
        persist()
        pumpDownloads()

        val downloads = removed.filter { it.kind == TransferKind.DOWNLOAD && it.localPath.isNotBlank() }
        if (deleteLocal) {
            downloads.forEach { t ->
                runCatching { File(t.localPath).delete() }
            }
        }
        // 取消的协程可能还在写分片，稍等再清理
        if (downloads.isNotEmpty()) {
            scope.launch {
                delay(500)
                downloads.forEach { t ->
                    runCatching { File(t.localPath + ".part").delete() }
                }
            }
        }
    }

    /**
     * 清空已完成 / 失败的任务。
     * @param deleteLocal 是否同时删除本地已下载的文件（仅 DOWNLOAD）；.part 分片始终清理。
     */
    fun clearFinished(deleteLocal: Boolean = false) {
        val finished = _tasks.value.filter {
            it.state == TransferState.DONE || it.state == TransferState.FAILED
        }
        val downloads = finished.filter { it.kind == TransferKind.DOWNLOAD && it.localPath.isNotBlank() }
        _tasks.value = _tasks.value.filterNot {
            it.state == TransferState.DONE || it.state == TransferState.FAILED
        }
        persist()
        if (deleteLocal) {
            downloads.filter { it.state == TransferState.DONE }.forEach { t ->
                runCatching { File(t.localPath).delete() }
            }
        }
        if (downloads.isNotEmpty()) {
            scope.launch {
                delay(500)
                downloads.forEach { t -> runCatching { File(t.localPath + ".part").delete() } }
            }
        }
        pumpDownloads()
    }

    /**
     * 下载：PCS locatedownload 取直链（实测任意大小文件可用）+ 分块并发
     * （256KB/块，官方同款；大跨度 Range 会被 CDN 403）。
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

        // locatedownload 实测对任意大小文件均可用（3.4GB 验证通过，Range 任意位置 206），
        // 官方「300MB 以内」只是网页 UI 提示，接口不受限；/api/download 的 dlink 有服务端缓存过期坑，弃用。
        val url = task.directUrl.ifBlank { api.locatedownload(task.remotePath) }
        if (url.isBlank()) throw IllegalStateException("获取直链失败，可能登录已失效")
        downloadChunked(taskId, task, url, part, startPos, total)

        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        update(taskId) { it.copy(done = total) }
        persist()
    }

    /** <295MB：分块并发（窗口=线程数，块大小随并发自适应，限制在途内存） */
    private suspend fun downloadChunked(taskId: String, task: TransferTask, url0: String, part: File, startPos: Long, total: Long) {
        val urlRef = java.util.concurrent.atomic.AtomicReference(url0)
        val threads = threads().coerceIn(1, 1280)
        // 大文件（≥64MB）实测：CDN 对多线程限流极严（>8 并发主动断连 IncompleteRead），
        // 强行高并发会全块失败；降级到 PanNative 验证过的安全参数（窗口 8 × 256KB）。
        // 小文件不限流，用户设置的高并发正常生效。
        val large = total >= 64L * 1024 * 1024
        val threads2 = if (large) minOf(threads, 8) else threads
        val chunk = when {
            large -> 256L * 1024
            threads2 <= 64 -> 256L * 1024
            threads2 <= 256 -> 128L * 1024
            threads2 <= 512 -> 64L * 1024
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
                    .apply { if (task.cookies.isNotBlank()) header("Cookie", task.cookies) }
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
            val queue = Channel<Deferred<ChunkRes>>(capacity = threads2)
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
                            val fresh = if (task.directUrl.isBlank()) api.locatedownload(task.remotePath) else ""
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

    /** 上传：web 三步链 precreate → superfile2 → create（4MB/片，支持秒传） */
    private suspend fun upload(taskId: String, task: TransferTask) {
        if (task.sourceUri.isNotBlank()) {
            // 第三方分享：原位读取 URI，不复制到缓存。
            val uri = android.net.Uri.parse(task.sourceUri)
            api.uploadStream(task.remotePath, task.size, {
                context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("无法读取所选文件")
            }) { n -> update(taskId) { it.copy(done = n) } }
            update(taskId) { it.copy(done = task.size) }
            return
        }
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
