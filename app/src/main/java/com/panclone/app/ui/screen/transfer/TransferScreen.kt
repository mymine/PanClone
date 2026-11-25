package com.panclone.app.ui.screen.transfer

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.panclone.app.App
import com.panclone.app.data.model.TransferKind
import com.panclone.app.data.model.TransferState
import com.panclone.app.data.model.TransferTask
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.util.formatSize

@Composable
fun TransferScreen() {
    var tab by remember { mutableIntStateOf(0) }
    val all by App.instance.transfers.tasks.collectAsState()
    val colors = LocalAppColors.current

    val downloading = all.filter { it.kind == TransferKind.DOWNLOAD && it.state != TransferState.DONE }
    val uploading = all.filter { it.kind == TransferKind.UPLOAD && it.state != TransferState.DONE }
    val finished = all.filter { it.state == TransferState.DONE }

    Column(Modifier.fillMaxSize()) {
        Text(
            "传输",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 8.dp),
        )
        TabRow(selectedTabIndex = tab) {
            listOf("下载", "上传", "已完成").forEachIndexed { i, label ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) })
            }
        }
        val list = when (tab) {
            0 -> downloading
            1 -> uploading
            else -> finished
        }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无任务", color = colors.textSecondary)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.id }) { task ->
                    TaskRow(task)
                }
                item {
                    if (tab == 2) {
                        TextButton(
                            onClick = { App.instance.transfers.clearFinished() },
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                        ) { Text("清空已完成") }
                    }
                    Spacer(Modifier.height(120.dp))
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: TransferTask) {
    val colors = LocalAppColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.cardBackground)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    task.name,
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when (task.state) {
                        TransferState.RUNNING -> "${formatSize(task.done)} / ${formatSize(task.size)}"
                        TransferState.PAUSED -> "已暂停"
                        TransferState.DONE -> "已完成 · ${formatSize(task.size)}"
                        TransferState.FAILED -> "失败：${task.error}"
                        TransferState.PENDING -> "等待中"
                    },
                    color = if (task.state == TransferState.FAILED) colors.danger else colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            when (task.state) {
                TransferState.RUNNING -> IconButton(onClick = { App.instance.transfers.pause(task.id) }) {
                    Icon(Icons.Default.Pause, "暂停", tint = colors.accent)
                }
                TransferState.PAUSED, TransferState.FAILED -> IconButton(onClick = { App.instance.transfers.resume(task.id) }) {
                    Icon(Icons.Default.PlayArrow, "继续", tint = colors.accent)
                }
                else -> Unit
            }
            IconButton(onClick = { App.instance.transfers.remove(task.id) }) {
                Icon(Icons.Default.Close, "移除", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
        if (task.state != TransferState.DONE) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { task.progress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
            )
        }
    }
}
