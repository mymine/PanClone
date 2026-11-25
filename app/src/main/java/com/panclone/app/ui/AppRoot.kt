package com.panclone.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.panclone.app.App
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.model.ThemeMode
import com.panclone.app.ui.components.FloatingActionFab
import com.panclone.app.ui.components.LiquidGlassTabBar
import com.panclone.app.ui.components.NavItem
import com.panclone.app.ui.screen.files.FilesScreen
import com.panclone.app.ui.screen.files.FilesViewModel
import com.panclone.app.ui.screen.files.copyToCache
import com.panclone.app.ui.screen.files.pickFilesForUpload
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
    NavItem("文件", icon = com.panclone.app.ui.components.IosIcons.Files),
    NavItem("传输", icon = com.panclone.app.ui.components.IosIcons.Transfer),
    NavItem("我的", icon = com.panclone.app.ui.components.IosIcons.Mine),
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
    val ctx = LocalContext.current

    when (screen) {
        Screen.LOGIN -> LoginScreen(onLoggedIn = { screen = Screen.MAIN })

        Screen.PLAYER -> PlayerScreen(file = current, onBack = { screen = Screen.MAIN })
        Screen.PREVIEW -> PreviewScreen(file = current, onBack = { screen = Screen.MAIN })

        Screen.MAIN -> {
            val stateHolder = rememberSaveableStateHolder()
            val pageBackdrop = rememberLayerBackdrop()
            val filesVm: FilesViewModel = viewModel()

            CompositionLocalProvider(LocalPageBackdrop provides pageBackdrop) {
                Box(Modifier.fillMaxSize().background(colors.pageBackground)) {
                    // 捕获层：页面内容（FAB / 底栏在捕获层之外采样它）
                    Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop)) {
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

                    // 文件页悬浮圆按钮：捕获层之外采样 pageBackdrop，与底栏同款真模糊
                    if (tab == 0) {
                        val filesState by filesVm.state.collectAsState()
                        if (!filesState.selectMode) {
                            FloatingActionFab(
                                backdrop = pageBackdrop,
                                onUpload = {
                                    pickFilesForUpload(ctx, filesState.path) { uris ->
                                        uris.forEach { uri ->
                                            copyToCache(ctx, uri)?.let { f ->
                                                val t = App.instance.transfers.addUpload(f, filesState.path)
                                                App.instance.transfers.start(t.id)
                                            }
                                        }
                                    }
                                },
                                onCreateFolder = { filesVm.openCreate() },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 16.dp, bottom = 110.dp),
                            )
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
