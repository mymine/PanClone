package com.panclone.app.ui.screen.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.panclone.app.App
import com.panclone.app.data.model.ThemeMode
import com.panclone.app.data.model.UiStyle
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.util.formatSize
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun SettingsScreen(
    onLogout: () -> Unit,
    onStyleChange: (UiStyle) -> Unit = {},
    onThemeModeChange: (ThemeMode) -> Unit = {},
    vm: SettingsViewModel = viewModel(),
) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    val quota by vm.quota.collectAsState()
    val session = App.instance.session

    var uiStyle by remember { mutableStateOf(session.uiStyle) }
    var themeMode by remember { mutableStateOf(session.themeMode) }
    var threads by remember { mutableIntStateOf(session.downloadThreads) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 120.dp),
    ) {
        Text(
            "我的",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 12.dp),
        )

        // 账号卡片
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.cardBackground)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (session.avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = session.avatarUrl,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp).clip(CircleShape),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    session.userName.ifBlank { "未登录" },
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    if (quota.total > 0) {
                        "已用 ${formatSize(quota.used)} / 共 ${formatSize(quota.total)}"
                    } else "空间信息获取中…",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 界面风格
        SectionCard("界面风格") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StyleChip("MIUI 风格", uiStyle == UiStyle.MIUI) {
                    uiStyle = UiStyle.MIUI; onStyleChange(UiStyle.MIUI)
                }
                StyleChip("ColorOS 风格", uiStyle == UiStyle.COLOROS) {
                    uiStyle = UiStyle.COLOROS; onStyleChange(UiStyle.COLOROS)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ThemeMode.entries.forEach { m ->
                    StyleChip(
                        when (m) {
                            ThemeMode.SYSTEM -> "跟随系统"
                            ThemeMode.LIGHT -> "浅色"
                            ThemeMode.DARK -> "深色"
                        },
                        themeMode == m,
                    ) {
                        themeMode = m; onThemeModeChange(m)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // 下载设置
        SectionCard("下载") {
            SettingRow("下载线程数", if (threads <= 1) "1（单线程）" else "$threads 线程") {}
            Slider(
                value = threads.toFloat(),
                onValueChange = { threads = it.toInt().coerceIn(1, 8) },
                onValueChangeFinished = { session.downloadThreads = threads },
                valueRange = 1f..8f,
                steps = 6,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            SettingRow("下载目录", session.downloadDir.ifBlank { "默认（应用外部目录）" }) {
                Toast.makeText(ctx, "当前使用应用专属下载目录", Toast.LENGTH_SHORT).show()
            }
        }

        Spacer(Modifier.height(12.dp))

        SectionCard("其他") {
            SettingRow("清除缓存", "") {
                ctx.cacheDir.deleteRecursively()
                Toast.makeText(ctx, "已清除缓存", Toast.LENGTH_SHORT).show()
            }
            SettingRow("开源许可", "Miuix · COUI · Backdrop · Media3") {
                Toast.makeText(ctx, "见项目仓库 NOTICE", Toast.LENGTH_SHORT).show()
            }
            SettingRow("下载链路自检", "点一下测首文件能否下载") {
                vm.probeDownload { msg ->
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                }
            }
            SettingRow("版本", "1.0.0") {}
        }

        Spacer(Modifier.height(20.dp))

        TextButton(
            onClick = { session.logout(); onLogout() },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) { Text("退出登录", color = colors.danger) }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    val colors = LocalAppColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.cardBackground),
    ) {
        Text(
            title,
            color = colors.textSecondary,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(start = 16.dp, top = 14.dp),
        )
        content()
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SettingRow(title: String, value: String, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = colors.textPrimary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun StyleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Text(
        label,
        color = if (selected) colors.accentText else colors.textPrimary,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.accent else colors.press)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
