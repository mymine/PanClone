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
 * 全接口诊断：一次跑完 列表 / 取值链 / 新建 / 重命名 / 删除 / 上传。
 * 结果写 logcat(tag=PanDiag) 和 filesDir/diag.txt。
 */
object Diag {
    private const val TAG = "PanDiag"
    private const val PAN = "https://pan.baidu.com"
    private const val PCS = "https://d.pcs.baidu.com/rest/2.0/pcs/file"
    private const val UA_WEB =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
    private const val UA_PCS =
        "netdisk;P2SP;2.2.91.74;netdisk;12.1.3;android-android;12;JSbridge4.4.0;jointBridge;1.1.0;"

    private val sb = StringBuilder()

    private fun log(s: String) {
        Log.i(TAG, s)
        sb.append(s).append('\n')
    }

    fun run(ctx: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val session = App.instance.session
                val cookie = session.cookie
                log("=== cookie: len=${cookie.length} BDUSS=${cookie.contains("BDUSS")} ===")

                val token = bdstoken(cookie)
                log("1) bdstoken = $token")

                // 0) 恢复：上次诊断把 /lib.zip 改成了 .txt 且没改回 —— 先还原
                runCatching {
                    val lt = get("$PAN/api/list?dir=%2F&order=name&desc=0&num=100&page=1&web=1&clienttype=0&app_id=250528", cookie)
                    val arr = org.json.JSONObject(lt).optJSONArray("list")
                    var hasTxt = false; var hasZip = false
                    if (arr != null) for (i in 0 until arr.length()) {
                        val n = arr.optJSONObject(i)?.optString("server_filename").orEmpty()
                        if (n == "lib.zip.txt") hasTxt = true
                        if (n == "lib.zip") hasZip = true
                    }
                    if (hasTxt && !hasZip) {
                        val rn = rename("/lib.zip.txt", "lib.zip", token, cookie)
                        log("0) RESTORE /lib.zip.txt -> lib.zip => errno0=${rn.isBlank()}")
                    } else log("0) no restore needed (hasTxt=$hasTxt hasZip=$hasZip)")
                }

                // ---------- 列表 ----------
                val listText = get("$PAN/api/list?dir=%2F&order=time&desc=1&num=100&page=1&web=1&clienttype=0&app_id=250528", cookie)
                val arr = org.json.JSONObject(listText).optJSONArray("list")
                var filePath = ""; var fileName = ""; var fileMd5 = ""; var fileFsid = 0L
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        if (o.optInt("isdir", 0) == 0) {
                            filePath = o.optString("path"); fileName = o.optString("server_filename")
                            fileMd5 = o.optString("md5"); fileFsid = o.optLong("fs_id")
                            break
                        }
                    }
                }
                log("2) list ok, sample file: $fileName | $filePath | md5=$fileMd5")
                if (filePath.isBlank()) { log("!! 没有文件可测"); flush(ctx); return@launch }

                val dev = devId()

                // ---------- 取链 A：locatedownload by path ----------
                log("3) A locatedownloadByPath => " + locatedownloadByPath(filePath, dev, cookie).take(320))

                // ---------- 取链 B：改 .txt 走 txt 预览通道 ----------
                val testDir = "/_diag_" + System.currentTimeMillis() / 1000
                val cr = createFolder(testDir, token, cookie)
                log("4) createFolder($testDir) => $cr")
                if (cr.contains("\"errno\":0")) {
                    // copy 一个文件进去（用 filemanager copy）
                    val cp = copyFile(filePath, testDir, token, cookie)
                    log("5) copy => $cp")
                }

                // ---------- 新建目录测试 ----------
                val t2 = "/_diag2_" + System.currentTimeMillis() / 1000
                log("6) createFolder2($t2) => " + createFolder(t2, token, cookie))
                log("7) delete($t2) => " + delete(listOf(t2), token, cookie))
                log("8) delete($testDir) => " + delete(listOf(testDir), token, cookie))

                // ---------- 重命名测试（用真实文件，改完马上改回）----------
                if (fileName.isNotBlank()) {
                    val r1 = rename(filePath, fileName + ".txt", token, cookie)
                    log("9) rename->.txt => $r1")
                    if (r1.isBlank()) {
                        log("10) locatedownload(txt) => " + locatedownloadByPath(filePath + ".txt", dev, cookie).take(300))
                        log("11) rename back => " + rename(filePath + ".txt", fileName, token, cookie))
                    }
                }

                // ---------- 上传测试 ----------
                log("12) upload => " + uploadTest(token, cookie, dev))

            } catch (t: Throwable) {
                log("EX: ${t.message}")
            }
            flush(ctx)
        }
    }

    private fun flush(ctx: Context) {
        runCatching { File(ctx.filesDir, "diag.txt").writeText(sb.toString()) }
        log("=== done ===")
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
        return Regex("\"bdstoken\":\"([^\"]+)\"").find(t)?.groupValues?.get(1).orEmpty()
    }

    // ---------------- 各接口 ----------------

    private fun createFolder(path: String, token: String, cookie: String): String {
        val u = "$PAN/api/create?isdir=1&rtype=1&channel=chunlei&web=1&app_id=250528&clienttype=0&bdstoken=" +
            URLEncoder.encode(token, "UTF-8")
        val body = "path=" + URLEncoder.encode(path, "UTF-8") +
            "&isdir=1&block_list=%5B%5D&name=" + URLEncoder.encode(path.substringAfterLast('/'), "UTF-8")
        return post(u, body, cookie)
    }

    private fun delete(paths: List<String>, token: String, cookie: String): String {
        val u = "$PAN/api/filemanager?opera=delete&async=1&onnest=fail&channel=chunlei&web=1&app_id=250528&clienttype=0&bdstoken=" +
            URLEncoder.encode(token, "UTF-8")
        val fl = org.json.JSONArray()
        paths.forEach { fl.put(it) }
        return post(u, "filelist=" + URLEncoder.encode(fl.toString(), "UTF-8"), cookie)
    }

    private fun copyFile(path: String, dest: String, token: String, cookie: String): String {
        val u = "$PAN/api/filemanager?opera=copy&async=1&onnest=fail&channel=chunlei&web=1&app_id=250528&clienttype=0&bdstoken=" +
            URLEncoder.encode(token, "UTF-8")
        val fl = org.json.JSONArray().put(
            org.json.JSONObject().put("path", path).put("dest", dest).put("newname", path.substringAfterLast('/'))
        )
        return post(u, "filelist=" + URLEncoder.encode(fl.toString(), "UTF-8"), cookie)
    }

    private fun rename(path: String, newName: String, token: String, cookie: String): String {
        val u = "$PAN/api/filemanager?opera=rename&async=2&onnest=fail&channel=chunlei&web=1&app_id=250528&clienttype=0&bdstoken=" +
            URLEncoder.encode(token, "UTF-8")
        val fl = org.json.JSONArray().put(
            org.json.JSONObject().put("path", path).put("newname", newName).put("isdir", 0)
        )
        val r = post(u, "filelist=" + URLEncoder.encode(fl.toString(), "UTF-8"), cookie)
        Log.i(TAG, "rename raw=$r")
        return runCatching {
            val j = org.json.JSONObject(r)
            if (j.optInt("errno", -1) == 0) "" else r
        }.getOrDefault(r)
    }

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

    /** 上传：precreate → superfile2 → create */
    private fun uploadTest(token: String, cookie: String, dev: String): String {
        val data = ByteArray(1024) { 'A'.code.toByte() }
        val md5Hex = md5(data)
        val pid = data.map { String.format("%02x", it) }.joinToString("")
        val path = "/_diag_upload_" + System.currentTimeMillis() + ".txt"

        // 1) precreate
        val pre = post(
            "$PAN/rest/2.0/xpan/file?method=precreate&app_id=250528&channel=chunlei&web=1&clienttype=0&bdstoken=" +
                URLEncoder.encode(token, "UTF-8"),
            "path=" + URLEncoder.encode(path, "UTF-8") +
                "&size=" + data.size +
                "&isdir=0&autoinit=1&rtype=3" +
                "&block_list=" + URLEncoder.encode("[\"$md5Hex\"]", "UTF-8"),
            cookie
        )
        Log.i(TAG, "precreate => $pre")
        val upId = Regex("\"uploadid\":\"([^\"]+)\"").find(pre)?.groupValues?.get(1).orEmpty()
        val returnType = Regex("\"return_type\":(\\d+)").find(pre)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        if (returnType == 2) return "秒传成功 precreate=$pre"

        // 2) superfile2 上传
        val upUrl = "$PAN/rest/2.0/xpan/file?method=superfile2&app_id=250528&channel=chunlei&web=1&clienttype=0" +
            "&uploadid=" + URLEncoder.encode(upId, "UTF-8") +
            "&path=" + URLEncoder.encode(path, "UTF-8") + "&partseq=0"
        val up = multipart(upUrl, data, "file", cookie)
        Log.i(TAG, "superfile2 => ${up.take(300)}")

        // 3) create
        val cr = post(
            "$PAN/rest/2.0/xpan/file?method=create&app_id=250528&channel=chunlei&web=1&clienttype=0&bdstoken=" +
                URLEncoder.encode(token, "UTF-8"),
            "path=" + URLEncoder.encode(path, "UTF-8") +
                "&size=" + data.size + "&isdir=0&rtype=3&uploadid=" + URLEncoder.encode(upId, "UTF-8") +
                "&block_list=" + URLEncoder.encode("[\"$md5Hex\"]", "UTF-8"),
            cookie
        )
        return "pre=$pre || up=${up.take(200)} || create=$cr"
    }

    private fun md5(b: ByteArray): String {
        val d = java.security.MessageDigest.getInstance("MD5").digest(b)
        return d.joinToString("") { String.format("%02x", it) }
    }

    // ---------------- HTTP ----------------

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
    }.getOrElse { "EX: ${it.message}" }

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

    private fun postPcs(url: String, cookie: String): String = runCatching {
        val c = open(url, cookie, true).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        c.outputStream.use { it.write(" ".toByteArray()) }
        val s = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        "HTTP${c.responseCode} " + (s?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty())
    }.getOrElse { "EX: ${it.message}" }

    private fun multipart(url: String, data: ByteArray, field: String, cookie: String): String = runCatching {
        val boundary = "----PanClone" + System.currentTimeMillis()
        val c = open(url, cookie, false).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        c.outputStream.use { os ->
            os.write("--$boundary\r\n".toByteArray())
            os.write("Content-Disposition: form-data; name=\"$field\"; filename=\"blob\"\r\n".toByteArray())
            os.write("Content-Type: application/octet-stream\r\n\r\n".toByteArray())
            os.write(data)
            os.write("\r\n--$boundary--\r\n".toByteArray())
        }
        val s = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        "HTTP${c.responseCode} " + (s?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty())
    }.getOrElse { "EX: ${it.message}" }
}
