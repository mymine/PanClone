package com.panclone.app.ui.screen.transfer

import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panclone.app.App
import com.panclone.app.data.model.TransferKind
import com.panclone.app.data.model.TransferState
import coil3.compose.AsyncImage
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.model.TransferTask
import com.panclone.app.ui.screen.files.iconResFor
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.util.formatSize
import kotlinx.coroutines.launch

/**
 * 传输页（移植 PanNative 规格）
 *
 * 顶部药丸分段控制器（下载 / 上传），白底指示器跟随位移；
 * 列表分「进行中 / 已完成」两组；卡片圆角 22，进度 3dp 渐变填充。
 */
@Composable
fun TransferScreen() {
    val colors = LocalAppColors.current
    val all by App.instance.transfers.tasks.collectAsState()
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()

    val tabs = listOf("下载", "上传", "离线")

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // ---- 分段控制器 ----
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 12.dp)
                .height(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.cardSecondary)
                .padding(3.dp),
        ) {
            Row(Modifier.fillMaxSize()) {
                tabs.forEachIndexed { i, label ->
                    val on = pager.currentPage == i
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { scope.launch { pager.animateScrollToPage(i) } },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            fontSize = 14.sp,
                            color = if (on) colors.accent else colors.textSecondary,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }

        // ---- 两页横向滑动 ----
        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f),
        ) { page ->
            when (page) {
                0, 1 -> {
                    val kind = if (page == 0) TransferKind.DOWNLOAD else TransferKind.UPLOAD
                    val list = all.filter { it.kind == kind }
                    TransferList(list)
                }
                else -> CloudDlTab()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TransferList(tasks: List<TransferTask>) {
    val colors = LocalAppColors.current
    val active = tasks.filter { it.state != TransferState.DONE }
    val done = tasks.filter { it.state == TransferState.DONE }

    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteLocal by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearDeleteLocal by remember { mutableStateOf(false) }
    var singleDelete by remember { mutableStateOf<TransferTask?>(null) }
    var singleDeleteLocal by remember { mutableStateOf(false) }

    // 任务列表变化（删除完成/被外部清理）时，收敛选区；空列表直接退出多选
    LaunchedEffect(tasks) {
        if (selecting) {
            val ids = tasks.map { it.id }.toSet()
            selected = selected intersect ids
            if (tasks.isEmpty()) { selecting = false; selected = emptySet() }
        }
    }

    if (tasks.isEmpty()) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("暂无任务", fontSize = 16.sp, color = colors.textSecondary)
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            SelectionHeader(
                count = selected.size,
                allSelected = selected.size == tasks.size,
                onToggleAll = {
                    selected = if (selected.size == tasks.size) emptySet() else tasks.map { it.id }.toSet()
                },
                onCancel = { selecting = false; selected = emptySet() },
            )
        }

        LazyColumn(Modifier.weight(1f)) {
            if (active.isNotEmpty()) {
                item { GroupHead("进行中", active.size, active.count { it.state == TransferState.PAUSED }) }
                items(active, key = { it.id }) { task ->
                    TaskCard(
                        task = task,
                        selecting = selecting,
                        selected = task.id in selected,
                        onLongPress = {
                            if (!selecting) {
                                selecting = true
                                selected = setOf(task.id)
                            }
                        },
                        onToggle = {
                            selected = if (task.id in selected) selected - task.id else selected + task.id
                        },
                        onDelete = {
                            singleDeleteLocal = false
                            singleDelete = task
                        },
                    )
                }
            }
            if (done.isNotEmpty()) {
                // 已完成组内：最后完成的在最上面
                val doneSorted = done.sortedByDescending { it.doneAt }
                item {
                    GroupHead(
                        "已完成",
                        doneSorted.size,
                        0,
                        actionLabel = if (doneSorted.isNotEmpty()) "清空" else null,
                        onAction = { confirmClear = true },
                    )
                }
                items(doneSorted, key = { it.id }) { task ->
                    TaskCard(
                        task = task,
                        selecting = selecting,
                        selected = task.id in selected,
                        onLongPress = {
                            if (!selecting) {
                                selecting = true
                                selected = setOf(task.id)
                            }
                        },
                        onToggle = {
                            selected = if (task.id in selected) selected - task.id else selected + task.id
                        },
                        onDelete = {
                            singleDeleteLocal = false
                            singleDelete = task
                        },
                    )
                }
            }
            item { Spacer(Modifier.height(if (selecting) 96.dp else 130.dp)) }
        }

        if (selecting) {
            DeleteBar(
                count = selected.size,
                enabled = selected.isNotEmpty(),
                onClick = { deleteLocal = false; confirmDelete = true },
            )
        }
    }

    if (confirmDelete) {
        // 「同时删除本地文件」只对已完成的下载有意义；上传任务的 localPath 是用户原始文件，不参与删除
        val localDownloads = tasks.filter {
            it.id in selected && it.kind == TransferKind.DOWNLOAD && it.state == TransferState.DONE &&
                it.localPath.isNotBlank() && java.io.File(it.localPath).exists()
        }
        val hasUpload = tasks.any { it.id in selected && it.kind == TransferKind.UPLOAD }
        DeleteConfirmDialog(
            title = "删除任务",
            count = selected.size,
            localCount = localDownloads.size,
            hasUpload = hasUpload,
            deleteLocal = deleteLocal,
            onToggleLocal = { deleteLocal = it },
            onConfirm = {
                App.instance.transfers.removeMany(selected, deleteLocal && localDownloads.isNotEmpty())
                confirmDelete = false
                selecting = false
                selected = emptySet()
            },
            onDismiss = { confirmDelete = false },
        )
    }

    if (confirmClear) {
        val localDownloads = tasks.count {
            it.kind == TransferKind.DOWNLOAD && it.state == TransferState.DONE &&
                it.localPath.isNotBlank() && java.io.File(it.localPath).exists()
        }
        val finishedCount = tasks.count {
            it.state == TransferState.DONE || it.state == TransferState.FAILED
        }
        DeleteConfirmDialog(
            title = "清空已完成",
            count = finishedCount,
            localCount = localDownloads,
            hasUpload = tasks.any { it.kind == TransferKind.UPLOAD },
            deleteLocal = clearDeleteLocal,
            onToggleLocal = { clearDeleteLocal = it },
            onConfirm = {
                App.instance.transfers.clearFinished(clearDeleteLocal && localDownloads > 0)
                confirmClear = false
                clearDeleteLocal = false
            },
            onDismiss = { confirmClear = false; clearDeleteLocal = false },
        )
    }

    singleDelete?.let { task ->
        val localExists = task.kind == TransferKind.DOWNLOAD && task.state == TransferState.DONE &&
            task.localPath.isNotBlank() && java.io.File(task.localPath).exists()
        DeleteConfirmDialog(
            title = "删除任务",
            count = 1,
            localCount = if (localExists) 1 else 0,
            hasUpload = task.kind == TransferKind.UPLOAD,
            deleteLocal = singleDeleteLocal,
            onToggleLocal = { singleDeleteLocal = it },
            onConfirm = {
                App.instance.transfers.removeMany(listOf(task.id), singleDeleteLocal && localExists)
                singleDelete = null
                singleDeleteLocal = false
            },
            onDismiss = { singleDelete = null; singleDeleteLocal = false },
        )
    }
}

/** 删除 / 清空 共用确认弹窗：可勾选同时删除本地已下载文件 */
@Composable
private fun DeleteConfirmDialog(
    title: String,
    count: Int,
    localCount: Int,
    hasUpload: Boolean,
    deleteLocal: Boolean,
    onToggleLocal: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalAppColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.cardBackground,
        title = { Text(title, color = colors.textPrimary) },
        text = {
            Column {
                Text(
                    "将删除 $count 条任务记录" +
                        if (localCount > 0 && deleteLocal) "，并删除 $localCount 个本地文件" else "",
                    fontSize = 14.sp,
                    color = colors.textSecondary,
                )
                if (localCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onToggleLocal(!deleteLocal) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = deleteLocal, onCheckedChange = onToggleLocal)
                        Text(
                            "同时删除本地已下载的文件（$localCount 个）",
                            fontSize = 13.sp,
                            color = colors.textPrimary,
                        )
                    }
                }
                if (hasUpload) {
                    Spacer(Modifier.height(6.dp))
                    Text("上传任务的本地源文件不会被删除", fontSize = 12.sp, color = colors.textTertiary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("删除", color = colors.danger, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.textSecondary)
            }
        },
    )
}

/** 多选模式顶部条：已选数量 + 全选 / 取消 */
@Composable
private fun SelectionHeader(
    count: Int,
    allSelected: Boolean,
    onToggleAll: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("已选 $count 项", fontSize = 13.sp, color = colors.textSecondary, modifier = Modifier.weight(1f))
        Text(
            if (allSelected) "取消全选" else "全选",
            fontSize = 13.sp,
            color = colors.accent,
            modifier = Modifier.clickable(onClick = onToggleAll).padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Text(
            "取消",
            fontSize = 13.sp,
            color = colors.textSecondary,
            modifier = Modifier.clickable(onClick = onCancel).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** 多选模式底部删除栏 */
@Composable
private fun DeleteBar(count: Int, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (enabled) colors.danger else colors.danger.copy(alpha = 0.35f))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (count > 0) "删除（$count）" else "删除",
                color = androidx.compose.ui.graphics.Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun GroupHead(
    title: String,
    count: Int,
    paused: Int,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalAppColors.current
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$title（$count）", fontSize = 13.sp, color = colors.textSecondary)
        if (paused > 0) {
            Text("  · $paused 个已暂停", fontSize = 12.sp, color = colors.textTertiary)
        }
        Spacer(Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Text(
                actionLabel,
                fontSize = 13.sp,
                color = colors.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskCard(
    task: TransferTask,
    selecting: Boolean = false,
    selected: Boolean = false,
    onLongPress: () -> Unit = {},
    onToggle: () -> Unit = {},
    onDelete: () -> Unit = {},
) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) colors.accent.copy(alpha = 0.12f) else colors.cardBackground)
            .combinedClickable(
                onClick = { if (selecting) onToggle() },
                onLongClick = onLongPress,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TaskIcon(task)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    task.name,
                    fontSize = 15.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    statusText(task),
                    fontSize = 12.sp,
                    color = if (task.state == TransferState.FAILED) colors.danger else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selecting) {
                Spacer(Modifier.width(6.dp))
                SelectMark(selected)
            } else {
                when (task.state) {
                    TransferState.RUNNING -> CircleBtn(Icons.Default.Pause) {
                        App.instance.transfers.pause(task.id)
                    }
                    TransferState.PAUSED, TransferState.FAILED -> CircleBtn(Icons.Default.PlayArrow) {
                        App.instance.transfers.resume(task.id)
                    }
                    else -> Unit
                }
                if (task.kind == TransferKind.DOWNLOAD && task.state == TransferState.DONE) {
                    Spacer(Modifier.width(6.dp))
                    CircleBtn(Icons.Default.OpenInNew) { openDownloaded(ctx, task.localPath) }
                }
                Spacer(Modifier.width(6.dp))
                CircleBtn(Icons.Default.Close, tint = colors.textTertiary, onClick = onDelete)
            }
        }
        if (task.state != TransferState.DONE) {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.separator.copy(alpha = 0.3f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(task.progress.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(colors.accent, colors.accent.copy(alpha = 0.75f))
                            )
                        ),
                )
            }
        }
    }
}

/** 任务缩略图：图片类显示真实预览（下载用云缩略图，上传用本地文件），其它显示类型图标 */
@Composable
private fun TaskIcon(task: TransferTask) {
    val colors = LocalAppColors.current
    val isImage = task.name.substringAfterLast('.', "").lowercase() in
        setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")
    if (isImage && task.kind == TransferKind.DOWNLOAD && task.thumb.isNotBlank()) {
        AsyncImage(
            model = task.thumb,
            contentDescription = null,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
        )
        return
    }
    if (isImage && task.kind == TransferKind.UPLOAD && java.io.File(task.localPath).exists()) {
        AsyncImage(
            model = java.io.File(task.localPath),
            contentDescription = null,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
        )
        return
    }
    Icon(
        painter = painterResource(id = iconResFor(PanFile(name = task.name))),
        contentDescription = null,
        modifier = Modifier.size(36.dp),
        tint = androidx.compose.ui.graphics.Color.Unspecified,
    )
}

/** 已完成的下载：APK 先确认安装来源权限，其它文件交给系统打开。 */
private fun openDownloaded(ctx: android.content.Context, path: String) {
    runCatching {
        val file = java.io.File(path)
        if (!file.exists()) {
            Toast.makeText(ctx, "文件不存在", Toast.LENGTH_SHORT).show()
            return
        }
        val isApk = file.extension.equals("apk", ignoreCase = true)
        if (isApk && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            !ctx.packageManager.canRequestPackageInstalls()
        ) {
            ctx.startActivity(
                android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    android.net.Uri.parse("package:${ctx.packageName}"),
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            Toast.makeText(ctx, "请允许此应用安装未知来源应用，然后重新点击打开", Toast.LENGTH_LONG).show()
            return
        }

        val uri = androidx.core.content.FileProvider.getUriForFile(
            ctx,
            "${ctx.packageName}.fileprovider",
            file,
        )
        val mime = if (isApk) {
            "application/vnd.android.package-archive"
        } else {
            android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
        }
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
        intent.clipData = android.content.ClipData.newRawUri(file.name, uri)
        intent.addFlags(
            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                android.content.Intent.FLAG_ACTIVITY_NEW_TASK,
        )

        val handlers = ctx.packageManager.queryIntentActivities(
            intent,
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
        )
        if (handlers.isEmpty()) error("没有可处理该文件的系统应用")
        handlers.forEach { info ->
            ctx.grantUriPermission(
                info.activityInfo.packageName,
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        ctx.startActivity(intent)
    }.onFailure {
        Toast.makeText(ctx, "打开失败：${it.message ?: "没有可用应用"}", Toast.LENGTH_LONG).show()
    }
}

private fun statusText(t: TransferTask): String = when (t.state) {
    TransferState.PENDING -> "等待中"
    TransferState.RUNNING -> "${formatSize(t.done)} / ${formatSize(t.size)}"
    TransferState.PAUSED -> "已暂停 · ${formatSize(t.done)} / ${formatSize(t.size)}"
    TransferState.DONE -> "已完成 · ${formatSize(t.size)}"
    TransferState.FAILED -> "失败：${t.error}"
}

@Composable
private fun SelectMark(selected: Boolean) {
    val colors = LocalAppColors.current
    Box(
        Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) colors.accent else androidx.compose.ui.graphics.Color.Transparent)
            .border(
                width = 1.5.dp,
                color = if (selected) colors.accent else colors.separator,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun CircleBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(colors.cardSecondary)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint ?: colors.accent, modifier = Modifier.size(17.dp))
    }
}
