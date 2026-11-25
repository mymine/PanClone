package com.panclone.app.data.net

import com.panclone.app.data.model.DlinkResponse
import com.panclone.app.data.model.FileListResponse
import com.panclone.app.data.model.FileMetasResponse
import com.panclone.app.data.model.QuotaResponse
import com.panclone.app.data.model.ShareResponse
import com.panclone.app.data.model.SimpleResponse
import com.panclone.app.data.model.UserInfoResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 百度网盘 web 接口客户端（BDUSS Cookie 鉴权）。
 *
 * 写操作（create / filemanager）必须带 BDUSS，且 filelist 是 JSON 数组字符串；
 * 所有请求统一带浏览器 UA + Referer，否则服务端会返回 errno=2 参数错误。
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
        private const val APP_ID = "250528"
    }

    private fun auth(): String = cookieProvider()

    private fun reqBuilder(url: String) = Request.Builder()
        .url(url)
        .header("User-Agent", UA)
        .header("Cookie", auth())
        .header("Referer", "$BASE/disk/home")
        .header("Accept", "application/json, text/plain, */*")

    private suspend fun get(path: String, params: Map<String, String> = emptyMap()): String =
        withContext(Dispatchers.IO) {
            val builder = "$BASE$path".toHttpUrl().newBuilder()
            params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
            runCatching {
                client.newCall(reqBuilder(builder.build().toString()).get().build())
                    .execute().use { it.body?.string().orEmpty() }
            }.getOrDefault("")
        }

    private suspend fun post(path: String, params: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder().apply {
                params.forEach { (k, v) -> add(k, v) }
            }.build()
            runCatching {
                client.newCall(reqBuilder("$BASE$path").post(body).build())
                    .execute().use { it.body?.string().orEmpty() }
            }.getOrDefault("")
        }

    private inline fun <reified T> parse(text: String): T? =
        runCatching { json.decodeFromString<T>(text) }.getOrNull()

    fun isAuthError(errno: Int) = errno == -6 || errno == 111 || errno == 31045

    /** errno -> 中文说明 */
    fun errnoMessage(errno: Int, fallback: String = ""): String = when (errno) {
        0 -> ""
        -1 -> "服务端异常，请稍后再试"
        -3 -> "文件不存在"
        -6 -> "登录已失效，请重新登录"
        -7 -> "文件名非法"
        -8 -> "文件已存在"
        -9 -> "目录不存在"
        -10 -> "空间不足"
        -11 -> "文件名过长"
        -12 -> "文件已存在"
        -15 -> "路径非法"
        -19 -> "容量不足"
        -31 -> "超出单次操作数量限制"
        2 -> "参数错误"
        111 -> "登录已失效"
        31045 -> "user not exists"
        31066 -> "文件不存在"
        31180 -> "文件名包含非法字符"
        31181 -> "文件已存在"
        else -> fallback.ifBlank { "操作失败（$errno）" }
    }

    // ---------------- 读 ----------------

    suspend fun list(
        dir: String,
        page: Int = 1,
        num: Int = 200,
        order: String = "name",
        desc: Int = 0,
    ): FileListResponse {
        val text = get(
            "/api/list",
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
                "app_id" to APP_ID,
            ),
        )
        if (text.isBlank()) android.util.Log.w("PanApi", "list blank for dir=$dir")
        else android.util.Log.i("PanApi", "list dir=$dir: " + text.take(200))
        return parse<FileListResponse>(text)
            ?: FileListResponse(errno = -1, showMsg = if (text.isBlank()) "网络请求失败" else "响应解析失败")
    }

    suspend fun quota(): QuotaResponse {
        val text = get(
            "/api/quota",
            mapOf("checkfree" to "1", "checkexpire" to "1", "clienttype" to "0", "app_id" to APP_ID),
        )
        return parse<QuotaResponse>(text) ?: QuotaResponse(errno = -1, showMsg = "响应解析失败")
    }

    suspend fun userInfo(): UserInfoResponse {
        val text = get(
            "/api/user/getinfo",
            mapOf("clienttype" to "0", "app_id" to APP_ID, "web" to "1"),
        )
        android.util.Log.i("PanApi", "getinfo raw: " + text.take(600))
        return parse<UserInfoResponse>(text) ?: UserInfoResponse(errno = -1, showMsg = "响应解析失败")
    }

    suspend fun search(key: String, dir: String = "/"): FileListResponse {
        val text = get(
            "/api/search",
            mapOf(
                "key" to key,
                "dir" to dir,
                "recursion" to "1",
                "page" to "1",
                "num" to "100",
                "clienttype" to "0",
                "app_id" to APP_ID,
                "web" to "1",
            ),
        )
        return parse<FileListResponse>(text) ?: FileListResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 获取下载直链（有时效） */
    suspend fun dlink(fsIds: List<Long>): List<String> {
        val ids = fsIds.joinToString(",")
        val text = get(
            "/api/download",
            mapOf(
                "sign" to "0",
                "timestamp" to (System.currentTimeMillis() / 1000).toString(),
                "fidlist" to "[$ids]",
                "type" to "dlink",
                "channel" to "chunlei",
                "web" to "1",
                "clienttype" to "0",
                "app_id" to APP_ID,
            ),
        )
        android.util.Log.i("PanApi", "dlink fsIds=$fsIds raw=" + text.take(400))
        val resp = parse<DlinkResponse>(text)
        return resp?.dlink?.map { it.dlink } ?: emptyList()
    }

    // ---------------- 写 ----------------

    /**
     * 新建文件夹：/api/create，isdir=1，block_list 必须是 "[]"。
     * 返回的 errno=0 即成功；-8/-12 表示已存在。
     */
    suspend fun createFolder(dir: String, name: String): SimpleResponse {
        val text = post(
            "/api/create",
            mapOf(
                "path" to dir,
                "isdir" to "1",
                "block_list" to "[]",
                "name" to name,
                "size" to "0",
                "clienttype" to "0",
                "app_id" to APP_ID,
                "channel" to "chunlei",
                "web" to "1",
            ),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "响应解析失败")
    }

    /**
     * 重命名：/api/filemanager opera=rename。
     * filelist 项需要 path + newname；异步关闭以便拿到明确结果。
     */
    suspend fun rename(path: String, newName: String): SimpleResponse {
        val body = buildJsonArray {
            add(buildJsonObject {
                put("path", path)
                put("newname", newName)
            })
        }.toString()
        val text = post(
            "/api/filemanager",
            mapOf(
                "opera" to "rename",
                "async" to "0",
                "onnest" to "fail",
                "filelist" to body,
                "clienttype" to "0",
                "app_id" to APP_ID,
                "channel" to "chunlei",
                "web" to "1",
            ),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 移动 / 复制：opera=move|copy，项需要 path + dest + newname */
    suspend fun moveOrCopy(paths: List<String>, dest: String, copy: Boolean): SimpleResponse {
        val body = buildJsonArray {
            paths.forEach { p ->
                add(buildJsonObject {
                    put("path", p)
                    put("dest", dest)
                    put("newname", p.substringAfterLast('/'))
                })
            }
        }.toString()
        val text = post(
            "/api/filemanager",
            mapOf(
                "opera" to if (copy) "copy" else "move",
                "async" to "0",
                "onnest" to "fail",
                "filelist" to body,
                "clienttype" to "0",
                "app_id" to APP_ID,
                "channel" to "chunlei",
                "web" to "1",
            ),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 删除：opera=delete，filelist 是路径字符串数组 */
    suspend fun delete(paths: List<String>): SimpleResponse {
        val body = buildJsonArray { paths.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }.toString()
        val text = post(
            "/api/filemanager",
            mapOf(
                "opera" to "delete",
                "async" to "1",
                "onnest" to "fail",
                "filelist" to body,
                "clienttype" to "0",
                "app_id" to APP_ID,
                "channel" to "chunlei",
                "web" to "1",
            ),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "响应解析失败")
    }

    /** 创建分享 */
    suspend fun createShare(paths: List<String>, period: Int = 0, pwd: String = ""): ShareResponse {
        val body = buildJsonArray { paths.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }.toString()
        val text = post(
            "/api/share/set",
            mapOf(
                "period" to period.toString(),
                "pwd" to pwd,
                "eflag_disable" to "true",
                "channel_list" to "[]",
                "schannel" to "4",
                "clienttype" to "0",
                "app_id" to APP_ID,
                "fid_list" to body,
            ),
        )
        return parse<ShareResponse>(text) ?: ShareResponse(errno = -1, showMsg = "响应解析失败")
    }

    suspend fun cancelShare(shareIds: List<Long>): SimpleResponse {
        val text = post(
            "/api/share/cancel",
            mapOf("shareid_list" to shareIds.joinToString(",", "[", "]"), "clienttype" to "0", "app_id" to APP_ID),
        )
        return parse<SimpleResponse>(text) ?: SimpleResponse(errno = -1, showMsg = "响应解析失败")
    }


    // ---------------- 高速下载：filemetas 签名直链 ----------------

    /**
     * 通过 /api/filemetas 拿带签名的 dlink。
     *
     * 这是 web 端预览/下载真正在用的接口：
     * target 指定要返回的字段，dlink=1 表示需要直链。
     * 返回的 dlink 自带 sign，可直接下载（无需额外 sign 参数）。
     */
    suspend fun fileMetasDlink(fsIds: List<Long>): List<String> {
        val ids = fsIds.joinToString(",", "[", "]")
        val text = get(
            "/api/filemetas",
            mapOf(
                "target" to "[\"dlink\"]",
                "dlink" to "1",
                "fsids" to ids,
                "thumb" to "1",
                "web" to "5",
                "app_id" to APP_ID,
                "channel" to "chunlei",
                "clienttype" to "0",
            ),
        )
        android.util.Log.i("PanApi", "filemetas raw=" + text.take(500))
        val resp = parse<FileMetasResponse>(text)
        return resp?.info?.mapNotNull { it.dlink?.ifBlank { null } } ?: emptyList()
    }

    /**
     * 重命名（用于"改成可预览后缀 → 取直链 → 下完改回"）。
     */
    suspend fun renameFile(fsId: Long, path: String, newName: String): SimpleResponse =
        rename(path, newName)

    // ---------------- 上传（xpan 分片） ----------------

    suspend fun xpanPrecreate(targetPath: String, size: Long, parentDir: String): PrecreateResponse {
        val blockCount = ((size + BLOCK_SIZE - 1) / BLOCK_SIZE).coerceAtLeast(1)
        val blockList = (0 until blockCount).joinToString(",", "[", "]") { "\"0\"" }
        val text = post(
            "/rest/2.0/xpan/file?method=precreate",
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
            val url = "$BASE/rest/2.0/xpan/file?method=upload&type=tmpfile" +
                "&path=${java.net.URLEncoder.encode(targetPath, "UTF-8")}&uploadid=$uploadId"
            runCatching {
                client.newCall(reqBuilder(url).post(body).build()).execute().use { resp ->
                    val t = resp.body?.string().orEmpty()
                    (parse<UploadSliceResponse>(t)?.errno ?: -1) == 0
                }
            }.getOrDefault(false)
        }

    suspend fun xpanCreate(targetPath: String, size: Long, uploadId: String, parentDir: String): SimpleResponse {
        val blockCount = ((size + BLOCK_SIZE - 1) / BLOCK_SIZE).coerceAtLeast(1)
        val blockList = (0 until blockCount).joinToString(",", "[", "]") { "\"0\"" }
        val text = post(
            "/rest/2.0/xpan/file?method=create",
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
