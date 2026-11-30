package com.panclone.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.Charset
import java.util.zip.Inflater

/**
 * 远端 ZIP 读取器：不下载整个压缩包，靠 HTTP Range 分片读取
 * 文件尾的 EOCD → 中央目录 → 单个条目的本地头与数据，实现「压缩包预览 + 解压单个文件」。
 *
 * 只支持 ZIP（含 ZIP64）与 stored/deflate 两种压缩方法；ZipCrypto 加密条目会标记为不支持。
 */
class ZipRemote(
    private val client: OkHttpClient,
    private val url: String,
    sizeHint: Long,
    private val headers: Map<String, String> = emptyMap(),
) {
    data class Entry(
        val name: String,
        val method: Int,
        val flags: Int,
        val crc: Long,
        val compSize: Long,
        val size: Long,
        val localOffset: Long,
    ) {
        val isDir: Boolean get() = name.endsWith("/")
        val encrypted: Boolean get() = flags and 0x1 != 0
        val supported: Boolean get() = !isDir && !encrypted && (method == 0 || method == 8)
    }

    var fileSize: Long = sizeHint
        private set

    private val gbk: Charset = runCatching { Charset.forName("GBK") }.getOrDefault(Charsets.UTF_8)

    /** 读一段字节（Range 闭区间）。服务端忽略 Range 且文件很大时直接报错，避免整包下载。 */
    private fun readRange(start: Long, endInclusive: Long): ByteArray {
        val req = Request.Builder()
            .url(url)
            .header("Range", "bytes=$start-$endInclusive")
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 206) {
                return resp.body?.bytes() ?: throw IOException("空响应")
            }
            if (resp.code == 200) {
                if (fileSize > 8L * 1024 * 1024) {
                    throw IOException("服务器不支持分片读取，无法预览大压缩包")
                }
                val all = resp.body?.bytes() ?: throw IOException("空响应")
                fileSize = all.size.toLong()
                val from = start.toInt().coerceIn(0, all.size)
                val to = (endInclusive + 1).toInt().coerceIn(from, all.size)
                return all.copyOfRange(from, to)
            }
            throw IOException("读取失败 HTTP ${resp.code}")
        }
    }

    private suspend fun resolveSize() {
        if (fileSize > 0) return
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-0")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val cr = resp.header("Content-Range").orEmpty()
                fileSize = cr.substringAfterLast('/', "0").toLongOrNull()
                    ?: resp.body?.contentLength() ?: 0
            }
        }
    }

    private fun u16(b: ByteArray, o: Int): Int = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun u32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFF) or ((b[o + 1].toLong() and 0xFF) shl 8) or
            ((b[o + 2].toLong() and 0xFF) shl 16) or ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun u64(b: ByteArray, o: Int): Long {
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or (b[o + i].toLong() and 0xFF)
        return v
    }

    private fun i32(b: ByteArray, o: Int): Int = u32(b, o).toInt()

    /** 读中央目录，返回全部条目。 */
    suspend fun entries(): List<Entry> = withContext(Dispatchers.IO) {
        resolveSize()
        if (fileSize <= 0) throw IOException("无法获取文件大小")

        val tailLen = minOf(fileSize, 65557L).toInt()
        val tail = readRange(fileSize - tailLen, fileSize - 1)

        var eocd = -1
        var i = tail.size - 22
        while (i >= 0) {
            if (i32(tail, i) == 0x06054b50) {
                val commentLen = u16(tail, i + 20)
                if (i + 22 + commentLen <= tail.size) { eocd = i; break }
            }
            i--
        }
        if (eocd < 0) throw IOException("不是有效的 ZIP 文件（找不到 EOCD）")

        var totalEntries = u16(tail, eocd + 10)
        var cdSize = u32(tail, eocd + 12)
        var cdOffset = u32(tail, eocd + 16)

        // ZIP64：EOCD 里的值被置为 0xFFFF / 0xFFFFFFFF 时，去读 ZIP64 记录
        if (totalEntries == 0xFFFF || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL) {
            val locatorPos = eocd - 20
            if (locatorPos >= 0 && i32(tail, locatorPos) == 0x07064b50) {
                val z64Offset = u64(tail, locatorPos + 8)
                val rec = readRange(z64Offset, z64Offset + 55)
                if (i32(rec, 0) == 0x06064b50) {
                    totalEntries = u64(rec, 32).toInt()
                    cdSize = u64(rec, 40)
                    cdOffset = u64(rec, 48)
                }
            }
        }
        if (cdSize <= 0 || cdOffset <= 0) throw IOException("空的中央目录")
        if (cdSize > 64L * 1024 * 1024) throw IOException("条目过多，暂不支持预览")

        val cd = readRange(cdOffset, cdOffset + cdSize - 1)
        val out = ArrayList<Entry>(totalEntries.coerceIn(0, 100000))
        var p = 0
        while (p + 46 <= cd.size) {
            if (i32(cd, p) != 0x02014b50) break
            val flags = u16(cd, p + 8)
            val method = u16(cd, p + 10)
            val crc = u32(cd, p + 16)
            var compSize = u32(cd, p + 20)
            var uncompSize = u32(cd, p + 24)
            val nameLen = u16(cd, p + 28)
            val extraLen = u16(cd, p + 30)
            val commentLen = u16(cd, p + 32)
            var localOffset = u32(cd, p + 42)
            val nameStart = p + 46
            val nameEnd = nameStart + nameLen
            if (nameEnd > cd.size) break

            // ZIP64 扩展字段：按出现顺序替换被置为 0xFFFFFFFF 的值
            var ep = nameEnd
            val extraEnd = nameEnd + extraLen
            while (ep + 4 <= extraEnd && ep + 4 <= cd.size) {
                val id = u16(cd, ep)
                val sz = u16(cd, ep + 2)
                var dp = ep + 4
                if (id == 0x0001) {
                    if (uncompSize == 0xFFFFFFFFL && dp + 8 <= cd.size) { uncompSize = u64(cd, dp); dp += 8 }
                    if (compSize == 0xFFFFFFFFL && dp + 8 <= cd.size) { compSize = u64(cd, dp); dp += 8 }
                    if (localOffset == 0xFFFFFFFFL && dp + 8 <= cd.size) { localOffset = u64(cd, dp); dp += 8 }
                }
                ep += 4 + sz
            }

            val nameBytes = cd.copyOfRange(nameStart, nameEnd)
            val name = if (flags and 0x800 != 0) String(nameBytes, Charsets.UTF_8)
            else runCatching { String(nameBytes, gbk) }.getOrDefault(String(nameBytes, Charsets.UTF_8))

            out += Entry(
                name = name,
                method = method,
                flags = flags,
                crc = crc,
                compSize = compSize,
                size = uncompSize,
                localOffset = localOffset,
            )
            p = nameEnd + extraLen + commentLen
        }
        out
    }

    /**
     * 解压单个条目到 target。分片读取 + 逐块 inflate，进度回调已写字节数。
     * 返回是否成功；失败抛 IOException 由调用方提示。
     */
    suspend fun extract(entry: Entry, target: File, onProgress: (Long) -> Unit = {}): Unit =
        withContext(Dispatchers.IO) {
            if (entry.isDir) throw IOException("这是文件夹")
            if (entry.encrypted) throw IOException("压缩包内该文件已加密，暂不支持")
            if (entry.method != 0 && entry.method != 8) throw IOException("不支持的压缩方式 ${entry.method}")

            // 本地头：30 字节 + 文件名 + 扩展字段，之后才是数据
            val lh = readRange(entry.localOffset, entry.localOffset + 29)
            if (i32(lh, 0) != 0x04034b50) throw IOException("本地头损坏")
            val nameLen = u16(lh, 26)
            val extraLen = u16(lh, 28)
            var pos = entry.localOffset + 30 + nameLen + extraLen

            target.parentFile?.mkdirs()
            val tmp = File(target.absolutePath + ".part")
            val chunk = 4L * 1024 * 1024
            var remaining = entry.compSize
            var written = 0L

            FileOutputStream(tmp).use { out ->
                val inf = Inflater(true)
                try {
                    val buf = ByteArray(256 * 1024)
                    while (remaining > 0) {
                        val n = minOf(chunk, remaining)
                        val data = readRange(pos, pos + n - 1)
                        pos += n
                        remaining -= n
                        if (entry.method == 0) {
                            out.write(data)
                            written += data.size.toLong()
                            onProgress(written)
                        } else {
                            inf.setInput(data)
                            while (!inf.needsInput()) {
                                val k = inf.inflate(buf)
                                if (k <= 0) break
                                out.write(buf, 0, k)
                                written += k.toLong()
                            }
                            onProgress(written)
                            if (inf.finished()) break
                        }
                    }
                } finally {
                    inf.end()
                }
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) throw IOException("写入本地文件失败")
            }
        }
    /** 关闭时无事可做，占位保持 API 对称。 */
    fun close() = Unit
}
