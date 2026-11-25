package com.panclone.app.ui.screen.files

import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.panclone.app.data.model.PanFile
import com.panclone.app.ui.ios.Ios26Action
import com.panclone.app.ui.ios.Ios26ActionSheet
import com.panclone.app.ui.ios.Ios26AlertDialog
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
import com.panclone.app.util.formatSize
import com.panclone.app.util.formatTime

/**
 * 文件页：iOS「文件」App 风格。
 * 大标题 + 搜索 + 分组卡片列表 + 长按多选；点击行右侧箭头进入。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    onOpenFile: (PanFile) -> Unit,
    onLogout: () -> Unit,
) {
    val vm: FilesViewModel = viewModel()
    val state by vm.state.collectAsState()
    val colors = LocalAppColors.current
    val ctx = LocalContext.current

    var showCreate by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PanFile?>(null) }
    var deleteTargets by remember { mutableStateOf<List<PanFile>>(emptyList()) }
    var showSort by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<PanFile?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchKey by remember { mutableStateOf("") }

    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            Toast.makeText(ctx, state.message, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        // ---- 大标题栏 ----
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (state.selecting) {
                    Text(
                        "已选择 ${state.selected.size} 项",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.accent,
                    )
                } else {
                    Text(
                        if (state.path == "/") "我的网盘" else breadcrumbTitle(state.path),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (state.selecting) {
                Text(
                    "完成",
                    color = colors.accent,
                    fontSize = 17.sp,
                    modifier = Modifier
                        .clickable { vm.cancelSelect() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            } else {
                CircleIconButton(Icons.Default.Search) { showSearch = !showSearch }
                Spacer(Modifier.width(8.dp))
                CircleIconButton(Icons.Default.Sort) { showSort = true }
            }
        }

        if (showSearch && !state.selecting) {
            Spacer(Modifier.height(10.dp))
            androidx.compose.material3.OutlinedTextField(
                value = searchKey,
                onValueChange = {
                    searchKey = it
                    if (it.length > 1) vm.search(it) else if (it.isEmpty()) vm.refresh()
                },
                placeholder = { Text("搜索文件") },
                singleLine = true,
                shape = RoundedCornerShape(Radius.chip),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---- 列表 ----
        Box(Modifier.weight(1f)) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
                }
                state.error.isNotBlank() -> ErrorView(state.error) { vm.refresh() }
                state.items.isEmpty() -> EmptyView()
                else -> {
                    val dirs = state.items.filter { it.isDirectory }
                    val files = state.items.filterNot { it.isDirectory }
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (dirs.isNotEmpty()) {
                            item { SectionHeader("文件夹") }
                            itemsIndexed(dirs, key = { _, f -> f.fsId }) { i, f ->
                                FileRow(
                                    file = f,
                                    selected = f.fsId in state.selected,
                                    selecting = state.selecting,
                                    isFirst = i == 0,
                                    isLast = i == dirs.lastIndex,
                                    onClick = {
                                        if (state.selecting) vm.toggleSelect(f) else vm.enter(f)
                                    },
                                    onLongClick = { if (!state.selecting) vm.beginSelect(f) },
                                    onMore = { actionTarget = f },
                                )
                            }
                        }
                        if (files.isNotEmpty()) {
                            item { SectionHeader("文件") }
                            itemsIndexed(files, key = { _, f -> f.fsId }) { i, f ->
                                FileRow(
                                    file = f,
                                    selected = f.fsId in state.selected,
                                    selecting = state.selecting,
                                    isFirst = i == 0,
                                    isLast = i == files.lastIndex,
                                    onClick = {
                                        if (state.selecting) vm.toggleSelect(f) else onOpenFile(f)
                                    },
                                    onLongClick = { if (!state.selecting) vm.beginSelect(f) },
                                    onMore = { actionTarget = f },
                                )
                            }
                        }
                        item { Spacer(Modifier.height(120.dp)) }
                    }
                }
            }

            // 多选底部操作条
            if (state.selecting) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radius.card))
                        .background(colors.cardBackground)
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    val sel = vm.selectedFiles()
                    BarAction("下载") { downloadAll(ctx, sel) }
                    BarAction("分享") { vm.share(sel, false) }
                    BarAction("重命名") { if (sel.size == 1) renameTarget = sel.first() }
                    BarAction("删除", danger = true) { deleteTargets = sel }
                }
            }
        }
    }

    // ---- 弹窗（iOS 26）----
    if (showCreate) {
        var name by remember { mutableStateOf("") }
        Ios26AlertDialog(
            title = "新建文件夹",
            confirmText = "创建",
            onConfirm = { if (name.isNotBlank()) { vm.createFolder(name.trim()); showCreate = false } },
            onDismiss = { showCreate = false },
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("文件夹名称") },
                singleLine = true,
                shape = RoundedCornerShape(Radius.chip),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    renameTarget?.let { f ->
        var name by remember(f) { mutableStateOf(f.name) }
        Ios26AlertDialog(
            title = "重命名",
            confirmText = "确定",
            onConfirm = { if (name.isNotBlank()) { vm.rename(f, name.trim()); renameTarget = null } },
            onDismiss = { renameTarget = null },
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                shape = RoundedCornerShape(Radius.chip),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (deleteTargets.isNotEmpty()) {
        Ios26AlertDialog(
            title = "删除 ${deleteTargets.size} 个项目？",
            message = "此操作不可撤销。",
            confirmText = "删除",
            destructive = true,
            onConfirm = { vm.delete(deleteTargets); deleteTargets = emptyList() },
            onDismiss = { deleteTargets = emptyList() },
        )
    }

    if (showSort) {
        Ios26ActionSheet(
            title = "排序方式",
            actions = SortField.entries.map { f ->
                Ios26Action(
                    f.label + if (state.sortField == f) (if (state.sortDesc) " ↓" else " ↑") else "",
                ) { vm.setSort(f); showSort = false }
            },
            onDismiss = { showSort = false },
        )
    }

    actionTarget?.let { f ->
        Ios26ActionSheet(
            title = f.name,
            actions = listOfNotNull(
                Ios26Action("下载") { actionTarget = null; downloadAll(ctx, listOf(f)) },
                Ios26Action("分享") { actionTarget = null; vm.share(listOf(f), false) },
                Ios26Action("重命名") { actionTarget = null; renameTarget = f },
                Ios26Action("删除", destructive = true) { actionTarget = null; deleteTargets = listOf(f) },
            ),
            onDismiss = { actionTarget = null },
        )
    }
}

@Composable
private fun CircleIconButton(icon: ImageVector, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(colors.cardBackground)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = colors.accent, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        color = LocalAppColors.current.textSecondary,
        modifier = Modifier.padding(start = 32.dp, top = 6.dp, bottom = 6.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    file: PanFile,
    selected: Boolean,
    selecting: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMore: () -> Unit,
) {
    val colors = LocalAppColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 900f),
        label = "rowPress",
    )

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(58.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(
                RoundedCornerShape(
                    topStart = if (isFirst) Radius.card else 0.dp,
                    topEnd = if (isFirst) Radius.card else 0.dp,
                    bottomStart = if (isLast) Radius.card else 0.dp,
                    bottomEnd = if (isLast) Radius.card else 0.dp,
                ),
            )
            .background(
                when {
                    selected -> colors.accent.copy(alpha = 0.12f)
                    pressed -> colors.press
                    else -> colors.cardBackground
                },
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 图标
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                iconFor(file),
                contentDescription = null,
                tint = if (file.isDirectory) colors.accent else colors.textSecondary,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                file.name,
                fontSize = 16.sp,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (file.isDirectory) formatTime(file.mtime)
                else "${formatSize(file.size)} · ${formatTime(file.mtime)}",
                fontSize = 12.sp,
                color = colors.textSecondary,
                maxLines = 1,
            )
        }

        if (selecting) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) colors.accent else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Default.Check,
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        } else if (file.isDirectory) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        } else {
            Box(Modifier.size(30.dp).clickable(onClick = onMore), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "更多",
                    tint = colors.textTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun BarAction(label: String, danger: Boolean = false, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Text(
        label,
        fontSize = 15.sp,
        color = if (danger) colors.danger else colors.accent,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun EmptyView() {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("空空如也", fontSize = 17.sp, color = LocalAppColors.current.textSecondary)
        Spacer(Modifier.height(6.dp))
        Text("点右上角上传文件试试", fontSize = 13.sp, color = LocalAppColors.current.textTertiary)
    }
}

@Composable
private fun ErrorView(msg: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(msg, color = LocalAppColors.current.danger, fontSize = 15.sp)
        Spacer(Modifier.height(12.dp))
        Text("重试", color = LocalAppColors.current.accent, modifier = Modifier.clickable(onClick = onRetry))
    }
}

fun iconFor(file: PanFile): ImageVector = when {
    file.isDirectory -> Icons.Outlined.Folder
    file.category == 3 || file.name.hasExt("mp4", "mkv", "avi", "mov", "flv", "ts", "webm") -> Icons.Outlined.Movie
    file.category == 2 || file.name.hasExt("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic") -> Icons.Outlined.Image
    file.category == 4 || file.name.hasExt("mp3", "flac", "aac", "wav", "m4a", "ogg") -> Icons.Outlined.AudioFile
    file.name.hasExt("pdf") -> Icons.Outlined.PictureAsPdf
    file.name.hasExt("txt", "md", "json", "xml", "log", "csv") -> Icons.Outlined.Description
    else -> Icons.Outlined.Description
}

fun String.hasExt(vararg exts: String): Boolean =
    substringAfterLast('.', "").lowercase() in exts

fun breadcrumbTitle(path: String): String =
    if (path == "/") "我的网盘" else path.substringAfterLast('/').ifBlank { "我的网盘" }

private fun downloadAll(ctx: android.content.Context, files: List<PanFile>) {
    val app = ctx.applicationContext as com.panclone.app.App
    val dir = app.session.downloadDir.ifBlank {
        java.io.File(ctx.getExternalFilesDir(null), "downloads").absolutePath
    }
    files.filterNot { it.isDirectory }.forEach { f ->
        val t = app.transfers.addDownload(f.name, f.path, f.fsId, f.size, java.io.File(dir))
        app.transfers.start(t.id)
    }
    Toast.makeText(ctx, "已加入下载队列", Toast.LENGTH_SHORT).show()
}

object PendingPicker {
    private var callback: ((List<android.net.Uri>) -> Unit)? = null
    fun attach(cb: (List<android.net.Uri>) -> Unit) { callback = cb }
    fun deliver(uris: List<android.net.Uri>) { callback?.invoke(uris); callback = null }
}
