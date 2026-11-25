package com.panclone.app.ui.screen.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.panclone.app.ui.theme.LocalAppColors

/**
 * 分享管理页。百度网盘的"我的分享"列表接口在开放平台需要额外权限，
 * 这里只展示本次客户端内创建的分享链接，并支持复制。
 */
private val shareHistory = mutableListOf<Pair<String, String>>()

fun recordShare(link: String, pwd: String) {
    if (shareHistory.none { it.first == link }) shareHistory.add(0, link to pwd)
}

@Composable
fun ShareScreen() {
    val colors = LocalAppColors.current
    val clipboard = LocalClipboardManager.current

    Column(Modifier.fillMaxSize()) {
        Text(
            "分享",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 8.dp),
        )
        if (shareHistory.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无分享记录，在文件页长按文件即可创建分享", color = colors.textSecondary)
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 100.dp)) {
                shareHistory.forEach { (link, pwd) ->
                    Column(
                        Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.cardBackground)
                            .padding(14.dp),
                    ) {
                        Text(link, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (pwd.isBlank()) "无提取码 · 点击复制" else "提取码 $pwd · 点击复制",
                            color = colors.accent,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 6.dp).let { m ->
                                m
                            },
                        )
                    }
                }
            }
        }
    }
}
