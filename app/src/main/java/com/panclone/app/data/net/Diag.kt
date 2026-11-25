package com.panclone.app.data.net

import android.content.Context
import android.util.Log
import com.panclone.app.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 取链诊断：把关键结果写进 logcat，并用 adb 可读的方式落盘。
 * 用于验证 PCS locatedownload（预览通道）方案是否可行。
 */
object Diag {
    private const val TAG = "PanDiag"
    private const val PAN = "https://pan.baidu.com"
    private const val PCS = "https://d.pcs.baidu.com/rest/2.0/pcs/file"
    private const val UA_WEB =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
    private const val UA_PCS =
        "netdisk;P2SP;2.2.91.74;netdisk;12.1.3;android-android;12;JSbridge4.4.0;jointBridge;1.1.0;"

    fun run(ctx: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            val out = StringBuilder()
            fun log(s: String) {
                Log.i(TAG, s)
                out.append(s).append('\n')
            }
            try {
                val session = App.instance.session
                val cookie = session.cookie
                log("cookieLen=${cookie.length} hasBDUSS=${cookie.contains("BDUSS")}")

                // 1) bdstoken
                val token = bdstoken(cookie)
                log("bdstoken=$token")

                // 2) 列一个文件
                val listText = get("$PAN/api/list?dir=%2F&order=time&desc=1&num=100&page=1&web=1&clienttype=0&app_id=250528", cookie)
                // 用 json 解析，避免 \/ 转义
                val json = org.json.JSONObject(listText)
                val arr = json.optJSONArray("list")
                var target: org.json.JSONObject? = null
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        if (o.optInt("isdir", 0) == 0) { target = o; break }
                    }
                }
                if (target == null) { log("no file found"); return@launch }
                val realPath = target.optString("path", "")
                val name = target.optString("server_filename", "")
                val md5 = target.optString("md5", "")
                log("target name=$name path=$realPath md5=$md5 size=${target.optLong("size")}")

                // 3) locatedownload by path（预览通道）
                val dev = devId()
                val u1 = locatedownloadByPath(realPath, dev, cookie)
                log("A) locatedownloadByPath -> " + u1.take(300))

                // 4) 再试：先把文件当 txt（如果本来就是 txt 就直接用）
                val txtPath = if (realPath.endsWith(".txt")) realPath else realPath + ".txt"
                if (txtPath != realPath) {
                    val rn = rename(realPath, name + ".txt", "b2f1df70f4f57bda1cdf61771b9e5d5b", cookie)
                    log("B) rename->.txt result=$rn")
                    if (rn.isBlank()) {
                        val u2 = locatedownloadByPath(txtPath, dev, cookie)
                        log("B) locatedownload(txt) -> " + u2.take(300))
                        // 改回原名
                        val back = rename(txtPath, name, "b2f1df70f4f57bda1cdf61771b9e5d5b", cookie)
                        log("B) rename back result=$back")
                    }
                }
            } catch (t: Throwable) {
                log("EX: ${t.message}")
            }
            runCatching {
                File(ctx.filesDir, "diag.txt").writeText(out.toString())
            }
        }
    }

    private fun devId(): String {
        val prefs = App.instance.getSharedPreferences("device", 0)
        return prefs.getString("devuid", null) ?: run {
            val v = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 32).uppercase()
            prefs.edit().putString("devuid", v).apply()
            v
        }
    }

    private fun bdstoken(cookie: String): String {
        val t = get("$PAN/api/gettemplatevariable?fields=%5B%22bdstoken%22%5D&clienttype=0&app_id=250528&web=1", cookie)
        Log.i(TAG, "templateVar raw=${t.take(200)}")
        return Regex("\"bdstoken\":\"([^\"]+)\"").find(t)?.groupValues?.get(1).orEmpty()
    }


    private fun rename(path: String, newName: String, token: String, cookie: String): String {
        val u = "$PAN/api/filemanager?opera=rename&async=2&onnest=fail" +
            "&bdstoken=" + URLEncoder.encode(token, "UTF-8") +
            "&channel=chunlei&web=1&app_id=250528&clienttype=0"
        val fl = org.json.JSONArray().put(
            org.json.JSONObject().put("path", path).put("newname", newName).put("isdir", 0)
        )
        val body = "filelist=" + URLEncoder.encode(fl.toString(), "UTF-8")
        val t = post(u, body, cookie)
        Log.i(TAG, "rename raw=${t.take(200)}")
        return runCatching {
            val j = org.json.JSONObject(t)
            if (j.optInt("errno", -1) == 0) "" else j.toString()
        }.getOrDefault("parse error: $t")
    }

    private fun post(url: String, body: String, cookie: String): String = runCatching {
        val c = open(url, cookie, false).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        c.outputStream.use { it.write(body.toByteArray()) }
        val s = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        s?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
    }.getOrElse { "EX: ${it.message}" }

    private fun locatedownloadByPath(path: String, dev: String, cookie: String): String {
        val rand = (1..40).map { "0123456789abcdef".random() }.joinToString("")
        val url = "$PCS?app_id=250528&method=locatedownload&check_blue=1&es=1&esl=1" +
            "&path=" + URLEncoder.encode(path, "UTF-8") +
            "&ver=4.0&dtype=1&err_ver=1.0&ehps=1&eck=1&vip=0&clienttype=17" +
            "&version=2.2.91.74&time=" + (System.currentTimeMillis() / 1000) + "&rand=$rand" +
            "&devuid=" + URLEncoder.encode(dev, "UTF-8") + "&channel=0&version_app=12.1.3&apn_id=0_-1" +
            "&freeisp=0&queryfree=0&cuid=" + URLEncoder.encode(dev, "UTF-8") + "&use=1"
        return postPcs(url, cookie)
    }

    private fun open(url: String, cookie: String, pcs: Boolean): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", if (pcs) UA_PCS else UA_WEB)
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Accept-Encoding", "identity")
            if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            setRequestProperty("Referer", "$PAN/disk/home")
        }

    private fun get(url: String, cookie: String): String = runCatching {
        val c = open(url, cookie, false)
        val s = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        s?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
    }.getOrDefault("")

    private fun postPcs(url: String, cookie: String): String = runCatching {
        val c = open(url, cookie, true).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        c.outputStream.use { it.write(" ".toByteArray()) }
        val s = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        val body = s?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        "HTTP${c.responseCode} $body"
    }.getOrElse { "EX: ${it.message}" }
}
