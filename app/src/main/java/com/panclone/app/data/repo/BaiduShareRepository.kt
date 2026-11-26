package com.panclone.app.data.repo

import com.panclone.app.App
import com.panclone.app.data.DeepLinkManager
import com.panclone.app.data.ShareLinkRequest
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.model.Thumbs
import com.panclone.app.data.net.BaiduPan
import com.panclone.app.data.net.PanApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SharedFile(
    val fsId: Long,
    val path: String,
    val name: String,
    val size: Long,
    val isDirectory: Boolean,
    val md5: String,
    val dlink: String,
    val shareId: String,
    val uk: String,
    val thumbs: Thumbs? = null,
) {
    fun asPanFile() = PanFile(
        fsId = fsId,
        path = path,
        name = name,
        size = size,
        isDir = if (isDirectory) 1 else 0,
        md5 = md5,
        thumbs = thumbs,
    )
}

data class SharePage(
    val request: ShareLinkRequest,
    val directory: String,
    val files: List<SharedFile>,
    val shareId: String,
    val uk: String,
)

/** 从 123 PanNative 的百度分享链路移植：verify → share/list → transfer/locatedownload。 */
class BaiduShareRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
    private val randsk = mutableMapOf<String, String>()
    private val pages = mutableMapOf<String, SharePage>()

    suspend fun list(request: ShareLinkRequest, directory: String = ""): Result<SharePage> =
        withContext(Dispatchers.IO) {
            runCatching {
                val code = request.code
                if (request.password.isNotBlank() && code !in randsk) {
                    val verified = verify(code, request.password)
                    if (verified.isBlank()) error("提取码校验失败，请检查提取码或分享状态")
                    randsk[code] = verified
                }
                // 实测：未登录访问 share/list 返回 9019 need verify；必须带登录 Cookie 才能进入分享校验流程。
                if (App.instance.session.cookie.isBlank()) error("请先登录百度网盘，再打开分享链接")
                val token = App.instance.api.bdstoken()
                val short = if (code.startsWith("1") && code.length > 8) code.substring(1) else code
                val url = "https://pan.baidu.com/share/list".toHttpUrl().newBuilder().apply {
                    addQueryParameter("web", "5")
                    addQueryParameter("app_id", "250528")
                    addQueryParameter("channel", "chunlei")
                    addQueryParameter("clienttype", "5")
                    addQueryParameter("desc", "1")
                    addQueryParameter("showempty", "0")
                    addQueryParameter("page", "1")
                    addQueryParameter("num", "200")
                    addQueryParameter("order", "time")
                    addQueryParameter("shorturl", short)
                    if (directory.isBlank()) addQueryParameter("root", "1") else {
                        addQueryParameter("root", "0")
                        addQueryParameter("dir", directory)
                    }
                    if (request.password.isNotBlank()) addQueryParameter("pwd", request.password)
                    if (token.isNotBlank()) addQueryParameter("bdstoken", token)
                }.build().toString()
                val body = execute(Request.Builder().url(url).header("Referer", request.url).get().build(), request)
                val json = JSONObject(body)
                if (json.optInt("errno", -1) != 0) {
                    error(json.optString("show_msg", "分享目录加载失败（${json.optInt("errno", -1)}）"))
                }
                val info = shortInfo(code, request)
                val shareId = info.optString("shareid", "")
                val uk = json.optString("uk", info.optString("uk", ""))
                val array = json.optJSONArray("list") ?: JSONArray()
                val files = buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val path = item.optString("path", "")
                        val thumbJson = item.optJSONObject("thumbs")
                        add(
                            SharedFile(
                                fsId = item.optLong("fs_id", 0L),
                                path = path,
                                name = item.optString("server_filename", path.substringAfterLast('/')),
                                size = item.optLong("size", 0L),
                                isDirectory = item.optInt("isdir", 0) == 1,
                                md5 = item.optString("md5", ""),
                                dlink = item.optString("dlink", ""),
                                shareId = shareId,
                                uk = uk,
                                thumbs = thumbJson?.let {
                                    Thumbs(
                                        url1 = it.optString("url1", ""),
                                        url2 = it.optString("url2", ""),
                                        url3 = it.optString("url3", ""),
                                    )
                                },
                            ),
                        )
                    }
                }
                SharePage(request, directory, files, shareId, uk).also { pages[code] = it }
            }
        }

    suspend fun transfer(page: SharePage, files: List<SharedFile>, destination: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = App.instance.api.bdstoken()
                if (token.isBlank()) error("登录状态失效，无法转存")
                val url = "https://pan.baidu.com/share/transfer".toHttpUrl().newBuilder().apply {
                    addQueryParameter("shareid", page.shareId)
                    addQueryParameter("from", page.uk)
                    addQueryParameter("bdstoken", token)
                    addQueryParameter("channel", "chunlei")
                    addQueryParameter("web", "1")
                    addQueryParameter("app_id", "250528")
                    addQueryParameter("clienttype", "0")
                    addQueryParameter("ondup", "newcopy")
                }.build().toString()
                val form = FormBody.Builder()
                    .add("fsidlist", files.joinToString(",", "[", "]") { it.fsId.toString() })
                    .add("path", destination)
                    .build()
                val text = execute(
                    Request.Builder().url(url).header("Referer", page.request.url).post(form).build(),
                    page.request,
                )
                val json = JSONObject(text)
                if (json.optInt("errno", -1) != 0) {
                    error(json.optString("show_msg", "转存失败（${json.optInt("errno", -1)}）"))
                }
            }
        }

    suspend fun downloadUrl(page: SharePage, file: SharedFile): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fid = "${file.uk}-250528-${file.fsId}"
                val pack = listOf(file.md5, fid, file.dlink, file.path, page.shareId, page.uk).joinToString("|")
                val raw = BaiduPan.nativeDownloadUrl(
                    pack,
                    cookie(page.request),
                    BaiduPan.deviceId,
                    BaiduPan.downloadUA(),
                )
                val json = JSONObject(raw)
                val url = json.optString("url", "")
                if (url.isBlank()) error(json.optString("err", "分享文件取链失败"))
                url
            }
        }

    private fun verify(code: String, password: String): String {
        val short = if (code.startsWith("1") && code.length > 8) code.substring(1) else code
        val url = "https://pan.baidu.com/share/verify".toHttpUrl().newBuilder().apply {
            addQueryParameter("surl", short)
            addQueryParameter("t", (System.currentTimeMillis() / 1000).toString())
            addQueryParameter("channel", "chunlei")
            addQueryParameter("web", "1")
            addQueryParameter("app_id", "250528")
            addQueryParameter("clienttype", "0")
        }.build().toString()
        val form = FormBody.Builder()
            .add("pwd", password)
            .add("vcode", "")
            .add("vcode_str", "")
            .build()
        val text = execute(
            Request.Builder().url(url).header("Referer", "https://pan.baidu.com/s/1$short").post(form).build(),
            ShareLinkRequest("", "https://pan.baidu.com/s/1$short", code, password),
        )
        val json = JSONObject(text)
        return if (json.optInt("errno", -1) == 0) json.optString("randsk", "") else ""
    }

    private fun shortInfo(code: String, request: ShareLinkRequest): JSONObject {
        val value = if (code.startsWith("1")) code else "1$code"
        val url = "https://pan.baidu.com/api/shorturlinfo".toHttpUrl().newBuilder().apply {
            addQueryParameter("web", "5")
            addQueryParameter("app_id", "250528")
            addQueryParameter("channel", "chunlei")
            addQueryParameter("clienttype", "5")
            addQueryParameter("shorturl", value)
            addQueryParameter("requestSource", "extract-new")
        }.build().toString()
        return runCatching {
            JSONObject(execute(Request.Builder().url(url).header("Referer", request.url).get().build(), request))
        }.getOrDefault(JSONObject())
    }

    private fun execute(request: Request, share: ShareLinkRequest): String {
        val built = request.newBuilder()
            .header("User-Agent", PanApi.UA_WEB)
            .header("Cookie", cookie(share))
            .header("Accept", "application/json, text/plain, */*")
            .build()
        return client.newCall(built).execute().use { it.body?.string().orEmpty() }
    }

    private fun cookie(request: ShareLinkRequest): String {
        val extra = randsk[request.code].orEmpty()
        return App.instance.session.cookie + if (extra.isBlank()) "" else
            "; BDCLND=" + URLEncoder.encode(extra, "UTF-8")
    }
}
