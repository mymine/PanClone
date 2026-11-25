package com.panclone.app.ui.screen.files

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.panclone.app.App
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.ui.theme.Radius

/** 有效期选项（与网页版一致：0 = 永久） */
private val PERIODS = listOf("1天" to 1, "7天" to 7, "30天" to 30, "365天" to 365, "永久" to 0)

private fun randomPwd(): String {
    val chars = "abcdefghjkmnpqrstuvwxyz23456789"
    return (1..4).map { chars.random() }.joinToString("")
}

/**
 * 分享弹层：设置（有效期/提取码）→ 结果（链接/提取码/二维码/复制/编辑）。
 * 编辑走 /share/pset（带 shareid，surl 不变），与网页版能力对齐。
 */
@Composable
fun ShareDialog(
    state: ShareUiState,
    onDismiss: () -> Unit,
    onCreate: (Int, String) -> Unit,
    onModify: (Int, String) -> Unit,
) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    var period by remember { mutableIntStateOf(0) }
    var customPwd by remember { mutableStateOf(false) }
    var pwd by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }

    fun copy(text: String, tip: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("panclone", text))
        Toast.makeText(ctx, tip, Toast.LENGTH_SHORT).show()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = 40.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.card))
                .background(colors.cardBackground)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            val isEdit = state.done && editing
            if (!state.done || editing) {
                // ---------------- 设置 ----------------
                Text(
                    if (isEdit) "编辑分享" else "分享 ${state.files.size} 个项目",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(14.dp))
                Text("有效期", fontSize = 13.sp, color = colors.textSecondary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PERIODS.forEach { (label, value) ->
                        val selected = period == value
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) colors.accent else colors.cardSecondary)
                                .clickable { period = value }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(label, fontSize = 13.sp, color = if (selected) Color.White else colors.textSecondary)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("提取码", fontSize = 13.sp, color = colors.textSecondary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("随机" to false, "自定义" to true).forEach { (label, value) ->
                        val selected = customPwd == value
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) colors.accent else colors.cardSecondary)
                                .clickable {
                                    customPwd = value
                                    if (value && pwd.isBlank()) pwd = randomPwd()
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(label, fontSize = 13.sp, color = if (selected) Color.White else colors.textSecondary)
                        }
                    }
                }
                if (customPwd) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pwd,
                        onValueChange = { pwd = it.take(4) },
                        placeholder = { Text("4 位提取码", fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(Radius.chip),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.error.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(state.error, fontSize = 13.sp, color = colors.danger)
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "取消",
                        fontSize = 15.sp,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                    Text(
                        if (isEdit) "保存修改" else "创建分享",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (customPwd && pwd.length != 4) {
                                    Toast.makeText(ctx, "提取码需为 4 位字母或数字", Toast.LENGTH_SHORT).show()
                                    return@clickable
                                }
                                val finalPwd = if (customPwd) pwd else randomPwd()
                                if (isEdit) onModify(period, finalPwd) else onCreate(period, finalPwd)
                                editing = false
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            } else {
                // ---------------- 结果 ----------------
                Text(
                    "分享创建成功",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(14.dp))
                if (state.qrcodeUrl.isNotBlank()) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        AsyncImage(
                            model = remember(state.qrcodeUrl) {
                                ImageRequest.Builder(ctx)
                                    .data(state.qrcodeUrl)
                                    .addHeader("Cookie", App.instance.session.cookie)
                                    .build()
                            },
                            contentDescription = null,
                            modifier = Modifier
                                .size(148.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(6.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "链接：${state.link}",
                        fontSize = 13.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "复制",
                        fontSize = 13.sp,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { copy(state.link, "链接已复制") }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "提取码：${state.pwd}",
                        fontSize = 13.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "复制",
                        fontSize = 13.sp,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { copy(state.pwd, "提取码已复制") }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "编辑",
                        fontSize = 15.sp,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { editing = true }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                    Text(
                        "完成",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
