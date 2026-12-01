package com.panclone.app.ui.screen.shlink

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.panclone.app.App
import com.panclone.app.data.ShareLinkParser
import com.panclone.app.data.model.ShareFile
import com.panclone.app.ui.screen.files.iconResFor
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
import com.panclone.app.util.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 分享链接页：从剪贴板/输入框识别百度网盘分享链接（含提取码），
 * 校验后浏览分享目录树，支持勾选文件/子目录 → 转存到指定网盘目录 或 转存后再下载到本地。
 *
 * 链路对齐网页版：/s/1<surl> 页面抓 shareid+uk → /share/verify 换 randsk →
 * /share/list 列目录 → /share/transfer 转存 → 转存成功后从自己网盘 /api/list 取文件入下载队列。
 */
private data class ShareSession(
    val surl: String,
    val randsk: String,
    var shareId: Long,
    var uk: Long,
    var bdstoken: String,
)

private enum class Phase { INPUT, BROWSE }

@Composable
fun ShareLinkScreen(
    onClose: () -> Unit,
    onTransferDone: () -> Unit = {},
) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = App.instance.api
    val transfers = App.instance.transfers

    var text by remember { mutableStateOf("") }
    var pwd by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf(Phase.INPUT) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var session by remember { mutableStateOf<ShareSession?>(null) }

    var dir by remember { mutableStateOf("/") }
    var items by remember { mutableStateOf(emptyList<ShareFile>()) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var showDirPicker by remember { mutableStateOf(false) }
    var loadingList by remember { mutableStateOf(false) }
    // 目录浏览历史（路径 + 该层列表）。返回上一级只做本地回退，绝不再请求接口，
    // 避免 share/list 偶发 errno=2「啊哦，链接出错了」把返回操作卡住。
    val dirHistory = remember { mutableStateListOf<Pair<String, List<ShareFile>>>() }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

    fun fillFrom(raw: String): Boolean {
        val p = ShareLinkParser.parse(raw) ?: return false
        text = "https://pan.baidu.com/s/1${p.surl}"
        if (p.pwd.isNotBlank()) pwd = p.pwd
        return true
    }

    fun readClipboard(): String = runCatching {
        val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
        cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
    }.getOrNull().orEmpty()

    // 进入页面先读剪贴板；Android 10+ 前台可读，读不到就静默
    LaunchedEffect(Unit) {
        val raw = readClipboard()
        if (raw.isNotBlank()) fillFrom(raw)
    }

    /** 本地回退一层；历史为空返回 false，交给调用方决定是否重新请求。 */
    fun popDir(): Boolean {
        if (dirHistory.isEmpty()) return false
        val (path, list) = dirHistory.removeAt(dirHistory.lastIndex)
        dir = path
        items = list
        selected = emptySet()
        return true
    }

    suspend fun loadDir(path: String, s: ShareSession): String {
        var page = 1
        val acc = mutableListOf<ShareFile>()
        while (true) {
            val resp = if (path == "/") {
                val root = api.shareListRoot(s.surl, page, 100, s.bdstoken, s.randsk)
                if (root.errno != 0 && s.shareId > 0) {
                    api.shareListDir(s.uk, s.shareId, "/", page, 100, s.bdstoken, s.randsk, s.surl)
                } else {
                    root
                }
            } else {
                api.shareListDir(s.uk, s.shareId, path, page, 100, s.bdstoken, s.randsk, s.surl)
            }
            if (resp.errno != 0) {
                return api.shareErrnoMessage(resp.errno, resp.message)
                    .ifBlank { "读取分享目录失败（${resp.errno}）" }
            }
            if (resp.shareId > 0) s.shareId = resp.shareId
            if (resp.uk > 0) s.uk = resp.uk
            val got = resp.list.filter { it.name.isNotBlank() }
            acc += got
            if (got.size < 100) break
            page++
            if (page > 200) break
        }
        val sorted = acc.sortedWith(
            compareByDescending<ShareFile> { it.isDirectory }.thenBy { it.name.lowercase() },
        )
        items = sorted
        dir = path
        selected = emptySet()
        return ""
    }

    fun submit() {
        val parsed = ShareLinkParser.parse(text)
        if (parsed == null) {
            error = "没有识别到有效的百度网盘分享链接"
            return
        }
        val finalPwd = parsed.pwd.ifBlank { pwd.trim() }
        error = ""
        busy = true
        dirHistory.clear()
        scope.launch {
            val pageInfo = api.sharePageInfo(parsed.surl)
            var token = pageInfo.bdstoken
            if (token.isBlank()) token = runCatching { api.bdstoken() }.getOrDefault("")
            if (pageInfo.shareId <= 0 || pageInfo.uk <= 0) {
                withContext(Dispatchers.Main) {
                    error = "没能读到分享信息：链接可能已失效，或需要登录后再试"
                    toast(error)
                    busy = false
                }
                return@launch
            }
            var randsk = ""
            if (finalPwd.isNotBlank()) {
                val v = api.shareVerify(pageInfo.shareId, pageInfo.uk, finalPwd, token, parsed.surl)
                if (v.errno != 0 || v.randsk.isBlank()) {
                    withContext(Dispatchers.Main) {
                        error = v.message.ifBlank { "提取码校验失败（${v.errno}）" }
                        toast(error)
                        busy = false
                    }
                    return@launch
                }
                randsk = v.randsk
            }
            val s = ShareSession(parsed.surl, randsk, pageInfo.shareId, pageInfo.uk, token)
            val msg = loadDir("/", s)
            withContext(Dispatchers.Main) {
                busy = false
                if (msg.isNotBlank()) {
                    error = msg
                    toast(msg)
                } else {
                    session = s
                    phase = Phase.BROWSE
                }
            }
        }
    }

    /** 转存：把选中的 fs_id（文件或整个目录）转到指定网盘目录 */
    fun doTransfer(dest: String) {
        val s = session ?: return
        if (selected.isEmpty()) { toast("请先勾选要转存的内容"); return }
        busy = true
        val count = selected.size
        scope.launch {
            val resp = api.shareTransfer(
                shareId = s.shareId,
                uk = s.uk,
                fsIds = selected.toList(),
                dest = dest,
                bdstoken = s.bdstoken,
                randsk = s.randsk,
                surl = s.surl,
            )
            withContext(Dispatchers.Main) {
                busy = false
                if (resp.errno == 0) {
                    error = ""
                    toast("已转存 $count 项到 $dest")
                    onTransferDone()
                    selected = emptySet()
                } else {
                    val m = api.shareErrnoMessage(resp.errno, resp.showMsg)
                    error = m
                    toast("转存失败：$m")
                }
            }
        }
    }

    /**
     * 下载：先转存到网盘临时目录 /分享下载/<时间戳>，再从自己网盘把内容递归加入下载队列。
     * 不走分享直链——分享直链对 Cookie/签名很敏感，实测容易失败。
     */
    fun doDownload() {
        val s = session ?: return
        if (selected.isEmpty()) { toast("请先勾选要下载的内容"); return }
        val baseDir = File(
            App.instance.session.downloadDir.ifBlank {
                File(ctx.getExternalFilesDir(null), "downloads").absolutePath
            },
            "分享下载",
        )
        if (!baseDir.exists()) baseDir.mkdirs()
        busy = true
        scope.launch {
            val rootName = "分享下载"
            runCatching { api.createFolder("/", rootName) }
            val stamp = SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
            val mk = api.createFolder("/$rootName", stamp)
            if (mk.errno != 0 && mk.errno != -8) {
                withContext(Dispatchers.Main) {
                    busy = false
                    error = "创建网盘临时目录失败（${mk.errno}）"
                    toast(error)
                }
                return@launch
            }
            val staging = "/$rootName/$stamp"
            val tr = api.shareTransfer(
                shareId = s.shareId,
                uk = s.uk,
                fsIds = selected.toList(),
                dest = staging,
                bdstoken = s.bdstoken,
                randsk = s.randsk,
                surl = s.surl,
            )
            if (tr.errno != 0) {
                val m = api.shareErrnoMessage(tr.errno, tr.showMsg)
                withContext(Dispatchers.Main) {
                    busy = false
                    error = m
                    toast("转存失败：$m")
                }
                return@launch
            }

            var files = 0
            var failed = 0

            suspend fun walk(remote: String, localDir: File) {
                var page = 1
                while (true) {
                    val r = api.list(remote, page = page, num = 200)
                    if (r.errno != 0) { failed++; return }
                    for (f in r.list) {
                        if (f.isDirectory) {
                            walk(f.path, File(localDir, safeName(f.name)))
                        } else {
                            if (!localDir.exists()) localDir.mkdirs()
                            transfers.addDownload(
                                name = f.name,
                                remotePath = f.path,
                                fsId = f.fsId,
                                size = f.size,
                                localDir = localDir,
                                thumb = "",
                                queue = true,
                            )
                            files++
                        }
                    }
                    if (r.list.size < 200) break
                    page++
                    if (page > 200) break
                }
            }

            walk(staging, baseDir)

            withContext(Dispatchers.Main) {
                busy = false
                selected = emptySet()
                val msg = when {
                    files == 0 -> "转存成功，但从网盘读取文件失败（${failed} 个目录异常）"
                    failed > 0 -> "已加入 $files 个文件，$failed 个目录读取失败"
                    else -> "已加入下载队列：$files 个文件（网盘暂存在 $staging）"
                }
                toast(msg)
                if (files == 0) error = msg
            }
        }
    }

    val s = session
    BackHandler(enabled = true) {
        when {
            phase == Phase.BROWSE && s != null && dir != "/" -> {
                if (!popDir()) {
                    val parent = dir.substringBeforeLast('/').ifEmpty { "/" }
                    scope.launch {
                        loadingList = true
                        val msg = loadDir(parent, s)
                        loadingList = false
                        if (msg.isNotBlank()) toast(msg)
                    }
                }
            }
            else -> onClose()
        }
    }

    Column(Modifier.fillMaxSize().background(colors.pageBackground).statusBarsPadding()) {
        // 顶栏
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Close, "关闭", tint = colors.textSecondary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(4.dp))
            Text(
                if (phase == Phase.INPUT) "分享链接" else "分享内容",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            Spacer(Modifier.weight(1f))
            if (busy) CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        }

        if (busy) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(colors.separator)) {
                androidx.compose.material3.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = colors.accent,
                    trackColor = Color.Transparent,
                )
            }
        }

        if (phase == Phase.INPUT) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "支持带提取码的链接，例如\nhttps://pan.baidu.com/s/1xxxx 提取码:abcd",
                    fontSize = 12.sp,
                    color = colors.textTertiary,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(14.dp))

                InputBox(
                    value = text,
                    placeholder = "粘贴分享链接",
                    onValueChange = { text = it },
                    singleLine = false,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        InputBox(
                            value = pwd,
                            placeholder = "提取码（无密码可留空）",
                            onValueChange = { pwd = it.filter { c -> c.isLetterOrDigit() }.take(4) },
                            singleLine = true,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .height(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.cardSecondary)
                            .clickable {
                                val raw = readClipboard()
                                if (raw.isNotBlank() && fillFrom(raw)) toast("已从剪贴板识别") else toast("剪贴板里没有分享链接")
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("读取剪贴板", fontSize = 13.sp, color = colors.accent)
                    }
                }

                if (error.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(error, fontSize = 13.sp, color = colors.danger)
                }

                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (busy) colors.accent.copy(alpha = 0.5f) else colors.accent)
                        .clickable(enabled = !busy) { submit() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("打开分享", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
            return@Column
        }

        // 浏览状态
        if (s != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(dir, fontSize = 12.sp, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f))
                Text(
                    if (selected.isEmpty()) "全选" else "已选 ${selected.size}",
                    fontSize = 13.sp,
                    color = colors.accent,
                    modifier = Modifier
                        .clickable {
                            selected = if (selected.isEmpty()) items.map { it.fsId }.toSet() else emptySet()
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            if (loadingList) {
                Box(Modifier.fillMaxWidth().padding(vertical = 30.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                }
            }

            LazyColumn(Modifier.weight(1f)) {
                if (dir != "/") {
                    item(key = "up") {
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                if (!popDir()) {
                                    val parent = dir.substringBeforeLast('/').ifEmpty { "/" }
                                    scope.launch {
                                        loadingList = true
                                        val msg = loadDir(parent, s ?: return@launch)
                                        loadingList = false
                                        if (msg.isNotBlank()) toast(msg)
                                    }
                                }
                            }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("..（返回上一级）", fontSize = 14.sp, color = colors.textSecondary)
                        }
                    }
                }
                items(items, key = { it.fsId }) { item ->
                    ShareRow(
                        item = item,
                        checked = item.fsId in selected,
                        onToggle = {
                            selected = if (item.fsId in selected) selected - item.fsId else selected + item.fsId
                        },
                        onEnter = {
                            if (item.isDirectory) {
                                scope.launch {
                                    loadingList = true
                                    val here = dir to items
                                    val msg = loadDir(item.path.ifBlank { "/${item.name}" }, s ?: return@launch)
                                    if (msg.isBlank()) dirHistory.add(here)
                                    loadingList = false
                                    if (msg.isNotBlank()) toast(msg)
                                }
                            } else {
                                selected = if (item.fsId in selected) selected - item.fsId else selected + item.fsId
                            }
                        },
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }

            // 错误提示放按钮上方，避免被全局底栏压住
            if (error.isNotBlank()) {
                Text(
                    error,
                    fontSize = 12.sp,
                    color = colors.danger,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    // 底部操作按钮要抬到全局底栏（LiquidGlassTabBar）之上，否则会被遮挡
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActionButton(
                    label = "转存到网盘",
                    filled = true,
                    enabled = selected.isNotEmpty() && !busy,
                    modifier = Modifier.weight(1f),
                ) { showDirPicker = true }
                ActionButton(
                    label = "下载到本地",
                    filled = false,
                    enabled = selected.isNotEmpty() && !busy,
                    modifier = Modifier.weight(1f),
                ) { doDownload() }
            }
        }
    }

    if (showDirPicker) {
        RemoteDirPicker(
            title = "转存到",
            startPath = "/",
            onDismiss = { showDirPicker = false },
            onPick = { dest ->
                showDirPicker = false
                doTransfer(dest)
            },
        )
    }
}

private fun safeName(name: String): String =
    name.replace('/', '_').replace('\\', '_').trim().ifBlank { "未命名" }

@Composable
private fun InputBox(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean,
) {
    val colors = LocalAppColors.current
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.cardBackground)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 14.sp, color = colors.textTertiary)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = TextStyle(fontSize = 14.sp, color = colors.textPrimary, lineHeight = 20.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Done else ImeAction.Default),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ShareRow(
    item: ShareFile,
    checked: Boolean,
    onToggle: () -> Unit,
    onEnter: () -> Unit,
) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (checked) colors.accent.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onEnter)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) colors.accent else Color.Transparent)
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
            else Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(colors.cardSecondary)
                    .border(1.dp, colors.textTertiary.copy(alpha = 0.55f), CircleShape),
            )
        }
        Spacer(Modifier.width(10.dp))
        Icon(
            painter = painterResource(
                id = iconResFor(
                    com.panclone.app.data.model.PanFile(
                        name = item.name,
                        isDir = if (item.isDirectory) 1 else 0,
                        category = item.category,
                    )
                )
            ),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, fontSize = 14.sp, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                if (item.isDirectory) "文件夹" else formatSize(item.size),
                fontSize = 11.sp,
                color = colors.textSecondary,
            )
        }
        if (item.isDirectory) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ActionButton(
    label: String,
    filled: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    Box(
        modifier
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    filled && enabled -> colors.accent
                    filled -> colors.accent.copy(alpha = 0.4f)
                    else -> colors.cardSecondary
                }
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = when {
                filled -> Color.White
                enabled -> colors.textPrimary
                else -> colors.textTertiary
            },
        )
    }
}

/** 网盘目录选择：逐级进入，选「使用此文件夹」作为转存目标 */
@Composable
private fun RemoteDirPicker(
    title: String,
    startPath: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val colors = LocalAppColors.current
    var path by remember { mutableStateOf(startPath.ifBlank { "/" }) }
    var dirs by remember { mutableStateOf(emptyList<String>()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(path) {
        loading = true
        val r = runCatching { App.instance.api.list(path, page = 1, num = 200) }.getOrNull()
        dirs = r?.list?.filter { it.isDirectory }?.map { it.name }?.sortedBy { it.lowercase() } ?: emptyList()
        loading = false
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 540.dp)
                .clip(RoundedCornerShape(Radius.card))
                .background(colors.cardBackground)
                .padding(16.dp),
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Spacer(Modifier.height(6.dp))
            Text(path, fontSize = 12.sp, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.weight(1f)) {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (path != "/") {
                            item(key = "up") {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            path = path.substringBeforeLast('/').ifEmpty { "/" }
                                        }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("..（上一级）", fontSize = 14.sp, color = colors.textSecondary)
                                }
                            }
                        }
                        items(dirs, key = { it }) { name ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        path = if (path == "/") "/$name" else "$path/$name"
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(com.panclone.app.R.drawable.fitype_icon_tsbg_folder),
                                    contentDescription = null,
                                    tint = Color.Unspecified,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(name, fontSize = 14.sp, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (dirs.isEmpty()) {
                            item(key = "empty") {
                                Text("没有子文件夹", fontSize = 13.sp, color = colors.textTertiary)
                            }
                        }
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
                    "转存到此处",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.accent,
                    modifier = Modifier.clickable { onPick(path) }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
