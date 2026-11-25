package com.panclone.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.panclone.app.App
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.model.ThemeMode
import com.panclone.app.data.model.UiStyle
import com.panclone.app.ui.components.LiquidGlassBottomBar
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

        Screen.PLAYER -> PlayerScreen(file = current, onBack = { screen = Screen.MAIN })
        Screen.PREVIEW -> PreviewScreen(file = current, onBack = { screen = Screen.MAIN })

        Screen.MAIN -> {
            val stateHolder = rememberSaveableStateHolder()
            // 页面内容绘制到这一层，底栏对它做实时模糊 —— 玻璃效果的关键
            val pageBackdrop = rememberLayerBackdrop()

            Box(Modifier.fillMaxSize().background(colors.pageBackground)) {
                Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop)) {
                    stateHolder.SaveableStateProvider(tab) {
                        when (tab) {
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

                LiquidGlassBottomBar(
                    items = navItems,
                    selectedIndex = tab,
                    backdrop = pageBackdrop,
                    onSelected = { tab = it },
                )
            }
        }
    }
}
