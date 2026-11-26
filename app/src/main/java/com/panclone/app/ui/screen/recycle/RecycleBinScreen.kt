package com.panclone.app.ui.screen.recycle

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panclone.app.App
import com.panclone.app.data.model.RecycleItem
import com.panclone.app.data.repo.FileRepository
import com.panclone.app.ui.components.VerifyDialog
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
import com.panclone.app.util.formatSize
import kotlinx.coroutines.launch

/**
 * 回收站页面：列表 + 长按多选 + 还原 / 彻底删除 / 清空。
 * 写操作遇到 errno=132 会弹出完整短信验证，验证通过后自动重试。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecycleBinScreen(onBack: () -> Unit) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { FileRepository(App.instance.api) }

    var items by remember { mutableStateOf<List<RecycleItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<Long>() }
    var selectMode by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingVerify by remember { mutableStateOf<(() -> Unit)?>(null) }

    suspend fun load() {
        loading = true; error = ""
        when (val r = repo.recycleList()) {
            is FileRepository.Result.Ok -> items = r.data
            is FileRepository.Result.Err -> error = r.message
        }
        loading = false
    }

    LaunchedEffect(Unit) { load() }

    BackHandler {
        when {
            selectMode -> { selectMode = false; selected.clear() }
            else -> onBack()
        }
    }

    /** 执行写操作；errno=132 时弹验证码，验证成功后重试 */
    fun runOp(action: suspend () -> FileRepository.Result<Unit>, successMsg: String) {
        scope.launch {
            val r = action()
            if (r is FileRepository.Result.Err && r.authFailed) {
                // errno=132：弹验证码，成功后再执行一次
                pendingVerify = {
                    scope.launch {
                        val retry = action()
                        if (retry is FileRepository.Result.Ok) {
                            android.widget.Toast.makeText(ctx, successMsg, android.widget.Toast.LENGTH_SHORT).show()
                            selected.clear(); selectMode = false; load()
                        } else if (retry is FileRepository.Result.Err) {
                            android.widget.Toast.makeText(ctx, retry.message, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
            } else if (r is FileRepository.Result.Ok) {
                android.widget.Toast.makeText(ctx, successMsg, android.widget.Toast.LENGTH_SHORT).show()
                selected.clear(); selectMode = false; load()
            } else if (r is FileRepository.Result.Err) {
                android.widget.Toast.makeText(ctx, r.message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    Box(Modifier.fillMaxSize().background(colors.pageBackground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // 顶栏
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = colors.textPrimary)
                }
                Text(
                    if (selectMode) "已选择 ${selected.size} 项" else "回收站",
                    color = colors.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (!selectMode) {
                    IconButton(onClick = { scope.launch { load() } }) {
                        Icon(Icons.Default.Refresh, "刷新", tint = colors.accent)
                    }
                    TextButtonSmall("清空", colors.danger) { confirmClear = true }
                }
            }

            // 多选操作条
            if (selectMode) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButtonSmall("全选", colors.accent) {
                        if (selected.size == items.size) selected.clear()
                        else { selected.clear(); selected.addAll(items.map { it.fsId }) }
                    }
                    Spacer(Modifier.width(12.dp))
                    TextButtonSmall("还原", colors.accent) {
                        if (selected.isNotEmpty()) runOp({ repo.recycleRestore(selected.toList()) }, "已还原 ${selected.size} 项")
                    }
                    Spacer(Modifier.width(12.dp))
                    TextButtonSmall("彻底删除", colors.danger) { confirmDelete = true }
                    Spacer(Modifier.weight(1f))
                    TextButtonSmall("取消", colors.textSecondary) { selectMode = false; selected.clear() }
                }
            }

            when {
                loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent)
                }
                error.isNotBlank() && items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error, color = colors.danger, fontSize = 14.sp)
                        Spacer(Modifier.height(10.dp))
                        TextButtonSmall("重试", colors.accent) { scope.launch { load() } }
                    }
                }
                items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text("回收站是空的", color = colors.textSecondary, fontSize = 15.sp)
                }
                else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    itemsIndexed(items, key = { _, it -> it.fsId }) { index, item ->
                        val checked = item.fsId in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(Radius.card))
                                .background(if (checked) colors.accent.copy(alpha = 0.10f) else Color.Transparent)
                                .combinedClickable(
                                    onClick = {
                                        if (selectMode) toggle(selected, item.fsId)
                                    },
                                    onLongClick = {
                                        selectMode = true
                                        if (item.fsId !in selected) selected.add(item.fsId)
                                    },
                                )
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectMode) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { toggle(selected, item.fsId) },
                                    colors = CheckboxDefaults.colors(checkedColor = colors.accent),
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.12f)),
                                Alignment.Center,
                            ) {
                                Icon(
                                    if (item.isDirectory) Icons.Default.Folder
                                    else Icons.Default.InsertDriveFile,
                                    null, tint = colors.accent, modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.name, color = colors.textPrimary, fontSize = 15.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${formatSize(item.size)} · 剩余 ${item.leftTime} 天 · ${item.path}",
                                    color = colors.textSecondary, fontSize = 11.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(120.dp)) }
                }
            }
        }

        if (confirmDelete) {
            ConfirmDialog(
                title = "彻底删除",
                text = "确定彻底删除选中的 ${selected.size} 项？此操作不可恢复。",
                onCancel = { confirmDelete = false },
                onConfirm = {
                    confirmDelete = false
                    if (selected.isNotEmpty()) runOp({ repo.recycleDelete(selected.toList()) }, "已彻底删除 ${selected.size} 项")
                },
            )
        }
        if (confirmClear) {
            ConfirmDialog(
                title = "清空回收站",
                text = "确定清空回收站？所有文件将被彻底删除，不可恢复。",
                onCancel = { confirmClear = false },
                onConfirm = {
                    confirmClear = false
                    runOp({ repo.recycleClear() }, "回收站已清空")
                },
            )
        }
        pendingVerify?.let { retry ->
            VerifyDialog(onDismiss = { pendingVerify = null }, onSuccess = {
                pendingVerify = null
                retry()
            })
        }
    }
}

private fun toggle(list: androidx.compose.runtime.snapshots.SnapshotStateList<Long>, id: Long) {
    if (id in list) list.remove(id) else list.add(id)
}

@Composable
private fun TextButtonSmall(text: String, color: Color, onClick: () -> Unit) {
    Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clickable { onClick() }.padding(horizontal = 6.dp, vertical = 4.dp))
}

@Composable
private fun ConfirmDialog(title: String, text: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val colors = LocalAppColors.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            Modifier.fillMaxWidth().background(colors.cardBackground, RoundedCornerShape(Radius.card)).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, fontSize = 18.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(text, fontSize = 14.sp, color = colors.textSecondary)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                TextButtonSmall("取消", colors.textSecondary, onCancel)
                Spacer(Modifier.width(16.dp))
                TextButtonSmall("确定", colors.danger, onConfirm)
            }
        }
    }
}
