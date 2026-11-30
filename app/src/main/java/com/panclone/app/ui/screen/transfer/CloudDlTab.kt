package com.panclone.app.ui.screen.transfer

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.panclone.app.App
import com.panclone.app.data.model.CloudDlTask
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
import com.panclone.app.util.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 离线下载（cloud_dl）：添加 HTTP/HTTPS/磁力/ed2k 任务到网盘，查看进度，
 * 复制离线地址、取消、删除单条或长按多选批量删除、清空全部任务记录。
 */
@Composable
fun CloudDlTab() {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    val api = App.instance.api
    val scope = rememberCoroutineScope()

    var tasks by remember { mutableStateOf(emptyList<CloudDlTask>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<List<CloudDlTask>>(emptyList()) }
    var confirmClear by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var tick by remember { mutableStateOf(0) }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

    fun copy(text: String) {
        if (text.isBlank()) { toast("这条任务没有记录离线地址"); return }
        runCatching {
            val cm = ctx.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("离线地址", text))
        }
        toast("已复制离线地址")
    }

    suspend fun refresh() {
        val r = api.cloudDlList()
        withContext(Dispatchers.Main) {
            loading = false
            if (r.errno != 0) {
                error = r.message
            } else {
                error = ""
                tasks = r.tasks.sortedWith(compareByDescending<CloudDlTask> { it.createTime })
                val ids = tasks.map { it.taskId }.toSet()
                selected = selected intersect ids
                if (tasks.isEmpty()) { selecting = false; selected = emptySet() }
            }
        }
    }

    suspend fun deleteTasks(list: List<CloudDlTask>): Boolean {
        var failed = 0
        var lastMsg = ""
        for (t in list) {
            val r = api.cloudDlDeleteTask(t.taskId)
            if (r.errno != 0) { failed++; lastMsg = api.cloudDlErrorMessage(r.errno, r.showMsg) }
        }
        refresh()
        withContext(Dispatchers.Main) {
            if (failed == 0) toast("已删除 ${list.size} 个任务")
            else toast("$failed 个删除失败：$lastMsg")
        }
        return failed == 0
    }

    // 进页面拉一次，然后轮询：有进行中任务时 3s，否则 10s（多选时不打断操作，也照常刷新）
    LaunchedEffect(tick) {
        while (true) {
            refresh()
            val running = tasks.any { it.isRunning }
            delay(if (running) 3000 else 10000)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("离线下载", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Spacer(Modifier.weight(1f))
            if (tasks.isNotEmpty() && !selecting) {
                Text(
                    "清空",
                    fontSize = 13.sp,
                    color = colors.textSecondary,
                    modifier = Modifier
                        .clickable { confirmClear = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable { tick++ },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Refresh, "刷新", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(colors.accent)
                    .clickable { showAdd = true }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("新建", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Medium)
            }
        }

        if (error.isNotBlank()) {
            Text(error, fontSize = 12.sp, color = colors.danger, modifier = Modifier.padding(bottom = 8.dp))
        }

        if (loading && tasks.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            }
        } else if (tasks.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) {
                Text("暂无离线任务", fontSize = 15.sp, color = colors.textSecondary)
            }
        } else {
            if (selecting) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("已选 ${selected.size} 项", fontSize = 13.sp, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (selected.size == tasks.size) "取消全选" else "全选",
                        fontSize = 13.sp,
                        color = colors.accent,
                        modifier = Modifier
                            .clickable {
                                selected = if (selected.size == tasks.size) emptySet() else tasks.map { it.taskId }.toSet()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Text(
                        "取消",
                        fontSize = 13.sp,
                        color = colors.textSecondary,
                        modifier = Modifier
                            .clickable { selecting = false; selected = emptySet() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            LazyColumn(Modifier.weight(1f)) {
                items(tasks, key = { it.taskId }) { task ->
                    CloudDlCard(
                        task = task,
                        selecting = selecting,
                        selected = task.taskId in selected,
                        onLongPress = {
                            if (!selecting) {
                                selecting = true
                                selected = setOf(task.taskId)
                            }
                        },
                        onToggle = {
                            selected = if (task.taskId in selected) selected - task.taskId else selected + task.taskId
                        },
                        onCopy = { copy(task.sourceUrl) },
                        onCancel = {
                            scope.launch {
                                val r = api.cloudDlCancelTask(task.taskId)
                                if (r.errno == 0) {
                                    toast("已取消")
                                    refresh()
                                } else {
                                    toast(api.cloudDlErrorMessage(r.errno, r.showMsg))
                                }
                            }
                        },
                        onDelete = { pendingDelete = listOf(task) },
                    )
                }
                item { Spacer(Modifier.height(if (selecting) 96.dp else 130.dp)) }
            }

            if (selecting) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 86.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.cardSecondary)
                            .clickable(enabled = selected.size == 1) {
                                copy(tasks.first { it.taskId in selected }.sourceUrl)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "复制地址",
                            fontSize = 14.sp,
                            color = if (selected.size == 1) colors.textPrimary else colors.textTertiary,
                        )
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected.isEmpty()) colors.accent.copy(alpha = 0.4f) else colors.accent)
                            .clickable(enabled = selected.isNotEmpty()) {
                                pendingDelete = tasks.filter { it.taskId in selected }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (selected.isEmpty()) "删除" else "删除（${selected.size}）",
                            fontSize = 14.sp,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }

    if (showAdd) {
        CloudDlAddDialog(
            onDismiss = { showAdd = false },
            onSubmit = { url, path ->
                showAdd = false
                scope.launch {
                    val r = api.cloudDlAddTask(url, path)
                    if (r.ok) {
                        toast("已添加离线任务")
                        refresh()
                    } else {
                        toast("添加失败：${r.message}")
                        error = r.message
                    }
                }
            },
        )
    }

    if (pendingDelete.isNotEmpty()) {
        val list = pendingDelete
        AlertDialog(
            onDismissRequest = { pendingDelete = emptyList() },
            title = { Text(if (list.size == 1) "删除离线任务" else "删除 ${list.size} 个离线任务") },
            text = {
                Text(
                    "删除后任务记录会消失，已下载到网盘的文件保持不变。\n\n" +
                        list.take(3).joinToString("\n") { it.displayName } +
                        if (list.size > 3) "\n…" else "",
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = emptyList()
                    selecting = false
                    selected = emptySet()
                    scope.launch { deleteTasks(list) }
                }) { Text("删除", color = colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = emptyList() }) { Text("取消") }
            },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空离线任务记录") },
            text = {
                Text(
                    "会清空所有已结束的任务记录（进行中的任务不受影响），网盘里已下载的文件不会被删除。",
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch {
                        val r = api.cloudDlClearTask()
                        if (r.errno == 0) {
                            toast("已清空")
                            selecting = false
                            selected = emptySet()
                            refresh()
                        } else {
                            toast("清空失败：${api.cloudDlErrorMessage(r.errno, r.showMsg)}")
                        }
                    }
                }) { Text("清空", color = colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CloudDlCard(
    task: CloudDlTask,
    selecting: Boolean,
    selected: Boolean,
    onLongPress: () -> Unit,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalAppColors.current
    val statusColor = when {
        task.isFinished -> colors.accent
        task.statusCode == 7 -> colors.textTertiary
        task.statusCode in 2..6 -> colors.danger
        else -> colors.textSecondary
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(RoundedCornerShape(Radius.card))
            .background(if (selected) colors.accent.copy(alpha = 0.10f) else colors.cardBackground)
            .combinedClickable(
                onClick = { if (selecting) onToggle() },
                onLongClick = onLongPress,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selecting) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (selected) colors.accent else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(10.dp))
            } else {
                Icon(
                    painter = painterResource(
                        id = com.panclone.app.ui.screen.files.iconResFor(
                            com.panclone.app.data.model.PanFile(name = task.displayName, isDir = 0)
                        )
                    ),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    task.displayName,
                    fontSize = 14.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "${task.statusText} · ${formatSize(task.finishedSize)} / ${formatSize(task.fileSize)}",
                    fontSize = 11.sp,
                    color = statusColor,
                )
            }
            if (!selecting) {
                if (task.isRunning) {
                    Text(
                        "取消",
                        fontSize = 13.sp,
                        color = colors.textSecondary,
                        modifier = Modifier.clickable(onClick = onCancel).padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                Text(
                    "复制",
                    fontSize = 13.sp,
                    color = colors.accent,
                    modifier = Modifier.clickable(onClick = onCopy).padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Box(
                    Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Delete, "删除任务", tint = colors.textTertiary, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (!task.isFinished && task.statusCode != 7) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = task.progress,
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.separator,
            )
        }
        if (task.savePath.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                "保存到 ${task.savePath}",
                fontSize = 11.sp,
                color = colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CloudDlAddDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    val colors = LocalAppColors.current
    var url by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("/") }
    var showPicker by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(Radius.card))
                .background(colors.cardBackground)
                .padding(16.dp),
        ) {
            Text("新建离线下载", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
                "支持 HTTP / HTTPS 直链、磁力链接、ed2k。百度网盘离线下载有每日次数限制。",
                fontSize = 12.sp,
                color = colors.textTertiary,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("保存到", fontSize = 13.sp, color = colors.textSecondary)
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.cardSecondary)
                        .clickable { showPicker = true }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        path,
                        fontSize = 13.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 92.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.cardSecondary)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (url.isEmpty()) {
                    Text(
                        "粘贴下载链接，例如\nhttps://example.com/file.zip\nmagnet:?xt=urn:btih:...",
                        fontSize = 13.sp,
                        color = colors.textTertiary,
                        lineHeight = 18.sp,
                    )
                }
                BasicTextField(
                    value = url,
                    onValueChange = { url = it.trim() },
                    textStyle = TextStyle(fontSize = 13.sp, color = colors.textPrimary, lineHeight = 19.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消", color = colors.textSecondary) }
                TextButton(
                    enabled = url.isNotBlank(),
                    onClick = { onSubmit(url, path) },
                ) { Text("开始下载", color = if (url.isNotBlank()) colors.accent else colors.textTertiary) }
            }
        }
    }

    if (showPicker) {
        CloudDlDirPicker(
            startPath = path,
            onDismiss = { showPicker = false },
            onPick = { path = it; showPicker = false },
        )
    }
}

@Composable
private fun CloudDlDirPicker(
    startPath: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val colors = LocalAppColors.current
    var path by remember { mutableStateOf(startPath.ifBlank { "/" }) }
    var dirs by remember { mutableStateOf(emptyList<String>()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(path) {
        loading = true
        val r = runCatching { App.instance.api.list(path, page = 1, num = 200) }.getOrNull()
        dirs = r?.list?.filter { it.isDirectory }?.map { it.name }?.sortedBy { it.lowercase() } ?: emptyList()
        loading = false
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 540.dp)
                .clip(RoundedCornerShape(Radius.card))
                .background(colors.cardBackground)
                .padding(16.dp),
        ) {
            Text("保存到", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Spacer(Modifier.height(6.dp))
            Text(path, fontSize = 12.sp, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.weight(1f)) {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (path != "/") {
                            item(key = "up") {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { path = path.substringBeforeLast('/').ifEmpty { "/" } }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("..（上一级）", fontSize = 14.sp, color = colors.textSecondary)
                                }
                            }
                        }
                        items(dirs, key = { it }) { name ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { path = if (path == "/") "/$name" else "$path/$name" }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(com.panclone.app.R.drawable.fitype_icon_tsbg_folder),
                                    contentDescription = null,
                                    tint = Color.Unspecified,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(name, fontSize = 14.sp, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (dirs.isEmpty()) {
                            item(key = "empty") {
                                Text("没有子文件夹", fontSize = 13.sp, color = colors.textTertiary)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Text(
                    "取消",
                    fontSize = 15.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.clickable(onClick = onDismiss).padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    "保存到这里",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.accent,
                    modifier = Modifier.clickable { onPick(path) }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
