package com.panclone.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.panclone.app.App
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.model.ThemeMode
import com.panclone.app.data.model.UiStyle
import com.panclone.app.ui.components.LiquidBottomBar
import com.panclone.app.ui.components.NavItem
import com.panclone.app.ui.screen.files.FilesScreen
import com.panclone.app.ui.screen.login.LoginScreen
import com.panclone.app.ui.screen.player.PlayerScreen
import com.panclone.app.ui.screen.preview.PreviewScreen
import com.panclone.app.ui.screen.settings.SettingsScreen
import com.panclone.app.ui.screen.share.ShareScreen
import com.panclone.app.ui.screen.transfer.TransferScreen
import com.panclone.app.ui.theme.LocalAppColors

private enum class Screen { LOGIN, MAIN, PLAYER, PREVIEW }

private val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "flv", "ts", "webm", "m4v", "3gp")

private val navItems = listOf(
    NavItem("文件", Icons.Default.Cloud),
    NavItem("传输", Icons.Default.Download),
    NavItem("分享", Icons.Default.Share),
    NavItem("我的", Icons.Default.Person),
)

@Composable
fun AppRoot(
    uiStyle: UiStyle,
    themeMode: ThemeMode,
    onStyleChange: (UiStyle) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    val session = App.instance.session
    val loggedIn by session.loggedIn.collectAsState()
    var screen by rememberSaveable { mutableStateOf(if (loggedIn) Screen.MAIN else Screen.LOGIN) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var current by remember { mutableStateOf<PanFile?>(null) }
    val colors = LocalAppColors.current

    when (screen) {
        Screen.LOGIN -> LoginScreen(onLoggedIn = { screen = Screen.MAIN })

        Screen.PLAYER -> PlayerScreen(
            file = current,
            onBack = { screen = Screen.MAIN },
        )

        Screen.PREVIEW -> PreviewScreen(
            file = current,
            onBack = { screen = Screen.MAIN },
        )

        Screen.MAIN -> Box(Modifier.fillMaxSize().background(colors.pageBackground)) {
            Box(Modifier.fillMaxSize().statusBarsPadding()) {
                AnimatedContent(targetState = tab, label = "tab") { t ->
                    when (t) {
                        0 -> FilesScreen(
                            onOpenFile = { file ->
                                current = file
                                screen = if (file.name.substringAfterLast('.', "").lowercase() in VIDEO_EXTS)
                                    Screen.PLAYER else Screen.PREVIEW
                            },
                            onLogout = { screen = Screen.LOGIN },
                        )
                        1 -> TransferScreen()
                        2 -> ShareScreen()
                        else -> SettingsScreen(
                            onLogout = { screen = Screen.LOGIN },
                            onStyleChange = onStyleChange,
                            onThemeModeChange = onThemeModeChange,
                        )
                    }
                }
            }

            LiquidBottomBar(
                items = navItems,
                selectedIndex = tab,
                onSelect = { tab = it },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            )
        }
    }
}
