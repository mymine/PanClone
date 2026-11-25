package com.panclone.app.ui.screen.transfer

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import com.panclone.app.App
import com.panclone.app.data.model.TransferKind
import com.panclone.app.data.model.TransferState
import com.panclone.app.data.model.TransferTask
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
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
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 14.dp),
        )

        // iOS 分段控制器
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(colors.cardSecondary)
                .padding(2.dp),
        ) {
            listOf("下载", "上传", "已完成").forEachIndexed { i, label ->
                val selected = tab == i
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (selected) colors.cardBackground else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { tab = i }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) colors.textPrimary else colors.textSecondary,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        val list = when (tab) {
            0 -> downloading
            1 -> uploading
            else -> finished
        }

        if (list.isEmpty()) {
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("暂无任务", fontSize = 17.sp, color = colors.textSecondary)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.id }) { task ->
                    TaskCard(task)
                }
                item { Spacer(Modifier.height(120.dp)) }
            }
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
            .clip(RoundedCornerShape(Radius.card))
            .background(colors.cardBackground)
            .padding(14.dp),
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
                    when (task.state) {
                        TransferState.RUNNING -> "${formatSize(task.done)} / ${formatSize(task.size)}"
                        TransferState.PAUSED -> "已暂停"
                        TransferState.DONE -> "已完成 · ${formatSize(task.size)}"
                        TransferState.FAILED -> "失败：${task.error}"
                        TransferState.PENDING -> "等待中"
                    },
                    fontSize = 12.sp,
                    color = if (task.state == TransferState.FAILED) colors.danger else colors.textSecondary,
                )
            }
            when (task.state) {
                TransferState.RUNNING -> CircleBtn(Icons.Default.Pause) {
                    App.instance.transfers.pause(task.id)
                }
                TransferState.PAUSED, TransferState.FAILED -> CircleBtn(Icons.Default.PlayArrow) {
                    App.instance.transfers.resume(task.id)
                }
                TransferState.DONE -> Unit
                else -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = colors.accent,
                )
            }
            Spacer(Modifier.width(6.dp))
            CircleBtn(Icons.Default.Close, tint = colors.textTertiary) {
                App.instance.transfers.remove(task.id)
            }
        }
        if (task.state != TransferState.DONE) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { task.progress },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.separator.copy(alpha = 0.3f),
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
            .clip(RoundedCornerShape(16.dp))
            .background(colors.cardSecondary)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint ?: colors.accent, modifier = Modifier.size(16.dp))
    }
}
