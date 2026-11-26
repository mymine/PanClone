package com.panclone.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 百度分享链接或 bdnetdisk 深链。 */
data class ShareLinkRequest(
    val raw: String,
    val url: String,
    val code: String,
    val password: String,
)

class DeepLinkManager {
    private val _pending = MutableStateFlow<ShareLinkRequest?>(null)
    val pending: StateFlow<ShareLinkRequest?> = _pending.asStateFlow()

    fun submit(raw: String?) {
        parse(raw)?.let { _pending.value = it }
    }

    fun consume() {
        _pending.value = null
    }

    companion object {
        fun parse(raw: String?): ShareLinkRequest? {
            val text = raw?.trim()?.take(4_000).orEmpty()
            if (text.isBlank()) return null
            val url = Regex(
                "(?i)(?:https?://(?:pan|yun|eyun)\\.baidu\\.com/s/[A-Za-z0-9_-]{4,}|bdnetdisk://[^\\s]+)",
            ).find(text)?.value ?: return null
            val code = Regex("(?i)(?:/s/|surl=)([A-Za-z0-9_-]{4,})")
                .find(url)?.groupValues?.get(1)
                ?: Regex("(?i)[?&]surl=([A-Za-z0-9_-]{4,})").find(url)?.groupValues?.get(1)
                ?: return null
            val password = Regex(
                "(?:提取码|密码|提取密码)\\s*[:：]?\\s*([A-Za-z0-9]{1,16})",
            ).find(text)?.groupValues?.get(1)
                ?: Regex("(?i)[?&]pwd=([A-Za-z0-9]{1,16})").find(url)?.groupValues?.get(1)
                .orEmpty()
            return ShareLinkRequest(text, url, code, password)
        }
    }
}
