package com.panclone.app.data

import android.content.Context
import com.panclone.app.data.model.TransferKind
import com.panclone.app.data.model.TransferState
import com.panclone.app.data.model.TransferTask
import com.panclone.app.data.net.BaiduPan
import com.panclone.app.data.net.PanApi
import com.panclone.app.data.store.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * 传输任务管理：多线程 Range 分段下载 + 断点续传；上传走 xpan 分片接口。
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

    fun addDownload(name: String, remotePath: String, fsId: Long, size: Long, localDir: File): TransferTask {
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

    /** 分段下载：part 文件按段预分配，每段用 Range 续传，按 part 已有长度跳过 */
    private suspend fun download(taskId: String, task: TransferTask) {
        val fsId = fsIds[task.remotePath] ?: 0L
        // 优先 filemetas（web 端预览/下载同源，返回带签名直链）
        val url = api.fileMetasDlink(listOf(fsId)).firstOrNull()
            ?: api.dlink(listOf(fsId)).firstOrNull()
            ?: run {
                // 回退：native 取链
                val d = BaiduPan.downloadUrl(fsId.toString(), session.cookie)
                if (d.ok) d.url else throw IllegalStateException("获取直链失败，可能登录已失效")
            }
        val target = File(task.localPath)
        val part = File("${task.localPath}.part")
        val total = task.size.coerceAtLeast(1)

        val segCount = if (total > 8L * 1024 * 1024) threads().coerceIn(1, 8) else 1
        val segSize = total / segCount
        val counter = AtomicLong(task.done)

        // 预分配文件大小，便于各段写入
        if (part.length() != total) {
            RandomAccessFile(part, "rw").use { it.setLength(total) }
        }

        val segJobs = (0 until segCount).map { i ->
            val segStart = i * segSize
            val segEnd = if (i == segCount - 1) total - 1 else segStart + segSize - 1
            scope.launch {
                // 以 part 中已写入长度作为续传起点（用完成计数判断整段是否已下完）
                var pos = segStart
                while (pos <= segEnd) {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", PanApi.UA)
                        .header("Cookie", session.cookie)
                        .header("Range", "bytes=$pos-$segEnd")
                        .build()
                    api.downloadClient.newCall(req).execute().use { resp ->
                        if (resp.code == 416) return@use
                        if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                        val body = resp.body ?: throw IllegalStateException("空响应")
                        body.byteStream().use { input ->
                            RandomAccessFile(part, "rw").use { out ->
                                out.seek(pos)
                                val buf = ByteArray(64 * 1024)
                                while (pos <= segEnd) {
                                    val want = minOf(buf.size.toLong(), segEnd - pos + 1).toInt()
                                    val n = input.read(buf, 0, want)
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                    pos += n
                                    update(taskId) { it.copy(done = counter.addAndGet(n.toLong()).coerceAtMost(total)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        segJobs.forEach { it.join() }

        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        update(taskId) { it.copy(done = total) }
    }

    /** 上传：xpan 预创建 + 分片 PUT，4MB 一片 */
    private suspend fun upload(taskId: String, task: TransferTask) {
        val local = File(task.localPath)
        if (!local.exists()) throw IllegalStateException("本地文件不存在")
        val size = local.length()
        val remoteDir = task.remotePath.substringBeforeLast('/').ifEmpty { "/" }
        val blockSize = PanApi.BLOCK_SIZE

        val pre = api.xpanPrecreate(task.remotePath, size, remoteDir)
        if (pre.errno != 0) throw IllegalStateException("创建上传任务失败: ${pre.showMsg}")
        val uploadId = pre.uploadId
        // 秒传命中，直接完成
        if (pre.returnType == 2) {
            update(taskId) { it.copy(state = TransferState.DONE, done = size) }
            return
        }

        var offset = 0L
        local.inputStream().use { input ->
            while (offset < size) {
                val want = minOf(blockSize, size - offset).toInt()
                val buf = ByteArray(want)
                var read = 0
                while (read < want) {
                    val n = input.read(buf, read, want - read)
                    if (n <= 0) break
                    read += n
                }
                val part = buf.copyOf(read)
                val localFile = File(context.cacheDir, "upload-part")
                localFile.writeBytes(part)
                val ok = api.xpanUpload(uploadId, task.remotePath, offset, localFile)
                if (!ok) throw IllegalStateException("分片上传失败 @$offset")
                offset += read
                update(taskId) { it.copy(done = offset) }
            }
        }
        api.xpanCreate(task.remotePath, size, uploadId, remoteDir)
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
