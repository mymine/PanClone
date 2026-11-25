package com.panclone.app.ui.screen.files

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.panclone.app.data.model.PanFile
import com.panclone.app.ui.ios.Ios26Action
import com.panclone.app.ui.ios.Ios26ActionSheet
import com.panclone.app.ui.ios.Ios26AlertDialog
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius
import com.panclone.app.util.formatSize
import com.panclone.app.util.formatTime

/**
 * 文件页（移植 PanNative 规格）
 *
 * 自上而下：搜索/排序行 → 路径(breadcrumb) → 列表(平铺/网格) → 底部悬浮工具栏
 * 交互：点文件夹进入 / 点文件预览 / 长按文件夹弹菜单 / 长按文件进多选
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    onOpenFile: (PanFile) -> Unit,
    onLogout: () -> Unit,
) {
    val vm: FilesViewModel = viewModel()
    val state by vm.state.collectAsState()
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    var renameTarget by remember { mutableStateOf<PanFile?>(null) }
    var deleteTargets by remember { mutableStateOf<List<PanFile>>(emptyList()) }
    var showSort by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<PanFile?>(null) }
    var keyword by remember { mutableStateOf("") }

    // 列表内容的独立捕获层：顶栏与 FAB 采样它做真模糊（覆盖层在捕获框之外，无自引用）
    val listBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()

    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            Toast.makeText(ctx, state.message, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    // 返回（PanNative 逻辑）：键盘开着→系统收起；多选→取消；搜索→退出；子目录→上级
    BackHandler(enabled = state.selectMode || state.path != "/" || state.searching) {
        when {
            state.selectMode -> vm.cancelSelect()
            state.searching -> { keyword = ""; focusManager.clearFocus(); vm.setSearching(false) }
            state.path != "/" -> vm.goUp()
        }
    }

    // 键盘收起后清除焦点，搜索框里不再留闪烁的光标
    val imeBottom = WindowInsets.ime
        .getBottom(androidx.compose.ui.platform.LocalDensity.current)
    LaunchedEffect(imeBottom) {
        if (imeBottom == 0 && state.searching) focusManager.clearFocus()
    }

    Box(Modifier.fillMaxSize()) {

        // ===== 捕获层：列表铺满全屏（顶部留给悬浮栏），滑动时从顶栏下方穿过 =====
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(listBackdrop)
        ) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
                }
                state.error.isNotBlank() -> ErrorView(state.error) { vm.refresh() }
                state.empty -> Box(Modifier.fillMaxSize()) {
                    EmptyView(state.searching, state.keyword)
                }
                state.viewMode == ViewMode.LIST -> LazyColumn(Modifier.fillMaxSize()) {
                    item { Spacer(Modifier.height(128.dp)) }
                    itemsIndexed(state.items, key = { _, f -> f.fsId }) { i, f ->
                        FileRow(
                            file = f,
                            selected = f.fsId in state.selected,
                            selecting = state.selectMode,
                            isFirst = i == 0,
                            isLast = i == state.items.lastIndex,
                            onClick = {
                                if (state.selectMode) vm.toggleSelect(f)
                                else if (f.isDirectory) vm.enter(f)
                                else onOpenFile(f)
                            },
                            onLongClick = {
                                if (f.isDirectory && !state.selectMode) actionTarget = f
                                else if (!state.selectMode) vm.beginSelect(f)
                            },
                            onMore = { actionTarget = f },
                        )
                    }
                    item { Spacer(Modifier.height(160.dp)) }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                ) {
                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(4) }) {
                        Spacer(Modifier.height(120.dp))
                    }
                    items(state.items, key = { it.fsId }) { f ->
                        FileGridCell(
                            file = f,
                            selected = f.fsId in state.selected,
                            onClick = {
                                if (state.selectMode) vm.toggleSelect(f)
                                else if (f.isDirectory) vm.enter(f)
                                else onOpenFile(f)
                            },
                            onLongClick = {
                                if (f.isDirectory && !state.selectMode) actionTarget = f
                                else if (!state.selectMode) vm.beginSelect(f)
                            },
                        )
                    }
                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(4) }) {
                        Spacer(Modifier.height(160.dp))
                    }
                }
            }
        }

        // ===== 悬浮顶栏：与底栏同款毛玻璃，延伸进状态栏 =====
        Box(
            Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
        ) {
            com.panclone.app.ui.components.TopFadeBlur(
                backdrop = listBackdrop,
                modifier = Modifier.matchParentSize(),
            )
            Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                // 搜索 + 视图 + 排序
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.cardBackground)
                            .border(0.7.dp, colors.separator, RoundedCornerShape(20.dp)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Search, null, tint = colors.textSecondary,
                            modifier = Modifier.padding(start = 12.dp).size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        androidx.compose.foundation.text.BasicTextField(
                            value = keyword,
                            onValueChange = { keyword = it; vm.search(it) },
                            modifier = Modifier.weight(1f).padding(vertical = 11.dp),
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontSize = 14.sp,
                                color = colors.textPrimary,
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accent),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                            ),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onSearch = { focusManager.clearFocus() },
                            ),
                            decorationBox = { inner ->
                                Box {
                                    if (keyword.isEmpty()) {
                                        Text("搜索", fontSize = 14.sp, color = colors.textTertiary)
                                    }
                                    inner()
                                }
                            },
                        )
                        if (keyword.isNotEmpty()) {
                            Icon(
                                Icons.Default.Close, "清除", tint = colors.textTertiary,
                                modifier = Modifier.padding(end = 12.dp).size(16.dp)
                                    .clickable { keyword = ""; vm.setSearching(false) },
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    // 视图切换（带底的可点块）
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(colors.cardBackground)
                            .clickable { vm.toggleView() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (state.viewMode == ViewMode.LIST) Icons.Outlined.GridView else Icons.Outlined.ViewList,
                            "切换视图", tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    // 排序
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(colors.cardBackground)
                            .clickable { showSort = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Sort, "排序", tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // 路径面包屑
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    state.crumbs.forEachIndexed { i, c ->
                        if (i > 0) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                                tint = colors.textTertiary, modifier = Modifier.size(14.dp),
                            )
                        }
                        val last = i == state.crumbs.lastIndex
                        Text(
                            c.name,
                            fontSize = 13.sp,
                            color = if (last) colors.textPrimary else colors.accent,
                            fontWeight = if (last) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { vm.jumpTo(c.path) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }

        // ===== 多选工具栏 =====
        if (state.selectMode) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                SelectToolbar(
                    allSelected = state.allSelected,
                    count = state.selected.size,
                    onSelectAll = { vm.selectAll() },
                    onCancel = { vm.cancelSelect() },
                    onDownload = { downloadAll(ctx, state.selectedFiles) },
                    onDelete = { deleteTargets = state.selectedFiles },
                    onShare = { vm.share(state.selectedFiles, false) },
                )
            }
        }
    } // 外层 Box 结束

    // ===== 弹窗 =====
    if (state.showCreate) {
        var name by remember { mutableStateOf("") }
        Ios26AlertDialog(
            title = "新建文件夹",
            confirmText = "创建",
            onConfirm = { if (name.isNotBlank()) vm.createFolder(name.trim()) },
            onDismiss = { vm.closeCreate() },
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = name, onValueChange = { name = it },
                placeholder = { Text("文件夹名称") }, singleLine = true,
                shape = RoundedCornerShape(Radius.chip),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    renameTarget?.let { f ->
        var name by remember(f) { mutableStateOf(f.name) }
        Ios26AlertDialog(
            title = "重命名", confirmText = "确定",
            onConfirm = { if (name.isNotBlank()) { vm.rename(f, name.trim()); renameTarget = null } },
            onDismiss = { renameTarget = null },
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                shape = RoundedCornerShape(Radius.chip),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (deleteTargets.isNotEmpty()) {
        Ios26AlertDialog(
            title = "删除 ${deleteTargets.size} 个项目？",
            message = "此操作不可撤销。",
            confirmText = "删除", destructive = true,
            onConfirm = { vm.delete(deleteTargets); deleteTargets = emptyList() },
            onDismiss = { deleteTargets = emptyList() },
        )
    }

    if (showSort) {
        Ios26ActionSheet(
            title = "排序方式",
            actions = SortField.entries.map { f ->
                Ios26Action(f.label + if (state.sortBy == f) (if (state.sortAsc) " ↑" else " ↓") else "") {
                    vm.setSort(f); showSort = false
                }
            },
            onDismiss = { showSort = false },
        )
    }

    actionTarget?.let { f ->
        Ios26ActionSheet(
            title = f.name,
            actions = listOfNotNull(
                Ios26Action("下载") { actionTarget = null; downloadAll(ctx, listOf(f)) },
                Ios26Action("分享") { actionTarget = null; vm.share(listOf(f), false) },
                Ios26Action("重命名") { actionTarget = null; renameTarget = f },
                Ios26Action("删除", destructive = true) { actionTarget = null; deleteTargets = listOf(f) },
            ),
            onDismiss = { actionTarget = null },
        )
    }
}


// ==================== 列表行 ====================

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    file: PanFile,
    selected: Boolean,
    selecting: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMore: () -> Unit,
) {
    val colors = LocalAppColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 900f),
        label = "rowPress",
    )

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(60.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(
                RoundedCornerShape(
                    topStart = if (isFirst) Radius.card else 0.dp,
                    topEnd = if (isFirst) Radius.card else 0.dp,
                    bottomStart = if (isLast) Radius.card else 0.dp,
                    bottomEnd = if (isLast) Radius.card else 0.dp,
                ),
            )
            .background(
                when {
                    selected -> colors.accent.copy(alpha = 0.12f)
                    pressed -> colors.press
                    else -> colors.cardBackground
                },
            )
            .combinedClickable(
                interactionSource = interaction, indication = null,
                onClick = onClick, onLongClick = onLongClick,
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(id = iconResFor(file)),
            contentDescription = null,
            modifier = Modifier.size(30.dp),
            tint = Color.Unspecified,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                file.name, fontSize = 16.sp, color = colors.textPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (file.isDirectory) formatTime(file.mtime)
                else "${formatSize(file.size)} · ${formatTime(file.mtime)}",
                fontSize = 12.sp, color = colors.textSecondary, maxLines = 1,
            )
        }
        if (selecting) {
            CheckCircle(selected)
        } else {
            Box(
                Modifier.size(30.dp).clickable(onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.MoreVert, "更多", tint = colors.textTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCell(
    file: PanFile,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    Column(
        Modifier
            .padding(6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    selected -> colors.accent.copy(alpha = 0.14f)
                    else -> colors.cardBackground
                },
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Icon(
                painter = painterResource(id = iconResFor(file)),
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = Color.Unspecified,
            )
            if (selected) {
                Box(Modifier.align(Alignment.TopEnd)) { CheckCircle(true) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            file.name, fontSize = 11.sp, color = colors.textPrimary,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = androidx.compose.ui.text.TextStyle(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        )
    }
}

@Composable
private fun CheckCircle(selected: Boolean) {
    val colors = LocalAppColors.current
    Box(
        Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) colors.accent else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
    }
}

// ==================== 底部工具栏 ====================

/** 文件页底部悬浮工具栏：上传 · 新建 */
@Composable
private fun FileToolbar(onUpload: () -> Unit, onCreate: () -> Unit) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .padding(bottom = 96.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.cardBackground)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ToolItem("上传", onUpload)
        ToolItem("新建", onCreate)
    }
}

@Composable
private fun ToolItem(label: String, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Text(
        label,
        fontSize = 14.sp,
        color = colors.accent,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    )
}

/** 多选工具栏 */
@Composable
private fun SelectToolbar(
    allSelected: Boolean,
    count: Int,
    onSelectAll: () -> Unit,
    onCancel: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
) {
    val colors = LocalAppColors.current
    Column(
        Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 96.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.cardBackground)
            .padding(vertical = 8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                if (allSelected) "取消全选" else "全选",
                fontSize = 14.sp, color = colors.accent,
                modifier = Modifier.clickable(onClick = onSelectAll).padding(6.dp),
            )
            Text(
                "已选 $count 项",
                fontSize = 14.sp, color = colors.textSecondary,
                modifier = Modifier.padding(6.dp),
            )
            Text(
                "取消", fontSize = 14.sp, color = colors.accent,
                modifier = Modifier.clickable(onClick = onCancel).padding(6.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            BarAction("下载", onClick = onDownload)
            BarAction("分享", onClick = onShare)
            BarAction("删除", danger = true, onClick = onDelete)
        }
    }
}

@Composable
private fun BarAction(label: String, danger: Boolean = false, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Text(
        label, fontSize = 15.sp,
        color = if (danger) colors.danger else colors.accent,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

// ==================== 空态 / 错误 ====================

@Composable
private fun EmptyView(searching: Boolean, keyword: String) {
    val colors = LocalAppColors.current
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            if (searching && keyword.isNotBlank()) "没有找到「$keyword」" else "这里什么都没有",
            fontSize = 16.sp, color = colors.textSecondary,
        )
    }
}

@Composable
private fun ErrorView(msg: String, onRetry: () -> Unit) {
    val colors = LocalAppColors.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(msg, color = colors.danger, fontSize = 15.sp)
        Spacer(Modifier.height(12.dp))
        Text("重试", color = colors.accent, modifier = Modifier.clickable(onClick = onRetry))
    }
}

// ==================== 工具函数 ====================

fun iconResFor(file: PanFile): Int = when {
    file.isDirectory -> com.panclone.app.R.drawable.fitype_icon_tsbg_folder
    file.name.hasExt("pdf") -> com.panclone.app.R.drawable.fitype_icon_tsbg_pdf
    file.name.hasExt("doc", "docx") -> com.panclone.app.R.drawable.fitype_icon_tsbg_word
    file.name.hasExt("ppt", "pptx") -> com.panclone.app.R.drawable.fitype_icon_tsbg_ppt
    file.name.hasExt("xls", "xlsx", "csv") -> com.panclone.app.R.drawable.fitype_icon_tsbg_number
    file.name.hasExt("txt", "md", "log") -> com.panclone.app.R.drawable.fitype_icon_tsbg_txt
    file.name.hasExt("html", "htm") -> com.panclone.app.R.drawable.fitype_icon_tsbg_html
    file.name.hasExt("epub") -> com.panclone.app.R.drawable.fitype_icon_tsbg_epub
    file.name.hasExt("zip", "rar", "7z", "tar", "gz") -> com.panclone.app.R.drawable.fitype_icon_tsbg_archive
    file.name.hasExt("apk") -> com.panclone.app.R.drawable.fitype_icon_tsbg_apk
    file.name.hasExt("bt", "torrent") -> com.panclone.app.R.drawable.fitype_icon_tsbg_bt
    file.name.hasExt("vcf") -> com.panclone.app.R.drawable.fitype_icon_tsbg_vcf
    file.name.hasExt("vsd", "vsdx") -> com.panclone.app.R.drawable.fitype_icon_tsbg_vsd
    file.category == 4 || file.name.hasExt("mp3", "flac", "aac", "wav", "m4a", "ogg", "ape") ->
        com.panclone.app.R.drawable.fitype_icon_tsbg_music
    file.category == 3 || file.name.hasExt("mp4", "mkv", "avi", "mov", "flv", "ts", "webm", "rmvb") ->
        com.panclone.app.R.drawable.fitype_icon_tsbg_pand
    file.category == 2 || file.name.hasExt("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic") ->
        com.panclone.app.R.drawable.fitype_icon_tsbg_pand
    else -> com.panclone.app.R.drawable.fitype_icon_tsbg_other
}

fun String.hasExt(vararg exts: String): Boolean =
    substringAfterLast('.', "").lowercase() in exts

private fun downloadAll(ctx: android.content.Context, files: List<PanFile>) {
    val app = ctx.applicationContext as com.panclone.app.App
    val dir = app.session.downloadDir.ifBlank {
        java.io.File(ctx.getExternalFilesDir(null), "downloads").absolutePath
    }
    val targets = files.filterNot { it.isDirectory }
    targets.forEach { f ->
        val t = app.transfers.addDownload(f.name, f.path, f.fsId, f.size, java.io.File(dir))
        app.transfers.start(t.id)
    }
    Toast.makeText(ctx, "已加入下载队列 ${targets.size} 项", Toast.LENGTH_SHORT).show()
}

/** 选文件 → 回调 uris */
internal fun pickFilesForUpload(
    ctx: android.content.Context,
    remoteDir: String,
    onPicked: (List<android.net.Uri>) -> Unit,
) {
    com.panclone.app.ui.screen.files.PendingPicker.attach { uris ->
        onPicked(uris)
        Toast.makeText(ctx, "已加入上传队列 ${uris.size} 项", Toast.LENGTH_SHORT).show()
    }
    val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
        type = "*/*"
        putExtra(android.content.Intent.EXTRA_ALLOW_MULTIPLE, true)
        addCategory(android.content.Intent.CATEGORY_OPENABLE)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(intent)
}

internal fun copyToCache(ctx: android.content.Context, uri: android.net.Uri): java.io.File? = runCatching {
    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "upload_${System.currentTimeMillis()}"
    val out = java.io.File(ctx.cacheDir, name)
    ctx.contentResolver.openInputStream(uri)?.use { input ->
        out.outputStream().use { input.copyTo(it) }
    }
    out
}.getOrNull()

object PendingPicker {
    private var callback: ((List<android.net.Uri>) -> Unit)? = null
    fun attach(cb: (List<android.net.Uri>) -> Unit) { callback = cb }
    fun deliver(uris: List<android.net.Uri>) { callback?.invoke(uris); callback = null }
}
