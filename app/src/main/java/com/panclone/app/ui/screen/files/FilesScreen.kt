package com.panclone.app.ui.screen.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.panclone.app.data.model.PanFile
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.util.formatSize
import com.panclone.app.util.formatTime
import java.io.File

/**
 * 网盘文件页：面包屑 + 搜索 + 排序 + 列表 + 多选操作栏。
 */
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
    var showRename by remember { mutableStateOf<PanFile?>(null) }
    var showDelete by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var searchKey by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<PanFile?>(null) }

    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            android.widget.Toast.makeText(ctx, state.message, android.widget.Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        // 顶栏
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (state.selecting) "已选择 ${state.selected.size} 项" else breadcrumbTitle(state.path),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!state.selecting && state.path != "/") {
                    Text(
                        state.path,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!state.selecting) {
                IconButton(onClick = { showSearch = !showSearch; if (!showSearch) vm.refresh() }) {
                    Icon(Icons.Default.Search, "搜索", tint = colors.textPrimary)
                }
                IconButton(onClick = { showSort = true }) {
                    Icon(Icons.Default.Sort, "排序", tint = colors.textPrimary)
                }
            } else {
                TextButton(onClick = { vm.cancelSelect() }) { Text("取消") }
            }
        }

        AnimatedVisibility(showSearch) {
            OutlinedTextField(
                value = searchKey,
                onValueChange = { searchKey = it; if (it.length > 1) vm.search(it) },
                placeholder = { Text("搜索当前目录及子目录") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                singleLine = true,
            )
        }

        // 快捷操作
        if (!state.selecting) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickAction("新建文件夹", Icons.Default.CreateNewFolder) { showCreate = true }
                QuickAction("上传", Icons.Default.UploadFile) { pickFiles(ctx) { uris -> uploadTo(ctx, uris, state.path) } }
                QuickAction("刷新", Icons.Default.Download, tint = colors.textSecondary) { vm.refresh() }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.loading -> LoadingHint()
                state.error.isNotBlank() -> ErrorHint(state.error) { vm.refresh() }
                state.items.isEmpty() -> EmptyHint()
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.items, key = { it.fsId }) { file ->
                        FileRow(
                            file = file,
                            selected = file.fsId in state.selected,
                            selecting = state.selecting,
                            onClick = {
                                when {
                                    state.selecting -> vm.toggleSelect(file)
                                    file.isDirectory -> vm.enter(file)
                                    else -> onOpenFile(file)
                                }
                            },
                            onLongClick = { if (!state.selecting) vm.beginSelect(file) },
                            onMore = { menuFor = file },
                        )
                    }
                    item { Spacer(Modifier.height(120.dp)) }
                }
            }
        }

        // 多选操作栏
        AnimatedVisibility(state.selecting) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.cardBackground)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                val sel = vm.selectedFiles()
                TextButton(onClick = { vm.delete(sel) }) { Icon(Icons.Default.Delete, null, tint = colors.danger) }
                TextButton(onClick = { vm.share(sel, false) }) { Icon(Icons.Default.Share, null, tint = colors.accent) }
                TextButton(onClick = { downloadAll(ctx, sel) }) { Icon(Icons.Default.Download, null, tint = colors.accent) }
            }
        }
    }

    // 弹窗
    if (showCreate) {
        InputDialog("新建文件夹", "", "取消", "创建", onDismiss = { showCreate = false }) { name ->
            vm.createFolder(name); showCreate = false
        }
    }
    showRename?.let { file ->
        InputDialog("重命名", file.name, "取消", "确定", onDismiss = { showRename = null }) { name ->
            vm.rename(file, name); showRename = null
        }
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("删除") },
            text = { Text("确定删除选中的文件？此操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = { vm.delete(vm.selectedFiles()); showDelete = false }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("取消") } },
        )
    }
    if (showSort) {
        AlertDialog(
            onDismissRequest = { showSort = false },
            title = { Text("排序方式") },
            text = {
                Column {
                    SortField.entries.forEach { f ->
                        TextButton(onClick = { vm.setSort(f); showSort = false }) {
                            Text(
                                f.label + if (state.sortField == f) (if (state.sortDesc) " ↓" else " ↑") else "",
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSort = false }) { Text("关闭") } },
        )
    }

    // 单项更多菜单
    menuFor?.let { file ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    MenuRow("下载") { menuFor = null; downloadOne(ctx, file) }
                    MenuRow("分享") { menuFor = null; vm.share(listOf(file), false) }
                    MenuRow("重命名") { menuFor = null; showRename = file }
                    MenuRow("删除") { menuFor = null; vm.beginSelect(file); showDelete = true }
                }
            },
            confirmButton = { TextButton(onClick = { menuFor = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun QuickAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color? = null, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.cardBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint ?: colors.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    file: PanFile,
    selected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMore: () -> Unit,
) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) colors.accent.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = iconFor(file),
            contentDescription = null,
            tint = if (file.isDirectory) colors.accent else colors.textSecondary,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                file.name,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (file.isDirectory) "文件夹" else formatSize(file.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                Text("  ·  ", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                Text(
                    formatTime(file.mtime),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        if (!selecting) {
            IconButton(onClick = onMore) {
                Icon(Icons.Default.MoreVert, "更多", tint = colors.textSecondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

fun iconFor(file: PanFile): androidx.compose.ui.graphics.vector.ImageVector = when {
    file.isDirectory -> Icons.Default.Folder
    file.category == 3 || file.name.hasExt("mp4", "mkv", "avi", "mov", "flv", "ts", "webm") -> Icons.Default.Movie
    file.category == 2 || file.name.hasExt("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic") -> Icons.Default.Image
    file.category == 4 || file.name.hasExt("mp3", "flac", "aac", "wav", "m4a", "ogg") -> Icons.Default.AudioFile
    file.name.hasExt("pdf") -> Icons.Default.PictureAsPdf
    else -> Icons.AutoMirrored.Filled.InsertDriveFile
}

fun String.hasExt(vararg exts: String): Boolean =
    substringAfterLast('.', "").lowercase() in exts

fun breadcrumbTitle(path: String): String =
    if (path == "/") "我的网盘" else path.substringAfterLast('/').ifBlank { "我的网盘" }

@Composable
private fun LoadingHint() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    androidx.compose.material3.CircularProgressIndicator()
}

@Composable
private fun EmptyHint() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Text("这里什么都没有", color = LocalAppColors.current.textSecondary)
}

@Composable
private fun ErrorHint(msg: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(msg, color = LocalAppColors.current.danger)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRetry) { Text("重试") }
    }
}

@Composable
private fun MenuRow(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.fillMaxWidth(), color = LocalAppColors.current.textPrimary)
    }
}

@Composable
fun InputDialog(
    title: String,
    initial: String,
    cancel: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(cancel) } },
    )
}

// ---------- 系统交互 ----------

private fun pickFiles(ctx: Context, onPicked: (List<Uri>) -> Unit) {
    // 系统文件选择器，用 ActivityResultContracts 需要 Activity 作用域，
    // 这里退化为一次性的 ACTION_OPEN_DOCUMENT，选择结果由系统回调给 Activity（见 MainActivity）。
    PendingPicker.attach(onPicked)
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        type = "*/*"
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        addCategory(Intent.CATEGORY_OPENABLE)
    }
    ctx.startActivity(intent)
}

private fun uploadTo(ctx: Context, uris: List<Uri>, remoteDir: String) {
    val app = ctx.applicationContext as com.panclone.app.App
    uris.forEach { uri ->
        val tmp = copyToTemp(ctx, uri) ?: return@forEach
        val t = app.transfers.addUpload(tmp, remoteDir)
        app.transfers.start(t.id)
    }
    android.widget.Toast.makeText(ctx, "已加入上传队列（${uris.size} 个文件）", android.widget.Toast.LENGTH_SHORT).show()
}

private fun copyToTemp(ctx: Context, uri: Uri): File? = runCatching {
    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "upload_${System.currentTimeMillis()}"
    val out = File(ctx.cacheDir, name)
    ctx.contentResolver.openInputStream(uri)?.use { input ->
        out.outputStream().use { input.copyTo(it) }
    }
    out
}.getOrNull()

/** 一次性的选择回调持有者 */
object PendingPicker {
    private var callback: ((List<Uri>) -> Unit)? = null
    fun attach(cb: (List<Uri>) -> Unit) { callback = cb }
    fun deliver(uris: List<Uri>) { callback?.invoke(uris); callback = null }
}

private fun downloadOne(ctx: Context, file: PanFile) {
    val app = ctx.applicationContext as com.panclone.app.App
    val dir = app.session.downloadDir.ifBlank { File(ctx.getExternalFilesDir(null), "downloads").absolutePath }
    val task = app.transfers.addDownload(file.name, file.path, file.fsId, file.size, File(dir))
    app.transfers.start(task.id)
    android.widget.Toast.makeText(ctx, "已加入下载：${file.name}", android.widget.Toast.LENGTH_SHORT).show()
}

private fun downloadAll(ctx: Context, files: List<PanFile>) {
    files.filterNot { it.isDirectory }.forEach { downloadOne(ctx, it) }
}
