package com.panclone.app.data

/**
 * 百度网盘分享链接解析：
 *  - https://pan.baidu.com/s/1NR1FRUc4CYix80kzmZkuWA 提取码:uy4e
 *  - https://pan.baidu.com/s/1NR1FRUc4CYix80kzmZkuWA&pwd=uy4e
 *  - 带 ?pwd=、#pwd= 等变体
 *
 * 接口里的 surl 是 /s/1 后面那段（去掉前导 1）。
 */
object ShareLinkParser {

    data class Parsed(val surl: String, val pwd: String, val raw: String)

    private val SUR_RE = Regex("""pan\.baidu\.com/s/1([A-Za-z0-9_-]{5,})""", RegexOption.IGNORE_CASE)
    private val PWD_QUERY_RE = Regex("""(?:pwd|passwd|code)=([A-Za-z0-9]{4})""", RegexOption.IGNORE_CASE)
    private val PWD_TEXT_RE = Regex("""(?:提取码|访问码|密码|口令)\s*[：:]?\s*([A-Za-z0-9]{4})""")

    fun parse(text: String): Parsed? {
        val m = SUR_RE.find(text.trim()) ?: return null
        val surl = m.groupValues[1]
        val pwd = PWD_QUERY_RE.find(text)?.groupValues?.get(1)
            ?: PWD_TEXT_RE.find(text)?.groupValues?.get(1)
            ?: ""
        return Parsed(surl, pwd, text.trim())
    }

    /** 从任意文本里只挑出链接 + 提取码，便于输入框回填 */
    fun linkOnly(text: String): String {
        val m = SUR_RE.find(text) ?: return ""
        return "https://pan.baidu.com/s/1${m.groupValues[1]}"
    }
}
