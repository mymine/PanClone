package com.panclone.app.data

import com.panclone.app.data.model.PanFile
import com.panclone.app.data.net.PanApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 网盘「目录下载」：按广度优先递归遍历远端目录，把每个文件加入下载队列，
 * 本地按远端层级建目录，保持原有结构。
 *
 * 入队是 PENDING 状态，真正并发由 [TransferManager.pumpDownloads] 控制（最多 3 个同时跑）。
 */
class DirectoryDownloader(
    private val api: PanApi,
    private val transfers: TransferManager,
) {
    data class Summary(
        val files: Int,
        val bytes: Long,
        val dirs: Int,
        /** 拉取失败的远端目录（网络/权限），其余部分照常入队 */
        val failedDirs: List<String>,
        /** 因权限失效整棵树都没入队 */
        val authFailed: Boolean = false,
    )

    /**
     * @param root     远端目录条目
     * @param destRoot 该目录在本地对应的根目录（已保证创建）
     * @param onProgress 每发现一批文件回调一次（在 IO 线程）
     */
    suspend fun enqueue(
        root: PanFile,
        destRoot: File,
        onProgress: (files: Int, bytes: Long) -> Unit = { _, _ -> },
    ): Summary = withContext(Dispatchers.IO) {
        var fileCount = 0
        var bytes = 0L
        var dirCount = 0
        val failed = mutableListOf<String>()
        var authFailed = false

        // 队列元素：远端目录条目 → 本地目录
        val pending = ArrayDeque<Pair<PanFile, File>>()
        pending.addLast(root to destRoot)

        while (pending.isNotEmpty()) {
            val (dir, localDir) = pending.removeFirst()
            if (!localDir.exists()) localDir.mkdirs()
            dirCount++

            var page = 1
            while (true) {
                val resp = runCatching { api.list(dir.path, page = page, num = 200) }.getOrNull()
                if (resp == null || resp.errno != 0) {
                    failed += dir.path
                    if (resp != null && api.isAuthError(resp.errno)) authFailed = true
                    break
                }
                val list = resp.list
                for (f in list) {
                    if (f.isDirectory) {
                        pending.addLast(f to File(localDir, safeName(f.name)))
                    } else {
                        if (!localDir.exists()) localDir.mkdirs()
                        val thumb = f.thumbs?.url3?.ifBlank { null }
                            ?: f.thumbs?.url2?.ifBlank { null }
                            ?: f.thumbs?.url1?.ifBlank { null }
                            ?: ""
                        transfers.addDownload(
                            name = safeName(f.name),
                            remotePath = f.path,
                            fsId = f.fsId,
                            size = f.size,
                            localDir = localDir,
                            thumb = thumb,
                            queue = true,
                        )
                        fileCount++
                        bytes += f.size.coerceAtLeast(0)
                        if (fileCount % 20 == 0) onProgress(fileCount, bytes)
                    }
                }
                if (list.size < 200) break
                page++
                // 防御：单目录最多翻 1 万页（200 万文件），避免异常响应导致死循环
                if (page > 10_000) break
            }
        }

        onProgress(fileCount, bytes)
        Summary(fileCount, bytes, dirCount, failed, authFailed)
    }

    /** 文件名里不允许出现路径分隔符和控制字符 */
    private fun safeName(name: String): String {
        val cleaned = name.replace('/', '_').replace('\\', '_').trim()
        return cleaned.ifBlank { "未命名" }
    }
}
