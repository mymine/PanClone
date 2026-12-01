package com.panclone.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.panclone.app.App
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
import java.io.File

/** 本机目录选择器：逐级进入子目录，最终返回一个可写路径。 */
@Composable
fun LocalDirPickerDialog(
    title: String = "选择目录",
    initialDir: String = "",
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val colors = LocalAppColors.current
    val defaultDir = android.os.Environment.getExternalStorageDirectory().absolutePath
    var current by remember {
        mutableStateOf(
            initialDir.ifBlank { defaultDir }.let { p ->
                if (File(p).isDirectory) p else defaultDir
            }
        )
    }
    val children = remember(current) {
        runCatching {
            File(current).listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") && it.canRead() }
                ?.sortedBy { it.name.lowercase() }
                ?: emptyList()
        }.getOrDefault(emptyList())
    }
    val parent = remember(current) { File(current).parentFile }
    val hasAllFiles = remember { android.os.Environment.isExternalStorageManager() }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(Radius.card))
                .background(colors.cardBackground)
                .padding(16.dp),
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
                current,
                fontSize = 12.sp,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!hasAllFiles) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "未授予「所有文件访问」权限，可能看不到或无法写入部分目录",
                    fontSize = 11.sp,
                    color = colors.danger,
                    modifier = Modifier.clickable {
                        runCatching {
                            App.instance.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    android.net.Uri.parse("package:${App.instance.packageName}"),
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f)) {
                if (parent != null) {
                    item(key = "..") {
                        LocalDirRow("..（上一级）") { current = parent.absolutePath }
                    }
                }
                items(children, key = { it.absolutePath }) { d ->
                    LocalDirRow(d.name) { current = d.absolutePath }
                }
                if (children.isEmpty() && parent == null) {
                    item(key = "empty") {
                        Text("没有可访问的子文件夹", fontSize = 13.sp, color = colors.textTertiary)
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
                    "使用此文件夹",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.accent,
                    modifier = Modifier.clickable { onPick(current) }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun LocalDirRow(name: String, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Text(
        name,
        fontSize = 14.sp,
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 11.dp),
    )
}
