package com.panclone.app.ui.screen.preview

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panclone.app.App
import com.panclone.app.data.ZipRemote
import com.panclone.app.data.model.PanFile
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.util.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 压缩包预览：不下载整包，靠 Range 分片读 ZIP 中央目录拿到条目列表；
 * 勾选条目后按需逐块读取并解压到本地下载目录。
 */
@Composable
fun ArchivePreviewScreen(file: PanFile, onBack: () -> Unit) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    var reader by remember { mutableStateOf<ZipRemote?>(null) }
    var entries by remember { mutableStateOf<List<ZipRemote.Entry>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var extracting by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(0f) }

    val files = entries?.filter { !it.isDir } ?: emptyList()

    LaunchedEffect(file.path) {
        loading = true
        error = ""
        val r = runCatching { App.instance.api.zipReader(file.path, file.size) }.getOrNull()
        if (r == null) {
            error = "拿不到下载直链，请确认账号已登录且文件未被限制"
        } else {
            reader = r
            runCatching { r.entries() }
                .onSuccess { entries = it }
                .onFailure { error = it.message ?: "读取压缩包目录失败" }
        }
        loading = false
    }

    fun startExtract() {
        val r = reader ?: return
        val picked = files.filter { it.name in selected }
        if (picked.isEmpty()) return
        if (!Environment.isExternalStorageManager()) {
            Toast.makeText(ctx, "请先授予「所有文件访问」权限再解压到本地", Toast.LENGTH_LONG).show()
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                        .setData(Uri.parse("package:com.panclone.app"))
                )
            }
            return
        }
        val base = File(
            App.instance.session.downloadDir.ifBlank {
                File(ctx.getExternalFilesDir(null), "downloads").absolutePath
            },
            file.name.substringBeforeLast('.').ifBlank { "压缩包解压" },
        )
        extracting = true
        progress = 0f
        var ok = 0
        val fails = ArrayList<String>()
        App.instance.appScope.launch {
            picked.forEachIndexed { idx, e ->
                progressText = "${idx + 1}/${picked.size}  ${e.name}"
                progress = idx.toFloat() / picked.size
                val rel = e.name.trimStart('/').replace('\\', '/')
                if (rel.split('/').any { it == ".." }) {
                    fails += "${e.name}（路径非法）"
                } else {
                    val target = File(base, rel)
                    val err = runCatching {
                        r.extract(e, target) {}
                    }.exceptionOrNull()
                    if (err == null) ok++ else fails += "${e.name}（${err.message}）"
                }
            }
            progress = 1f
            withContext(Dispatchers.Main) {
                extracting = false
                progressText = ""
                Toast.makeText(
                    ctx,
                    if (fails.isEmpty()) "已解压 $ok 个文件到 ${base.absolutePath}"
                    else "成功 $ok 个，失败 ${fails.size} 个：${fails.first()}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.pageBackground)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "返回", tint = colors.textPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    file.name,
                    fontSize = 15.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append("压缩包 · ")
                        append(formatSize(file.size))
                        entries?.let { append(" · ${files.size} 个文件") }
                    },
                    fontSize = 11.sp,
                    color = colors.textTertiary,
                )
            }
            if (files.isNotEmpty()) {
                Text(
                    if (selected.size == files.size) "取消全选" else "全选",
                    fontSize = 13.sp,
                    color = colors.accent,
                    modifier = Modifier
                        .clickable {
                            selected = if (selected.size == files.size) emptySet()
                            else files.map { it.name }.toSet()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("正在读取压缩包目录…", fontSize = 13.sp, color = colors.textTertiary)
                }
            }
            error.isNotBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(error, fontSize = 14.sp, color = colors.danger, modifier = Modifier.padding(24.dp))
            }
            files.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("压缩包里没有文件", fontSize = 14.sp, color = colors.textTertiary)
            }
            else -> LazyColumn(Modifier.weight(1f)) {
                items(files, key = { it.name }) { e ->
                    val checked = e.name in selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { selected = if (checked) selected - e.name else selected + e.name }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(20.dp)
                                .background(
                                    if (checked) colors.accent else Color.Transparent,
                                    RoundedCornerShape(10.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) Icon(Icons.Default.CheckCircle, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            else Box(
                                Modifier.size(20.dp).background(colors.separator, RoundedCornerShape(10.dp)),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                e.name.substringAfterLast('/'),
                                fontSize = 14.sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                buildString {
                                    e.name.substringBeforeLast('/', "").takeIf { it.isNotBlank() }?.let { append(it); append(" · ") }
                                    append(formatSize(e.size))
                                    if (!e.supported) append(" · 暂不支持")
                                },
                                fontSize = 11.sp,
                                color = if (!e.supported) colors.danger else colors.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(110.dp)) }
            }
        }

        if (files.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(colors.cardBackground)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                if (extracting) {
                    Text(progressText, fontSize = 11.sp, color = colors.textTertiary, maxLines = 1)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = colors.accent,
                        trackColor = colors.separator,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(
                            if (selected.isEmpty() || extracting) colors.separator else colors.accent,
                            RoundedCornerShape(12.dp),
                        )
                        .clickable(enabled = selected.isNotEmpty() && !extracting) { startExtract() },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (extracting) "解压中…" else "解压到本地（${selected.size}）",
                        fontSize = 14.sp,
                        color = if (selected.isEmpty() || extracting) colors.textTertiary else Color.White,
                    )
                }
            }
        }
    }
}
