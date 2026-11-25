package com.panclone.app.data.net

import com.panclone.app.data.model.DlinkResponse
import com.panclone.app.data.model.FileListResponse
import com.panclone.app.data.model.QuotaResponse
import com.panclone.app.data.model.ShareResponse
import com.panclone.app.data.model.SimpleResponse
import com.panclone.app.data.model.UserInfoResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import java.util.concurrent.TimeUnit

/**
 * 百度网盘 web 接口客户端，基于 BDUSS Cookie 鉴权。
 * 接口路径与参数与开源社区长期验证的实现一致；errno 语义：
 * 0 成功 / -6 未登录或 cookie 失效 / -9 路径不存在 / 2 参数错误。
 */
class PanApi(private val cookieProvider: () -> String) {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val downloadClient: OkHttpClient = client.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    companion object {
        const val UA =
            "netdisk;P2SP;3.0.0;android-android;12;JSbridge4.4.0;jointBridge;1.1.0;"
        const val BLOCK_SIZE = 4L * 1024 * 1024
        private const val BASE = "https://pan.baidu.com"
    }

    private fun authHeader(): String = cookieProvider()

    private suspend fun get(url: String, params: Map<String, String> = emptyMap()): String =
        withContext(Dispatchers.IO) {
            val builder = url.toHttpUrl().newBuilder()
            params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
            val req = Request.Builder()
                .url(builder.build())
                .header("User-Agent", UA)
                .header("Cookie", authHeader())
                .header("Referer", "$BASE/disk/home")
                .get()
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    resp.body?.string().orEmpty()
                }
            }.getOrDefault("")
        }

    private suspend fun post(url: String, params: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder().apply {
                params.forEach { (k, v) -> add(k, v) }
            }.build()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Cookie", authHeader())
                .header("Referer", "$BASE/disk/home")
                .post(body)
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    resp.body?.string().orEmpty()
                }
            }.getOrDefault("")
        }

    private inline fun <reified T> parse(text: String): T? =
        runCatching { json.decodeFromString<T>(text) }.getOrNull()

    /** 是否登录态失效 */
    fun isAuthError(errno: Int) = errno == -6 || errno == 111

    suspend fun list(dir: String, page: Int = 1, num: Int = 100, order: String = "name", desc: Int = 0): FileListResponse {
        val text = get(
            "$BASE/api/list",
            mapOf(
                "dir" to dir,
                "order" to order,
                "desc" to desc.toString(),
                "page" to page.toString(),
                "num" to num.toString(),
                "showempty" to "0",
                "web" to "1",
                "clienttype" to "0",
                "channel" to "chunlei",
                "app_id" to "250528",
            ),
        )
        return parse<FileListResponse>(text) ?: FileListResponse(errno = -1, showMsg = "响应解析失败")
    }

    suspend fun quota(): QuotaResponse {
        val text = get(
            "$BASE/api/quota",
            mapOf("checkfree" to "1", "checkexpire" to "1", "clienttype" to "0", "app_id" to "250528"),
        )
        return parse<QuotaResponse>(text) ?: QuotaResponse(errno = -1, showMsg = "响应解析失败")
    }

    suspend fun userInfo(): UserInfoResponse {
        val text = get(
            "$BASE/api/user/getinfo",
            mapOf("clienttype" to "0", "app_id" to "250528", "web" to "1"),
        )
        return parse<UserInfoResponse>(text) ?: UserInfoResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 创建文件夹 */
    suspend fun createFolder(path: String, name: String): SimpleResponse {
        val text = post(
            "$BASE/api/create",
            mapOf("path" to path, "isdir" to "1", "block_list" to "[]", "name" to name, "clienttype" to "0", "app_id" to "250528"),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 重命名/移动/复制。opera: rename/move/copy；filelist 是 JSON 数组 */
    suspend fun fileManager(opera: String, filelistJson: String, async: Int = 0): SimpleResponse {
        val text = post(
            "$BASE/api/filemanager",
            mapOf(
                "opera" to opera,
                "async" to async.toString(),
                "filelist" to filelistJson,
                "clienttype" to "0",
                "app_id" to "250528",
            ),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 删除（支持批量），async=1 异步删除 */
    suspend fun delete(paths: List<String>): SimpleResponse {
        val listJson = paths.joinToString(",", "[", "]") { "\"${it.escapeJson()}\"" }
        val text = post(
            "$BASE/api/filemanager",
            mapOf("opera" to "delete", "async" to "1", "filelist" to listJson, "clienttype" to "0", "app_id" to "250528"),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 搜索：key 为空时按文件名，dir 限当前目录 */
    suspend fun search(key: String, dir: String = "/"): FileListResponse {
        val text = get(
            "$BASE/api/search",
            mapOf(
                "key" to key,
                "dir" to dir,
                "recursion" to "1",
                "page" to "1",
                "num" to "100",
                "clienttype" to "0",
                "app_id" to "250528",
                "web" to "1",
            ),
        )
        return parse<FileListResponse>(text) ?: FileListResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 获取下载直链（有时效） */
    suspend fun dlink(fsIds: List<Long>): List<String> {
        val ids = fsIds.joinToString(",")
        val text = get(
            "$BASE/api/download",
            mapOf(
                "sign" to "0",
                "timestamp" to (System.currentTimeMillis() / 1000).toString(),
                "fidlist" to "[$ids]",
                "type" to "dlink",
                "channel" to "chunlei",
                "web" to "1",
                "clienttype" to "0",
                "app_id" to "250528",
            ),
        )
        val resp = parse<DlinkResponse>(text)
        return resp?.dlink?.map { it.dlink } ?: emptyList()
    }

    /** 创建分享链接 */
    suspend fun createShare(paths: List<String>, period: Int = 0, pwd: String = ""): ShareResponse {
        val listJson = paths.joinToString(",", "[", "]") { "\"${it.escapeJson()}\"" }
        val text = post(
            "$BASE/api/share/set",
            mapOf(
                "period" to period.toString(),
                "pwd" to pwd,
                "eflag_disable" to "true",
                "channel_list" to "[]",
                "schannel" to "4",
                "clienttype" to "0",
                "app_id" to "250528",
                "fid_list" to listJson,
            ),
        )
        return parse<ShareResponse>(text) ?: ShareResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 取消分享 */
    suspend fun cancelShare(shareIds: List<Long>): SimpleResponse {
        val text = post(
            "$BASE/api/share/cancel",
            mapOf("shareid_list" to shareIds.joinToString(",", "[", "]"), "clienttype" to "0", "app_id" to "250528"),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "响应解析失败")
    }

    private fun String.escapeJson(): String =
        replace("\\", "\\\\").replace("\"", "\\\"")

    // ---------- 上传（xpan 分片） ----------

    suspend fun xpanPrecreate(
        targetPath: String,
        size: Long,
        parentDir: String,
    ): PrecreateResponse {
        val blockList = """[${(0 until ((size + BLOCK_SIZE - 1) / BLOCK_SIZE)).joinToString(",") { "\"0\"" }}]"""
        val text = post(
            "$BASE/rest/2.0/xpan/file?method=precreate",
            mapOf(
                "path" to targetPath,
                "size" to size.toString(),
                "isdir" to "0",
                "autoinit" to "1",
                "block_list" to blockList,
                "rtype" to "3",
            ),
        )
        return parse<PrecreateResponse>(text) ?: PrecreateResponse(errno = -1, showMsg = "预创建响应解析失败")
    }

    /** 上传单分片，成功返回 true */
    suspend fun xpanUpload(uploadId: String, targetPath: String, offset: Long, part: java.io.File): Boolean =
        withContext(Dispatchers.IO) {
            val body = okhttp3.MultipartBody.Builder()
                .setType(okhttp3.MultipartBody.FORM)
                .addFormDataPart("partseq", (offset / BLOCK_SIZE).toString())
                .addFormDataPart(
                    "file",
                    "blob",
                    part.asRequestBody("application/octet-stream".toMediaType()),
                )
                .build()
            val url = "$BASE/rest/2.0/xpan/file?method=upload&type=tmpfile&path=${java.net.URLEncoder.encode(targetPath, "UTF-8")}&uploadid=$uploadId"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Cookie", authHeader())
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val t = resp.body?.string().orEmpty()
                (parse<UploadSliceResponse>(t)?.errno ?: -1) == 0
            }
        }

    /** 通知服务端分片已完成，生成文件 */
    suspend fun xpanCreate(targetPath: String, size: Long, uploadId: String, parentDir: String): SimpleResponse {
        val blockList = """[${(0 until ((size + BLOCK_SIZE - 1) / BLOCK_SIZE)).joinToString(",") { "\"0\"" }}]"""
        val text = post(
            "$BASE/rest/2.0/xpan/file?method=create",
            mapOf(
                "path" to targetPath,
                "size" to size.toString(),
                "isdir" to "0",
                "rtype" to "3",
                "uploadid" to uploadId,
                "block_list" to blockList,
            ),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "创建文件响应解析失败")
    }

}
