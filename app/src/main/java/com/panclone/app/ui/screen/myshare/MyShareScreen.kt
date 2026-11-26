package com.panclone.app.ui.screen.myshare

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panclone.app.App
import com.panclone.app.data.model.ShareRecord
import com.panclone.app.data.repo.FileRepository
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
import kotlinx.coroutines.launch

/**
 * 分享记录页面：链接列表 + 长按多选 + 取消分享（单个/全部/多选）+ 复制链接/提取码。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyShareScreen(onBack: () -> Unit) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val repo = remember { FileRepository(App.instance.api) }

    var items by remember { mutableStateOf<List<ShareRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<Long>() }
    var selectMode by remember { mutableStateOf(false) }
    var confirmCancel by remember { mutableStateOf(false) }

    suspend fun load() {
        loading = true; error = ""
        when (val r = repo.shareRecords()) {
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

    fun copy(text: String, label: String) {
        clipboard.setText(AnnotatedString(text))
        android.widget.Toast.makeText(ctx, "$label 已复制", android.widget.Toast.LENGTH_SHORT).show()
    }

    fun cancelShares(ids: List<Long>, successMsg: String) {
        if (ids.isEmpty()) return
        scope.launch {
            when (val r = repo.cancelShare(ids)) {
                is FileRepository.Result.Ok -> {
                    android.widget.Toast.makeText(ctx, successMsg, android.widget.Toast.LENGTH_SHORT).show()
                    selected.clear(); selectMode = false; load()
                }
                is FileRepository.Result.Err -> android.widget.Toast.makeText(ctx, r.message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    Box(Modifier.fillMaxSize().background(colors.pageBackground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = colors.textPrimary) }
                Text(if (selectMode) "已选择 ${selected.size} 项" else "分享记录",
                    color = colors.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                if (!selectMode) {
                    IconButton(onClick = { scope.launch { load() } }) { Icon(Icons.Default.Refresh, "刷新", tint = colors.accent) }
                    SmallAction("全部取消", colors.danger) {
                        if (items.isNotEmpty()) {
                            selected.clear(); selected.addAll(items.map { it.shareId }); confirmCancel = true
                        }
                    }
                }
            }

            if (selectMode) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    SmallAction("全选", colors.accent) {
                        if (selected.size == items.size) selected.clear()
                        else { selected.clear(); selected.addAll(items.map { it.shareId }) }
                    }
                    Spacer(Modifier.width(12.dp))
                    SmallAction("取消分享", colors.danger) { confirmCancel = true }
                    Spacer(Modifier.weight(1f))
                    SmallAction("取消", colors.textSecondary) { selectMode = false; selected.clear() }
                }
            }

            when {
                loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = colors.accent) }
                error.isNotBlank() && items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error, color = colors.danger, fontSize = 14.sp)
                        Spacer(Modifier.height(10.dp))
                        SmallAction("重试", colors.accent) { scope.launch { load() } }
                    }
                }
                items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text("暂无分享记录", color = colors.textSecondary, fontSize = 15.sp)
                }
                else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    itemsIndexed(items, key = { _, it -> it.shareId }) { _, item ->
                        val checked = item.shareId in selected
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(Radius.card))
                                .background(if (checked) colors.accent.copy(alpha = 0.10f) else Color.Transparent)
                                .combinedClickable(
                                    onClick = { if (selectMode) toggle(selected, item.shareId) },
                                    onLongClick = { selectMode = true; if (item.shareId !in selected) selected.add(item.shareId) },
                                )
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectMode) {
                                Checkbox(checked, { toggle(selected, item.shareId) },
                                    colors = CheckboxDefaults.colors(checkedColor = colors.accent))
                                Spacer(Modifier.width(4.dp))
                            }
                            Box(Modifier.size(40.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.12f)),
                                Alignment.Center) {
                                Text("链", color = colors.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.fileName.ifBlank { item.typicalPath }, color = colors.textPrimary,
                                    fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "提取码 ${item.passwd} · ${item.vCnt} 次浏览 · ${expireText(item)}",
                                    color = colors.textSecondary, fontSize = 11.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { copy(item.shortlink, "链接") }) {
                                Icon(Icons.Default.ContentCopy, "复制链接", tint = colors.accent, modifier = Modifier.size(20.dp))
                            }
                            if (!selectMode) {
                                SmallAction("取消", colors.danger) {
                                    selected.clear(); selected.add(item.shareId); confirmCancel = true
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(120.dp)) }
                }
            }
        }

        if (confirmCancel) {
            ConfirmDialog(
                title = "取消分享",
                text = "确定取消选中的 ${selected.size} 条分享？取消后链接将失效。",
                onCancel = { confirmCancel = false },
                onConfirm = {
                    val ids = selected.toList()
                    confirmCancel = false
                    cancelShares(ids, "已取消 ${ids.size} 条分享")
                },
            )
        }
    }
}

private fun expireText(item: ShareRecord): String = when {
    item.expiredType == 1 || item.expiredTime <= 0 -> "永久有效"
    item.lastExpireTime > 0 -> {
        val df = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
        "到期 " + df.format(java.util.Date(item.lastExpireTime * 1000))
    }
    else -> "${item.expiredType} 天有效"
}

private fun toggle(list: androidx.compose.runtime.snapshots.SnapshotStateList<Long>, id: Long) {
    if (id in list) list.remove(id) else list.add(id)
}

@Composable
private fun SmallAction(text: String, color: Color, onClick: () -> Unit) {
    Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clickable { onClick() }.padding(horizontal = 6.dp, vertical = 4.dp))
}

@Composable
private fun ConfirmDialog(title: String, text: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val colors = LocalAppColors.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(Modifier.fillMaxWidth().background(colors.cardBackground, RoundedCornerShape(Radius.card)).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontSize = 18.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(text, fontSize = 14.sp, color = colors.textSecondary)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SmallAction("取消", colors.textSecondary, onCancel)
                Spacer(Modifier.width(16.dp))
                SmallAction("确定", colors.danger, onConfirm)
            }
        }
    }
}
