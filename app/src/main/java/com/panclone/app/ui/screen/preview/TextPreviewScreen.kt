package com.panclone.app.ui.screen.preview

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.panclone.app.data.model.PanFile
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.util.formatSize

private val CODE_EXTS = setOf(
    "js", "mjs", "cjs", "ts", "tsx", "css", "scss", "less", "php", "html", "htm", "xml",
    "json", "yaml", "yml", "kt", "java", "py", "go", "rs", "c", "h", "cpp", "sh", "sql",
)

/**
 * 纯文本预览：txt / md / 常见编程语言源文件。取 locatedownload 直链读前 2MB，
 * 代码类用等宽字体并允许横向滚动，全文可选中复制。
 */
@Composable
fun TextPreviewScreen(file: PanFile, onBack: () -> Unit) {
    val colors = LocalAppColors.current
    val ctx = LocalContext.current
    var content by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    val ext = file.name.substringAfterLast('.', "").lowercase()
    val mono = ext in CODE_EXTS

    LaunchedEffect(file.path) {
        loading = true
        error = ""
        val text = runCatching { App.instance.api.fetchTextFile(file.path) }.getOrNull()
        if (text == null) {
            error = "读取文件失败，可能是格式不支持或网络问题"
        } else {
            content = text
        }
        loading = false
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
                        append(ext.uppercase().ifBlank { "文本" })
                        append(" · ")
                        append(formatSize(file.size))
                        content?.let { append(" · ${it.count { c -> c == '\n' } + 1} 行") }
                    },
                    fontSize = 11.sp,
                    color = colors.textTertiary,
                )
            }
            Text(
                "复制全部",
                fontSize = 13.sp,
                color = colors.accent,
                modifier = Modifier
                    .clickable {
                        val text = content
                        if (text == null) {
                            Toast.makeText(ctx, "还没加载完成", Toast.LENGTH_SHORT).show()
                        } else {
                            runCatching {
                                val cm = ctx.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText(file.name, text))
                            }
                            Toast.makeText(ctx, "已复制全文", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            }
            error.isNotBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(error, fontSize = 14.sp, color = colors.danger, modifier = Modifier.padding(24.dp))
            }
            else -> {
                SelectionContainer {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(vScroll)
                            .then(if (mono) Modifier.horizontalScroll(hScroll) else Modifier)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            content.orEmpty(),
                            fontSize = if (mono) 12.sp else 14.sp,
                            lineHeight = if (mono) 18.sp else 21.sp,
                            color = colors.textPrimary,
                            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                        )
                    }
                }
            }
        }
    }
}
