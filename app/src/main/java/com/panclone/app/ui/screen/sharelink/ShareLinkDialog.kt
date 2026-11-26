package com.panclone.app.ui.screen.sharelink

import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.panclone.app.data.ShareLinkRequest
import com.panclone.app.data.repo.SharedFile
import com.panclone.app.ui.screen.files.DirPickerDialog
import com.panclone.app.ui.screen.files.iconResFor
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.util.formatSize

/**
 * 分享链接弹窗：居中卡片、白底、克制的圆角与边线，不做悬浮玻璃和渐变。
 * 打开即解析目录，选中文件后原地显示“转存到 / 下载”，转存路径用现有目录选择器。
 */
@Composable
fun ShareLinkDialog(
    request: ShareLinkRequest,
    onDismiss: () -> Unit,
    vm: ShareLinkViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    val colors = LocalAppColors.current
    val context = LocalContext.current

    LaunchedEffect(request) { vm.open(request) }
    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            Toast.makeText(context, state.message, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .imePadding()
                    .heightIn(max = 600.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.cardBackground)
                    .clickable(enabled = false) {}
                    .padding(vertical = 6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (state.page?.directory.isNullOrBlank()) "网盘分享" else "分享文件",
                            color = colors.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            buildString {
                                if (!state.page?.directory.isNullOrBlank()) append(state.page?.directory)
                                if (request.password.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append("提取码 ${request.password}")
                                }
                            }.ifBlank { request.url },
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if ((state.page?.directory ?: "").isNotBlank()) {
                        IconButton(onClick = { vm.goUp() }) {
                            Icon(Icons.Default.ArrowBack, "上一级", tint = colors.textSecondary)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "关闭", tint = colors.textSecondary)
                    }
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .height(0.5.dp)
                        .background(colors.separator),
                )

                when {
                    state.loading && state.page == null -> Box(
                        Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp) }

                    state.error.isNotBlank() -> Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(state.error, color = colors.danger, fontSize = 13.sp)
                        Spacer(Modifier.height(12.dp))
                        Text("关闭", color = colors.accent, modifier = Modifier.clickable(onClick = onDismiss))
                    }

                    else -> {
                        LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 420.dp)) {
                            items(state.page?.files.orEmpty(), key = { it.fsId }) { file ->
                                ShareRow(
                                    file = file,
                                    selected = file.fsId in state.selected,
                                    onClick = {
                                        if (file.isDirectory && state.selected.isEmpty()) vm.enter(file)
                                        else vm.toggle(file)
                                    },
                                )
                            }
                            if (state.page?.files.isNullOrEmpty()) {
                                item {
                                    Box(
                                        Modifier.fillMaxWidth().padding(30.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("分享里没有内容", color = colors.textSecondary, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                        if (state.selected.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                DialogAction("下载", Icons.Default.Download) {
                                    if (!android.os.Environment.isExternalStorageManager()) {
                                        context.startActivity(
                                            android.content.Intent(
                                                android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                                android.net.Uri.parse("package:${context.packageName}"),
                                            ),
                                        )
                                        Toast.makeText(context, "请授予所有文件访问权限后重试", Toast.LENGTH_LONG).show()
                                    } else vm.downloadSelected()
                                }
                                DialogAction("转存到", Icons.Default.SaveAlt, vm::openDestination)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (state.pickingDestination) {
        DirPickerDialog(
            title = "转存到",
            count = state.selected.size,
            onDismiss = vm::closeDestination,
            onPick = { path ->
                vm.transfer(path)
                onDismiss()
            },
        )
    }
}

@Composable
private fun ShareRow(file: SharedFile, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (selected) colors.accent.copy(alpha = 0.10f) else Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val thumb = file.thumbs?.let { listOf(it.url3, it.url2, it.url1).firstOrNull(String::isNotBlank) }
        if (thumb != null && !file.isDirectory) {
            AsyncImage(
                model = thumb,
                contentDescription = null,
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)),
            )
        } else {
            Icon(
                painter = painterResource(iconResFor(file.asPanFile())),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                file.name,
                color = colors.textPrimary,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (file.isDirectory) "文件夹" else formatSize(file.size),
                color = colors.textSecondary,
                fontSize = 11.sp,
            )
        }
        if (selected) {
            Box(
                Modifier.size(20.dp).clip(CircleShape).background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        } else if (file.isDirectory) {
            Icon(Icons.Default.Folder, null, tint = colors.textTertiary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DialogAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .weight(1f)
            .height(42.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(colors.accent.copy(alpha = 0.10f))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, tint = colors.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = colors.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
