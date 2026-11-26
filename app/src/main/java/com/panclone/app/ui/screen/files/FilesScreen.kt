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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import coil3.compose.AsyncImage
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
    onFabVisibility: (Boolean) -> Unit = {},
    pageBackdrop: com.kyant.backdrop.Backdrop? = null,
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

    // FAB 滚动显隐：上滑（看新内容）显示、下滑隐藏、静止保持当前状态
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    var lastScrollPos by remember { mutableStateOf(0L) }
    LaunchedEffect(state.viewMode) {
        lastScrollPos = 0L
        val flow = if (state.viewMode == ViewMode.LIST) {
            snapshotFlow { listState.firstVisibleItemIndex * 1_000_000L + listState.firstVisibleItemScrollOffset }
        } else {
            snapshotFlow { gridState.firstVisibleItemIndex * 1_000_000L + gridState.firstVisibleItemScrollOffset }
        }
        flow.collect { pos ->
            if (lastScrollPos > 0) {
                if (pos > lastScrollPos + 40) onFabVisibility(true)
                else if (pos < lastScrollPos - 40) onFabVisibility(false)
            }
            lastScrollPos = pos
        }
    }
    }

    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            Toast.makeText(ctx, state.message, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    // 每完成一个上传任务就刷新当前目录（跳过 collect 首值，避免预览返回时误刷新）
    LaunchedEffect(Unit) {
        var lastSeen = -1
        com.panclone.app.App.instance.transfers.uploadsChanged.collect { n ->
            if (lastSeen >= 0 && n != lastSeen) vm.refresh()
            lastSeen = n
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
                state.viewMode == ViewMode.LIST -> LazyColumn(Modifier.fillMaxSize(), state = listState) {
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
                                if (!state.selectMode) actionTarget = f
                            },
                            onMore = { actionTarget = f },
                        )
                    }
                    item { Spacer(Modifier.height(160.dp)) }
                }
                else -> LazyVerticalGrid(
                    state = gridState,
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
                                if (!state.selectMode) actionTarget = f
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
                    onShare = { vm.openShare(state.selectedFiles) },
                    onCopy = { vm.openDirPicker(true, state.selectedFiles) },
                    onMove = { vm.openDirPicker(false, state.selectedFiles) },
                    backdrop = pageBackdrop,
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

    val shareState by vm.share.collectAsState()
    if (shareState.files.isNotEmpty()) {
        ShareDialog(
            state = shareState,
            onDismiss = { vm.closeShare() },
            onCreate = { period, pwd -> vm.createShare(period, pwd) },
            onModify = { period, pwd -> vm.modifyShare(period, pwd) },
        )
    }

    actionTarget?.let { f ->
        FileActionSheet(
            file = f,
            thumbUrl = thumbUrlOf(f),
            onOpenPreview = { actionTarget = null; if (f.isDirectory) vm.enter(f) else onOpenFile(f) },
            onDownload = { actionTarget = null; downloadAll(ctx, listOf(f)) },
            onShare = { actionTarget = null; vm.openShare(listOf(f)) },
            onDetail = { actionTarget = null; vm.openDetail(f) },
            onRename = { actionTarget = null; renameTarget = f },
            onCopy = { actionTarget = null; vm.openDirPicker(true, listOf(f)) },
            onMove = { actionTarget = null; vm.openDirPicker(false, listOf(f)) },
            onDelete = { actionTarget = null; deleteTargets = listOf(f) },
            onSelect = { actionTarget = null; vm.beginSelect(f) },
            onDismiss = { actionTarget = null },
        )
    }

    val detailFile by vm.detail.collectAsState()
    detailFile?.let { df ->
        FileDetailDialog(file = df, thumbUrl = thumbUrlOf(df), onDismiss = { vm.closeDetail() })
    }

    val dirPickState by vm.dirPick.collectAsState()
    if (dirPickState.visible) {
        DirPickerDialog(
            title = if (dirPickState.copy) "复制到" else "移动到",
            count = dirPickState.files.size,
            onDismiss = { vm.closeDirPicker() },
            onPick = { dest -> vm.confirmDirPicker(dest) },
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
        val thumb = thumbUrlOf(file)
        if (isImageFile(file) && thumb != null) {
            AsyncImage(
                model = thumb,
                contentDescription = null,
                modifier = Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)),
            )
        } else {
            Icon(
                painter = painterResource(id = iconResFor(file)),
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                tint = Color.Unspecified,
            )
        }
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
            .background(if (selected) colors.accent.copy(alpha = 0.14f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            val thumb = thumbUrlOf(file)
            if (isImageFile(file) && thumb != null) {
                AsyncImage(
                    model = thumb,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Icon(
                    painter = painterResource(id = iconResFor(file)),
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = Color.Unspecified,
                )
            }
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
    onCopy: () -> Unit,
    onMove: () -> Unit,
    backdrop: com.kyant.backdrop.Backdrop? = null,
) {
    val colors = LocalAppColors.current
    Box(
        Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 96.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp)),
    ) {
        // 毛玻璃底：实时模糊背后滑过的列表内容（backdrop 未传时退化为实色）
        if (backdrop != null) {
            com.panclone.app.ui.components.TopFadeBlur(
                backdrop = backdrop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Box(Modifier.matchParentSize().background(colors.cardBackground))
        }
        Column(Modifier.padding(vertical = 8.dp)) {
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
                    "取消",
                    fontSize = 14.sp, color = colors.accent,
                    modifier = Modifier.clickable(onClick = onCancel).padding(6.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                BarAction("下载", onClick = onDownload)
                BarAction("分享", onClick = onShare)
                BarAction("复制", onClick = onCopy)
                BarAction("移动", onClick = onMove)
                BarAction("删除", danger = true, onClick = onDelete)
            }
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

internal fun isImageFile(file: PanFile): Boolean =
    !file.isDirectory && (file.category == 2 || file.name.hasExt("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic"))

internal fun thumbUrlOf(file: PanFile): String? =
    file.thumbs?.let { listOf(it.url3, it.url2, it.url1).firstOrNull { u -> u.isNotBlank() } }

private fun downloadAll(ctx: android.content.Context, files: List<PanFile>) {
    // 下载目录在共享存储（/storage/emulated/0/BaiduNetdisk），需要「所有文件访问」权限
    if (!android.os.Environment.isExternalStorageManager()) {
        runCatching {
            ctx.startActivity(
                android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:com.panclone.app"),
                )
            )
        }
        Toast.makeText(ctx, "请先授予「所有文件访问」权限，再回到 App 下载", Toast.LENGTH_LONG).show()
        return
    }
    val app = ctx.applicationContext as com.panclone.app.App
    val dir = app.session.downloadDir.ifBlank {
        java.io.File(ctx.getExternalFilesDir(null), "downloads").absolutePath
    }
    val targets = files.filterNot { it.isDirectory }
    targets.forEach { f ->
        val thumb = f.thumbs?.url3?.ifBlank { null }
            ?: f.thumbs?.url2?.ifBlank { null }
            ?: f.thumbs?.url1?.ifBlank { null }
            ?: ""
        val t = app.transfers.addDownload(f.name, f.path, f.fsId, f.size, java.io.File(dir), thumb)
        app.transfers.start(t.id)
    }
    if (targets.isNotEmpty()) Toast.makeText(ctx, "已加入下载队列 ${targets.size} 项", Toast.LENGTH_SHORT).show()
}

