package com.panclone.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.panclone.app.ui.components.IosIcons
import com.panclone.app.ui.components.LiquidGlassTabBar
import com.panclone.app.ui.components.NavItem
import com.panclone.app.ui.screen.files.FilesScreen
import com.panclone.app.ui.screen.login.LoginScreen
import com.panclone.app.ui.screen.player.PlayerScreen
import com.panclone.app.ui.screen.preview.PreviewScreen
import com.panclone.app.ui.screen.settings.SettingsScreen
import com.panclone.app.ui.screen.transfer.TransferScreen
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.LocalPageBackdrop

private enum class Screen { LOGIN, MAIN, PLAYER, PREVIEW }

private val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "flv", "ts", "webm", "m4v", "3gp", "rmvb", "wmv")
private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")

// 分享合并进文件页长按操作，底栏只留三项
private val navItems = listOf(
    NavItem("文件", icon = IosIcons.Files),
    NavItem("传输", icon = IosIcons.Transfer),
    NavItem("我的", icon = IosIcons.Mine),
)

@Composable
fun AppRoot(
    themeMode: ThemeMode,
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
            val pageBackdrop = rememberLayerBackdrop()

            CompositionLocalProvider(LocalPageBackdrop provides pageBackdrop) {
                Box(Modifier.fillMaxSize().background(colors.pageBackground)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .layerBackdrop(pageBackdrop)
                    ) {
                        stateHolder.SaveableStateProvider(tab) {
                            when (tab) {
                                0 -> FilesScreen(
                                    onOpenFile = { file ->
                                        val ext = file.name.substringAfterLast('.', "").lowercase()
                                        when {
                                            ext in VIDEO_EXTS -> { current = file; screen = Screen.PLAYER }
                                            ext in IMAGE_EXTS -> { current = file; screen = Screen.PREVIEW }
                                            else -> { /* 其它类型不预览 */ }
                                        }
                                    },
                                    onLogout = { screen = Screen.LOGIN },
                                )
                                1 -> TransferScreen()
                                else -> SettingsScreen(
                                    onLogout = { screen = Screen.LOGIN },
                                    onThemeModeChange = onThemeModeChange,
                                )
                            }
                        }
                    }

                    LiquidGlassTabBar(
                        items = navItems,
                        selectedIndex = tab,
                        backdrop = pageBackdrop,
                        onSelected = { tab = it },
                    )
                }
            }
        }
    }
}
