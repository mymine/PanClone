package com.panclone.app.data.net

import android.util.Log
import com.panclone.app.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 下载链路自检：判定"能不能真正下到字节"。
 *
 * 百度网盘 dlink 直链需要 UA + Cookie，且可能 302 到 pcs 节点；
 * 只用 api/download 拿到的 dlink 常常 403，所以这里逐级降级：
 *   1) native 取链（libpansec.so，带完整签名）
 *   2) api/download 的 dlink + 正确 UA/Cookie 直接请求
 * 任一方式拿到 206/200 且有字节即算通。
 */
object DownloadProbe {

    private const val TAG = "PanCloneProbe"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    data class Probe(
        val ok: Boolean,
        val via: String,
        val url: String,
        val code: Int,
        val bytes: Long,
        val detail: String,
    )

    /** 探测单个文件的下载可用性 */
    suspend fun probe(fsId: Long, path: String = ""): Probe = withContext(Dispatchers.IO) {
        val session = App.instance.session
        val cookie = session.cookie
        if (cookie.isBlank()) return@withContext Probe(false, "none", "", 0, 0, "未登录")

        Log.i(TAG, "probe start fsId=$fsId nativeReady=${BaiduPan.isReady}")

        // 1) native 取链（用 fs_id 当 pack 试）
        if (BaiduPan.isReady) {
            val d = BaiduPan.downloadUrl(fsId.toString(), cookie)
            Log.i(TAG, "native pack=$fsId ok=${d.ok} err=${d.error} urlLen=${d.url.length} fid=${d.fid}")
            if (d.ok) {
                val r = headBytes(d.url, cookie)
                Log.i(TAG, "native url http=${r.first} bytes=${r.second}")
                if (r.second > 0) return@withContext Probe(true, "native", d.url, r.first, r.second, "")
            }
        } else {
            Log.w(TAG, "native not ready")
        }

        // 2) web 接口 dlink
        val links = runCatching { App.instance.api.dlink(listOf(fsId)) }.getOrDefault(emptyList())
        Log.i(TAG, "api dlink count=${links.size}")
        for (url in links) {
            val r = headBytes(url, cookie)
            Log.i(TAG, "api dlink http=${r.first} bytes=${r.second}")
            if (r.second > 0) return@withContext Probe(true, "api", url, r.first, r.second, "")
        }

        Probe(false, "none", "", 0, 0, "两种取链方式均未取到可下载地址")
    }

    /** 请求首段字节，返回 (HTTP码, 实收字节数) */
    private fun headBytes(url: String, cookie: String): Pair<Int, Long> = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BaiduPan.downloadUA())
            .header("Cookie", cookie)
            .header("Referer", "https://pan.baidu.com/")
            .header("Range", "bytes=0-65535")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body
            val n = body?.byteStream()?.use { input ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (total < 64L * 1024) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    total += r
                }
                total
            } ?: 0L
            resp.code to n
        }
    }.getOrElse { 0 to 0L }
}
