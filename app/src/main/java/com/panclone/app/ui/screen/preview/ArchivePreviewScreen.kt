package com.panclone.app.ui.screen.preview

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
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

/** 压缩包内的一个节点：目录或文件 */
private data class ArcNode(
    val isDir: Boolean,
    val name: String,
    /** 包内完整路径（无前导斜杠） */
    val path: String,
    val size: Long,
    val supported: Boolean,
    val entry: ZipRemote.Entry?,
)

/** 由条目名推导目录结构：父目录路径 -> 该层子项（目录在前、按名排序） */
private fun buildTree(entries: List<ZipRemote.Entry>): Map<String, List<ArcNode>> {
    val dirs = LinkedHashSet<String>()
    val files = ArrayList<ArcNode>()

    entries.forEach { e ->
        val raw = e.name.replace('\\', '/').trimStart('/')
        if (raw.isEmpty()) return@forEach
        val segs = raw.trimEnd('/').split('/')
        if (e.isDir) {
            for (i in 1..segs.size) dirs += segs.take(i).joinToString("/")
            return@forEach
        }
        if (segs.last().isEmpty()) return@forEach
        for (i in 1 until segs.size) dirs += segs.take(i).joinToString("/")
        files += ArcNode(
            isDir = false,
            name = segs.last(),
            path = raw,
            size = e.size,
            supported = e.supported,
            entry = e,
        )
    }

    val map = LinkedHashMap<String, MutableList<ArcNode>>()
    dirs.forEach { d ->
        map.getOrPut(d.substringBeforeLast('/', "")) { ArrayList() }
            .add(ArcNode(true, d.substringAfterLast('/'), d, 0, true, null))
    }
    files.forEach { f ->
        map.getOrPut(f.path.substringBeforeLast('/', "")) { ArrayList() }.add(f)
    }
    map.values.forEach { list ->
        list.sortWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    }
    return map
}

/**
 * 压缩包预览：不下载整包，靠 Range 分片读 ZIP 中央目录拿到条目列表；
 * 支持像文件管理器一样逐级进入目录；勾选条目后按需逐块读取并解压到本地。
 */
@Composable
fun ArchivePreviewScreen(file: PanFile, onBack: () -> Unit) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    var reader by remember { mutableStateOf<ZipRemote?>(null) }
    var entries by remember { mutableStateOf<List<ZipRemote.Entry>?>(null) }
    var tree by remember { mutableStateOf<Map<String, List<ArcNode>>>(emptyMap()) }
    var currentPath by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var destRoot by remember { mutableStateOf(App.instance.session.downloadDir) }
    var showDirPicker by remember { mutableStateOf(false) }
    var extracting by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(0f) }

    val allFiles = remember(tree) { tree.values.flatten().filter { !it.isDir } }
    val fileCount = remember(entries) { entries?.count { !it.isDir } ?: 0 }
    val children = tree[currentPath].orEmpty()
    val currentFiles = children.filter { !it.isDir }

    // 在子目录里按系统返回键先上一级，而不是直接退出预览
    BackHandler(enabled = currentPath.isNotEmpty()) {
        currentPath = currentPath.substringBeforeLast('/', "")
    }

    LaunchedEffect(file.path) {
        loading = true
        error = ""
        val r = runCatching { App.instance.api.zipReader(file.path, file.size) }.getOrNull()
        if (r == null) {
            error = "拿不到下载直链，请确认账号已登录且文件未被限制"
        } else {
            reader = r
            runCatching { r.entries() }
                .onSuccess {
                    entries = it
                    tree = buildTree(it)
                }
                .onFailure { error = it.message ?: "读取压缩包目录失败" }
        }
        loading = false
    }

    fun selectDir(path: String) {
        selected = selected + allFiles.filter { it.path.startsWith("$path/") }.map { it.path }
    }

    fun startExtract() {
        val r = reader ?: return
        val picked = allFiles.filter { it.path in selected }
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
        val rootDir = destRoot.ifBlank {
            App.instance.session.downloadDir.ifBlank {
                File(ctx.getExternalFilesDir(null), "downloads").absolutePath
            }
        }
        val base = File(rootDir, file.name.substringBeforeLast('.').ifBlank { "压缩包解压" })
        extracting = true
        progress = 0f
        var ok = 0
        val fails = ArrayList<String>()
        App.instance.appScope.launch {
            picked.forEachIndexed { idx, f ->
                progressText = "${idx + 1}/${picked.size}  ${f.path}"
                progress = idx.toFloat() / picked.size
                val rel = f.path
                if (rel.split('/').any { it == ".." } || f.entry == null) {
                    fails += "${f.name}（路径非法）"
                } else {
                    val target = File(base, rel)
                    val err = runCatching { r.extract(f.entry!!, target) {} }.exceptionOrNull()
                    if (err == null) ok++ else fails += "${f.path}（${err.message}）"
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
            IconButton(onClick = {
                if (currentPath.isNotEmpty()) currentPath = currentPath.substringBeforeLast('/', "")
                else onBack()
            }) {
                Icon(Icons.Default.ArrowBack, "返回", tint = colors.textPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    if (currentPath.isEmpty()) file.name else currentPath.substringAfterLast('/'),
                    fontSize = 15.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        if (currentPath.isEmpty()) {
                            append("压缩包 · ")
                            append(formatSize(file.size))
                            if (fileCount > 0) append(" · $fileCount 个文件")
                        } else {
                            append("根目录 / ")
                            append(currentPath)
                        }
                    },
                    fontSize = 11.sp,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (currentFiles.isNotEmpty()) {
                val allHere = currentFiles.all { it.name in selected }
                Text(
                    if (allHere) "取消全选" else "全选",
                    fontSize = 13.sp,
                    color = colors.accent,
                    modifier = Modifier
                        .clickable {
                            selected = if (allHere) selected - currentFiles.map { it.path }.toSet()
                            else selected + currentFiles.map { it.path }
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
            children.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("这个文件夹是空的", fontSize = 14.sp, color = colors.textTertiary)
            }
            else -> LazyColumn(Modifier.weight(1f)) {
                items(children, key = { it.path }) { node ->
                    if (node.isDir) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { currentPath = node.path }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Folder, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                node.name,
                                fontSize = 14.sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "全选",
                                fontSize = 12.sp,
                                color = colors.accent,
                                modifier = Modifier
                                    .clickable { selectDir(node.path) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    } else {
                        val checked = node.path in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (checked) selected - node.path else selected + node.path
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(20.dp)
                                    .background(
                                        if (checked) colors.accent else colors.separator,
                                        RoundedCornerShape(10.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (checked) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        null,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                node.name,
                                fontSize = 14.sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                buildString {
                                    append(formatSize(node.size))
                                    if (!node.supported) append(" · 暂不支持")
                                },
                                fontSize = 11.sp,
                                color = if (!node.supported) colors.danger else colors.textTertiary,
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(110.dp)) }
            }
        }

        if (allFiles.isNotEmpty()) {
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
                Text(
                    "解压到：" + File(
                        destRoot.ifBlank {
                            App.instance.session.downloadDir.ifBlank {
                                File(ctx.getExternalFilesDir(null), "downloads").absolutePath
                            }
                        },
                        file.name.substringBeforeLast('.').ifBlank { "压缩包解压" },
                    ).absolutePath + "　更改",
                    fontSize = 11.sp,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showDirPicker = true }
                        .padding(bottom = 6.dp),
                )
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

    if (showDirPicker) {
        com.panclone.app.ui.components.LocalDirPickerDialog(
            title = "解压到哪个目录",
            initialDir = destRoot.ifBlank { App.instance.session.downloadDir },
            onDismiss = { showDirPicker = false },
            onPick = { picked ->
                destRoot = picked
                showDirPicker = false
            },
        )
    }
}
