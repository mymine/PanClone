package com.panclone.app.ui.screen.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.panclone.app.App
import com.panclone.app.data.model.ThemeMode
import com.panclone.app.ui.ios.Ios26ActionSheet
import com.panclone.app.ui.ios.Ios26Action
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
import com.panclone.app.util.formatSize

@Composable
fun SettingsScreen(
    onLogout: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    vm: SettingsViewModel = viewModel(),
) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    val quota by vm.quota.collectAsState()
    val session = App.instance.session

    var themeMode by remember { mutableStateOf(session.themeMode) }
    var threads by remember { mutableIntStateOf(session.downloadThreads) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showLogoutSheet by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 120.dp),
    ) {
        // 大标题（iOS 风格）
        Text(
            "我的",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
            modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 12.dp),
        )

        // 账号卡片
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(Radius.card))
                .background(colors.cardBackground)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (session.avatarUrl.isNotBlank() && session.avatarUrl != "https:") {
                AsyncImage(
                    model = session.avatarUrl,
                    contentDescription = null,
                    modifier = Modifier.size(60.dp).clip(CircleShape),
                )
            } else {
                Box(
                    Modifier.size(60.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("网", fontSize = 24.sp, color = colors.accent, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    session.userName.ifBlank { "已登录" },
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    if (quota.total > 0) "已用 ${formatSize(quota.used)} / ${formatSize(quota.total)}"
                    else "空间信息获取中…",
                    fontSize = 13.sp,
                    color = colors.textSecondary,
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // 外观
        GroupTitle("外观")
        GroupCard {
            SettingRow(
                title = "外观模式",
                value = when (themeMode) {
                    ThemeMode.SYSTEM -> "跟随系统"
                    ThemeMode.LIGHT -> "浅色"
                    ThemeMode.DARK -> "深色"
                },
                showChevron = true,
            ) { showThemeSheet = true }
        }

        Spacer(Modifier.height(24.dp))

        // 下载
        GroupTitle("下载")
        GroupCard {
            SettingRow("下载线程", "$threads 线程", showChevron = false) {}
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Slider(
                    value = threads.toFloat(),
                    onValueChange = { threads = it.toInt().coerceIn(1, 8) },
                    onValueChangeFinished = { session.downloadThreads = threads },
                    valueRange = 1f..8f,
                    steps = 6,
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // 其他
        GroupTitle("其他")
        GroupCard {
            SettingRow("清除缓存", "", showChevron = false) {
                ctx.cacheDir.deleteRecursively()
                Toast.makeText(ctx, "已清除缓存", Toast.LENGTH_SHORT).show()
            }
            Hairline()
            SettingRow("版本", "1.0.0", showChevron = false) {}
        }

        Spacer(Modifier.height(28.dp))

        // 退出登录
        Text(
            "退出登录",
            color = colors.danger,
            fontSize = 17.sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(Radius.card))
                .background(colors.cardBackground)
                .clickable { showLogoutSheet = true }
                .padding(vertical = 15.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }

    if (showThemeSheet) {
        Ios26ActionSheet(
            title = "外观模式",
            actions = listOf(
                Ios26Action("跟随系统") {
                    themeMode = ThemeMode.SYSTEM; onThemeModeChange(ThemeMode.SYSTEM); showThemeSheet = false
                },
                Ios26Action("浅色") {
                    themeMode = ThemeMode.LIGHT; onThemeModeChange(ThemeMode.LIGHT); showThemeSheet = false
                },
                Ios26Action("深色") {
                    themeMode = ThemeMode.DARK; onThemeModeChange(ThemeMode.DARK); showThemeSheet = false
                },
            ),
            onDismiss = { showThemeSheet = false },
        )
    }

    if (showLogoutSheet) {
        Ios26ActionSheet(
            actions = listOf(
                Ios26Action("退出登录", destructive = true) {
                    showLogoutSheet = false
                    session.logout()
                    onLogout()
                },
            ),
            onDismiss = { showLogoutSheet = false },
        )
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text.uppercase(),
        fontSize = 13.sp,
        color = LocalAppColors.current.textSecondary,
        modifier = Modifier.padding(start = 32.dp, bottom = 7.dp),
    )
}

@Composable
private fun GroupCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(Radius.card))
            .background(LocalAppColors.current.cardBackground),
    ) { content() }
}

@Composable
private fun Hairline() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .height(0.5.dp)
            .background(LocalAppColors.current.separator),
    )
}

@Composable
private fun SettingRow(
    title: String,
    value: String,
    showChevron: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    Row(
        Modifier
            .fillMaxWidth()
            .background(if (pressed) colors.press else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 17.sp, color = colors.textPrimary, modifier = Modifier.weight(1f))
        if (value.isNotBlank()) {
            Text(value, fontSize = 17.sp, color = colors.textSecondary)
        }
        if (showChevron) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
