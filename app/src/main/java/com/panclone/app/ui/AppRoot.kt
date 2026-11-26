package com.panclone.app.ui

import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import com.panclone.app.ui.screen.login.LoginScreen
import com.panclone.app.ui.screen.player.AudioPlayerScreen
import com.panclone.app.ui.screen.player.PlayerScreen
import com.panclone.app.ui.screen.preview.PreviewScreen
import com.panclone.app.ui.screen.settings.SettingsScreen
import com.panclone.app.ui.screen.transfer.TransferScreen
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.LocalPageBackdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private enum class Screen { LOGIN, MAIN, PLAYER, PREVIEW, AUDIO }

private val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "flv", "ts", "webm", "m4v", "3gp", "rmvb", "wmv")
private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
private val AUDIO_EXTS = setOf("mp3", "flac", "aac", "wav", "m4a", "ogg", "ape", "opus", "wma")

// 底栏图标：官方百度网盘 App 资源（nor 默认灰版 / pre 选中蓝版）；
// 「我的」显示登录后的真实头像。
private fun buildNavItems(avatarUrl: String?) = listOf(
    NavItem(
        "文件",
        iconRes = com.panclone.app.R.drawable.tab_file_nor,
        iconResSelected = com.panclone.app.R.drawable.tab_file_pre,
    ),
    NavItem(
        "传输",
        iconRes = com.panclone.app.R.drawable.tab_transfer_nor,
        iconResSelected = com.panclone.app.R.drawable.tab_transfer_pre,
    ),
    NavItem(
        "我的",
        iconRes = com.panclone.app.R.drawable.tab_mine_nor,
        avatarUrl = avatarUrl?.takeIf { it.isNotBlank() },
    ),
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
    var previewItems by remember { mutableStateOf<List<PanFile>>(emptyList()) }
    var previewIndex by remember { mutableIntStateOf(0) }
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    val avatarUrl by session.avatarUrlFlow.collectAsState()

    BackHandler(
        enabled = screen == Screen.PLAYER || screen == Screen.PREVIEW || screen == Screen.AUDIO,
    ) {
        screen = Screen.MAIN
    }

    when (screen) {
        Screen.LOGIN -> LoginScreen(onLoggedIn = { screen = Screen.MAIN })
        Screen.PLAYER -> PlayerScreen(file = current, onBack = { screen = Screen.MAIN })
        Screen.PREVIEW -> PreviewScreen(
            files = previewItems,
            initialIndex = previewIndex,
            onBack = { screen = Screen.MAIN },
        )
        Screen.AUDIO -> AudioPlayerScreen(
            files = previewItems,
            initialIndex = previewIndex,
            onBack = { screen = Screen.MAIN },
        )

        Screen.MAIN -> {
            val stateHolder = rememberSaveableStateHolder()
            val pageBackdrop = rememberLayerBackdrop()
            val filesVm: FilesViewModel = viewModel()
            val filesState by filesVm.state.collectAsState()

            // FAB 显隐：上滑显示、下滑隐藏、静止保持（由文件页滚动方向驱动）
            var fabShown by remember { mutableStateOf(false) }

            // 上传：系统文件选择器（修复 PendingPicker 回调无人投递导致上传无反应）
            var uploadRemoteDir by remember { mutableStateOf("/") }
            val uploadLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenMultipleDocuments(),
            ) { uris ->
                if (uris.isEmpty()) return@rememberLauncherForActivityResult
                Toast.makeText(ctx, "已加入上传队列 ${uris.size} 项", Toast.LENGTH_SHORT).show()
                CoroutineScope(Dispatchers.IO).launch {
                    uris.forEach { uri ->
                        val f = copyToCache(ctx, uri) ?: return@forEach
                        val t = App.instance.transfers.addUpload(f, uploadRemoteDir)
                        App.instance.transfers.start(t.id)
                    }
                }
            }
            val openUploadPicker = {
                uploadRemoteDir = filesState.path
                uploadLauncher.launch(arrayOf("*/*"))
            }

            CompositionLocalProvider(LocalPageBackdrop provides pageBackdrop) {
                Box(Modifier.fillMaxSize().background(colors.pageBackground)) {
                    stateHolder.SaveableStateProvider(tab) {
                        when (tab) {
                            0 -> FilesScreen(
                                vm = filesVm,
                                backdrop = pageBackdrop,
                                onFabVisibility = { show -> fabShown = show },
                                onUpload = openUploadPicker,
                                onOpenFile = { file, siblings ->
                                    val ext = file.name.substringAfterLast('.', "").lowercase()
                                    when {
                                        ext in VIDEO_EXTS -> {
                                            current = file
                                            screen = Screen.PLAYER
                                        }
                                        ext in IMAGE_EXTS -> {
                                            previewItems = siblings.filter {
                                                !it.isDirectory && it.name.substringAfterLast('.', "").lowercase() in IMAGE_EXTS
                                            }
                                            previewIndex = previewItems.indexOfFirst { it.fsId == file.fsId }.coerceAtLeast(0)
                                            screen = Screen.PREVIEW
                                        }
                                        ext in AUDIO_EXTS -> {
                                            previewItems = siblings.filter {
                                                !it.isDirectory && it.name.substringAfterLast('.', "").lowercase() in AUDIO_EXTS
                                            }
                                            previewIndex = previewItems.indexOfFirst { it.fsId == file.fsId }.coerceAtLeast(0)
                                            screen = Screen.AUDIO
                                        }
                                    }
                                },
                                onLogout = { screen = Screen.LOGIN },
                            )
                            1 -> Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop)) {
                                TransferScreen()
                            }
                            else -> Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop)) {
                                SettingsScreen(onThemeModeChange = onThemeModeChange)
                            }
                        }
                    }

                    // 文件页和所有悬浮层共用同一捕获层，列表/网格/选中背景都实时参与模糊。
                    if (tab == 0) {
                        AnimatedVisibility(
                            visible = !filesState.selectMode && fabShown,
                            enter = fadeIn() + scaleIn(initialScale = 0.85f),
                            exit = fadeOut() + scaleOut(targetScale = 0.85f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 16.dp, bottom = 110.dp),
                        ) {
                            FloatingActionFab(
                                backdrop = pageBackdrop,
                                onUpload = openUploadPicker,
                                onCreateFolder = { filesVm.openCreate() },
                            )
                        }
                    }

                    if (!(tab == 0 && filesState.selectMode)) {
                        LiquidGlassTabBar(
                            items = buildNavItems(avatarUrl),
                            selectedIndex = tab,
                            backdrop = pageBackdrop,
                            onSelected = { tab = it },
                        )
                    }
                }
            }
        }
    }
}

/** 拷贝所选文件到 cache（真实文件名，重名自动加序号），供上传链使用 */
private fun copyToCache(ctx: android.content.Context, uri: android.net.Uri): java.io.File? = runCatching {
    var name = "upload_${System.currentTimeMillis()}"
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
        }
    }
    val base = name.substringBeforeLast('.', name)
    val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
    var out = java.io.File(ctx.cacheDir, name)
    var i = 1
    while (out.exists()) {
        out = java.io.File(ctx.cacheDir, "$base($i)$ext")
        i++
    }
    ctx.contentResolver.openInputStream(uri)?.use { input ->
        out.outputStream().use { input.copyTo(it) }
    } ?: return null
    out
}.getOrNull()
