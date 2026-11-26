package com.panclone.app.ui.screen.sharelink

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.panclone.app.data.ShareLinkRequest
import com.panclone.app.data.repo.SharedFile
import com.panclone.app.ui.components.TopFadeBlur
import com.panclone.app.ui.screen.files.DirPickerDialog
import com.panclone.app.ui.screen.files.iconResFor
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.util.formatSize

@Composable
fun ShareLinkScreen(
    request: ShareLinkRequest,
    onBack: () -> Unit,
    vm: ShareLinkViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val backdrop = rememberLayerBackdrop()

    LaunchedEffect(request) { vm.open(request) }
    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            Toast.makeText(context, state.message, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }
    BackHandler {
        if (!vm.goUp()) onBack()
    }

    Box(Modifier.fillMaxSize().background(colors.pageBackground)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(58.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { if (!vm.goUp()) onBack() }) {
                        Icon(Icons.Default.ArrowBack, "返回", tint = colors.textPrimary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("分享链接", color = colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            state.page?.directory?.ifBlank { "根目录" } ?: request.url,
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (request.password.isNotBlank()) {
                        Text("提取码 ${request.password}", color = colors.accent, fontSize = 12.sp)
                    }
                }

                when {
                    state.loading && state.page == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                    state.error.isNotBlank() -> Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(state.error, color = colors.danger)
                        Spacer(Modifier.height(12.dp))
                        Text("返回", color = colors.accent, modifier = Modifier.clickable(onClick = onBack))
                    }
                    else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                        items(state.page?.files.orEmpty(), key = { it.fsId }) { file ->
                            ShareFileRow(
                                file = file,
                                selected = file.fsId in state.selected,
                                onClick = {
                                    if (file.isDirectory && state.selected.isEmpty()) vm.enter(file)
                                    else vm.toggle(file)
                                },
                            )
                        }
                        item { Spacer(Modifier.height(120.dp)) }
                    }
                }
            }
        }

        if (state.selected.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                TopFadeBlur(backdrop = backdrop, modifier = Modifier.matchParentSize())
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    ShareAction("下载", Icons.Default.Download) {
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
                    ShareAction("转存到", Icons.Default.SaveAlt, vm::openDestination)
                }
            }
        }

        if (state.loading && state.page != null) {
            CircularProgressIndicator(
                color = colors.accent,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }

    if (state.pickingDestination) {
        DirPickerDialog(
            title = "转存到",
            count = state.selected.size,
            onDismiss = vm::closeDestination,
            onPick = vm::transfer,
        )
    }
}

@Composable
private fun ShareFileRow(file: SharedFile, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.accent.copy(alpha = 0.13f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val thumb = file.thumbs?.let { listOf(it.url3, it.url2, it.url1).firstOrNull(String::isNotBlank) }
        if (thumb != null && !file.isDirectory) {
            AsyncImage(
                model = thumb,
                contentDescription = null,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Icon(
                painter = painterResource(iconResFor(file.asPanFile())),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(38.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(file.name, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (file.isDirectory) "文件夹" else formatSize(file.size),
                color = colors.textSecondary,
                fontSize = 12.sp,
            )
        }
        if (selected) {
            Box(
                Modifier.size(22.dp).clip(CircleShape).background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ShareAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, tint = colors.accent)
        Spacer(Modifier.width(7.dp))
        Text(label, color = colors.textPrimary, fontWeight = FontWeight.Medium)
    }
}
