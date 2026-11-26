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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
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
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.model.ShareRecord
import com.panclone.app.data.repo.FileRepository
import com.panclone.app.ui.screen.files.iconResFor
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val shareDateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)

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
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = colors.textPrimary) }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (selectMode) "已选择 ${selected.size} 项" else "分享记录",
                        color = colors.textPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!selectMode) Text("已创建的分享链接", color = colors.textTertiary, fontSize = 11.sp)
                }
                if (!selectMode) {
                    IconButton(onClick = { scope.launch { load() } }) { Icon(Icons.Default.Refresh, "刷新", tint = colors.accent) }
                    ShareTextAction("全部取消", colors.danger) {
                        if (items.isNotEmpty()) {
                            selected.clear(); selected.addAll(items.map { it.shareId }); confirmCancel = true
                        }
                    }
                }
            }

            if (selectMode) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ShareTextAction("全选", colors.accent) {
                        if (selected.size == items.size) selected.clear()
                        else { selected.clear(); selected.addAll(items.map { it.shareId }) }
                    }
                    ShareTextAction("取消分享", colors.danger) { confirmCancel = true }
                    Spacer(Modifier.weight(1f))
                    ShareTextAction("取消", colors.textSecondary) { selectMode = false; selected.clear() }
                }
            }

            when {
                loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = colors.accent) }
                error.isNotBlank() && items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error, color = colors.danger, fontSize = 14.sp)
                        Spacer(Modifier.height(10.dp))
                        ShareTextAction("重试", colors.accent) { scope.launch { load() } }
                    }
                }
                items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text("暂无分享记录", color = colors.textSecondary, fontSize = 15.sp)
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    itemsIndexed(items, key = { _, it -> it.shareId }) { _, item ->
                        val checked = item.shareId in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radius.card))
                                .background(if (checked) colors.accent.copy(alpha = 0.10f) else colors.cardBackground)
                                .combinedClickable(
                                    onClick = { if (selectMode) toggle(selected, item.shareId) },
                                    onLongClick = {
                                        selectMode = true
                                        if (item.shareId !in selected) selected.add(item.shareId)
                                    },
                                )
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectMode) {
                                androidx.compose.material3.Checkbox(
                                    checked = checked,
                                    onCheckedChange = { toggle(selected, item.shareId) },
                                    colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = colors.accent),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(
                                    iconResFor(PanFile(name = item.fileName, category = item.typicalCategory))
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(38.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.fileName.ifBlank { item.typicalPath },
                                    color = colors.textPrimary,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        item.shortlink,
                                        color = colors.textSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (item.passwd.isNotBlank()) {
                                        Spacer(Modifier.width(6.dp))
                                        Text("提取码:${item.passwd}", color = colors.accent, fontSize = 11.sp, maxLines = 1)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${item.vCnt} 次浏览 · ${shareExpireText(item)}",
                                        color = colors.textTertiary,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    ShareExpireChip(shareExpireShort(item))
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = { copy(fullShareText(item), "链接和提取码") }) {
                                Icon(Icons.Default.ContentCopy, "复制链接和提取码", tint = colors.accent, modifier = Modifier.size(20.dp))
                            }
                            if (!selectMode) ShareTextAction("取消", colors.danger) {
                                selected.clear(); selected.add(item.shareId); confirmCancel = true
                            }
                        }
                    }
                    item { Spacer(Modifier.height(110.dp)) }
                }
            }
        }

        if (confirmCancel) {
            ShareConfirmDialog(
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

private fun fullShareText(item: ShareRecord): String =
    if (item.passwd.isBlank()) item.shortlink else "${item.shortlink} 提取码:${item.passwd}"

private fun shareExpireText(item: ShareRecord): String = when {
    item.expiredType == 1 || item.expiredTime <= 0 -> "永久有效"
    item.lastExpireTime > 0 -> "到期 " + shareDateFmt.format(Date(item.lastExpireTime * 1000))
    else -> "${item.expiredType} 天有效"
}

private fun shareExpireShort(item: ShareRecord): String = when {
    item.expiredType == 1 || item.expiredTime <= 0 -> "永久"
    item.lastExpireTime > 0 -> "到期 " + shareDateFmt.format(Date(item.lastExpireTime * 1000))
    else -> "${item.expiredType} 天"
}

private fun toggle(list: androidx.compose.runtime.snapshots.SnapshotStateList<Long>, id: Long) {
    if (id in list) list.remove(id) else list.add(id)
}

@Composable
private fun ShareTextAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text,
        color = color,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.clickable { onClick() }.padding(horizontal = 5.dp, vertical = 5.dp),
    )
}

@Composable
private fun ShareExpireChip(text: String) {
    val colors = LocalAppColors.current
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.accent.copy(alpha = 0.10f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(text, color = colors.accent, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun ShareConfirmDialog(title: String, text: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val colors = LocalAppColors.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            Modifier.fillMaxWidth().background(colors.cardBackground, RoundedCornerShape(Radius.card)).padding(20.dp),
            horizontalAlignment =Alignment.CenterHorizontally,
        ) {
            Text(title, fontSize = 18.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(text, fontSize = 14.sp, color = colors.textSecondary)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ShareTextAction("取消", colors.textSecondary, onCancel)
                Spacer(Modifier.width(16.dp))
                ShareTextAction("确定", colors.danger, onConfirm)
            }
        }
    }
}
