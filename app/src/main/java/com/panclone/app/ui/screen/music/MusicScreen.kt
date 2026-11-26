package com.panclone.app.ui.screen.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.panclone.app.App
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.repo.FileRepository
import com.panclone.app.player.AudioPlaybackManager
import com.panclone.app.ui.screen.files.thumbUrlOf
import com.panclone.app.ui.theme.LocalAppColors
import com.panclone.app.util.formatSize

/**
 * 音乐页：直接列出网盘根目录的音频文件，点击即用同一套 MediaSession 播放。
 * 与全屏音频播放器/迷你播放器共享队列，切换 tab 不会中断播放。
 */
@Composable
fun MusicScreen(onPlay: (List<PanFile>, Int) -> Unit) {
    val colors = LocalAppColors.current
    val playback by AudioPlaybackManager.state.collectAsState()
    val artwork by AudioPlaybackManager.artwork.collectAsState()
    var files by remember { mutableStateOf<List<PanFile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        loading = true
        error = ""
        files = emptyList()
        val repo = FileRepository(App.instance.api)
        val found = mutableListOf<PanFile>()
        val queue = ArrayDeque(listOf("/"))
        val visited = mutableSetOf("/")
        // 逐层扫描（最多 200 个目录），音频通常散在多个文件夹里，只扫根目录会得到空列表。
        while (queue.isNotEmpty() && visited.size < 200) {
            val dir = queue.removeFirst()
            when (val result = repo.list(dir, num = 200, order = "name")) {
                is FileRepository.Result.Ok -> result.data.forEach { item ->
                    if (item.isDirectory) {
                        if (visited.add(item.path) && !item.path.startsWith("/.Trash")) queue.addLast(item.path)
                    } else if (item.name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS) {
                        found += item
                    }
                }
                is FileRepository.Result.Err -> if (dir == "/") error = result.message
            }
        }
        files = found.sortedBy { it.name.lowercase() }
        loading = false
    }

    Box(Modifier.fillMaxSize().background(colors.pageBackground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp)) {
                Text("音乐", color = colors.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (files.isEmpty()) "扫描网盘目录后在这里显示音频"
                    else "网盘音频 · ${files.size} 首",
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                )
            }

            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent)
                }
                error.isNotBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(error, color = colors.danger)
                }
                files.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无音频文件", color = colors.textSecondary)
                }
                else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    itemsIndexed(files, key = { _, file -> file.fsId }) { index, file ->
                        val playing = playback.mediaId == file.fsId
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (playing) colors.accent.copy(alpha = 0.12f) else Color.Transparent)
                                .clickable { onPlay(files, index) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val cover: Any? = artwork[file.fsId] ?: thumbUrlOf(file)
                            Box(
                                Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.cardSecondary),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (cover != null) {
                                    AsyncImage(
                                        model = cover,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(Icons.Default.MusicNote, null, tint = colors.accent)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    file.name,
                                    color = colors.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    if (playing) "正在播放" else formatSize(file.size),
                                    color = if (playing) colors.accent else colors.textSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                            Icon(
                                if (playing && playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (playing) colors.accent else colors.textTertiary,
                            )
                        }
                    }
                    item { Spacer(Modifier.height(150.dp)) }
                }
            }
        }
    }
}

private val AUDIO_EXTENSIONS = setOf("mp3", "flac", "aac", "wav", "m4a", "ogg", "ape", "opus", "wma")
