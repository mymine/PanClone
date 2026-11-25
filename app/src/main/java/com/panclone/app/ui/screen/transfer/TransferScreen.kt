package com.panclone.app.ui.screen.transfer

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panclone.app.App
import com.panclone.app.data.model.TransferKind
import com.panclone.app.data.model.TransferState
import com.panclone.app.data.model.TransferTask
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
    val pager = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()

    val tabs = listOf("下载", "上传")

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
            val kind = if (page == 0) TransferKind.DOWNLOAD else TransferKind.UPLOAD
            val list = all.filter { it.kind == kind }
            TransferList(list)
        }
    }
}

@Composable
private fun TransferList(tasks: List<TransferTask>) {
    val colors = LocalAppColors.current
    val active = tasks.filter { it.state != TransferState.DONE }
    val done = tasks.filter { it.state == TransferState.DONE }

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

    LazyColumn(Modifier.fillMaxSize()) {
        if (active.isNotEmpty()) {
            item { GroupHead("进行中", active.size, active.count { it.state == TransferState.PAUSED }) }
            items(active, key = { it.id }) { TaskCard(it) }
        }
        if (done.isNotEmpty()) {
            item { GroupHead("已完成", done.size, 0) }
            items(done, key = { it.id }) { TaskCard(it) }
        }
        item { Spacer(Modifier.height(130.dp)) }
    }
}

@Composable
private fun GroupHead(title: String, count: Int, paused: Int) {
    val colors = LocalAppColors.current
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$title（$count）", fontSize = 13.sp, color = colors.textSecondary)
        if (paused > 0) {
            Text("  · $paused 个已暂停", fontSize = 12.sp, color = colors.textTertiary)
        }
    }
}

@Composable
private fun TaskCard(task: TransferTask) {
    val colors = LocalAppColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.cardBackground)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
            when (task.state) {
                TransferState.RUNNING -> CircleBtn(Icons.Default.Pause) {
                    App.instance.transfers.pause(task.id)
                }
                TransferState.PAUSED, TransferState.FAILED -> CircleBtn(Icons.Default.PlayArrow) {
                    App.instance.transfers.resume(task.id)
                }
                else -> Unit
            }
            Spacer(Modifier.width(6.dp))
            CircleBtn(Icons.Default.Close, tint = colors.textTertiary) {
                App.instance.transfers.remove(task.id)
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

private fun statusText(t: TransferTask): String = when (t.state) {
    TransferState.PENDING -> "等待中"
    TransferState.RUNNING -> "${formatSize(t.done)} / ${formatSize(t.size)}"
    TransferState.PAUSED -> "已暂停 · ${formatSize(t.done)} / ${formatSize(t.size)}"
    TransferState.DONE -> "已完成 · ${formatSize(t.size)}"
    TransferState.FAILED -> "失败：${t.error}"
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
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint ?: colors.accent, modifier = Modifier.size(17.dp))
    }
}
