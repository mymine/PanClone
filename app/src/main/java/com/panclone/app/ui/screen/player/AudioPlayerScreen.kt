package com.panclone.app.ui.screen.player

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.panclone.app.App
import com.panclone.app.data.model.PanFile
import com.panclone.app.data.repo.FileRepository
import com.panclone.app.ui.screen.files.thumbUrlOf
import com.panclone.app.util.formatDuration

/** Media3（开源 ExoPlayer）音频预览，当前目录内支持上一曲/下一曲。 */
@Composable
fun AudioPlayerScreen(
    files: List<PanFile>,
    initialIndex: Int,
    onBack: () -> Unit,
) {
    if (files.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Text("没有可播放的音频", color = Color.White)
        }
        return
    }

    val context = LocalContext.current
    val repo = remember { FileRepository(App.instance.api) }
    val player = remember { ExoPlayer.Builder(context).build() }
    var index by remember(files, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(files.indices))
    }
    val file = files[index]
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var isPlaying by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var progress by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var endedIndex by remember { mutableIntStateOf(-1) }

    fun move(delta: Int) {
        index = (index + delta + files.size) % files.size
    }

    LaunchedEffect(file.fsId) {
        loading = true
        error = ""
        position = 0L
        duration = 0L
        progress = 0f
        endedIndex = -1
        player.stop()
        player.clearMediaItems()
        when (val result = repo.dlink(file.path)) {
            is FileRepository.Result.Ok -> {
                player.setMediaItem(
                    MediaItem.Builder()
                        .setMediaId(file.fsId.toString())
                        .setUri(result.data)
                        .build(),
                )
                player.prepare()
                player.play()
                loading = false
            }
            is FileRepository.Result.Err -> {
                loading = false
                error = result.message
            }
        }
    }

    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            isPlaying = player.isPlaying
            if (!dragging) progress = if (duration > 0) position.toFloat() / duration else 0f
            if (player.playbackState == Player.STATE_ENDED && endedIndex != index) {
                endedIndex = index
                move(1)
            }
            kotlinx.coroutines.delay(250)
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF12243A), Color(0xFF07111F), Color.Black),
                ),
            ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "返回", tint = Color.White)
            }
            Text(
                "音频预览",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${index + 1} / ${files.size}",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 13.sp,
                modifier = Modifier.padding(end = 12.dp),
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(250.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(Color.White.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center,
            ) {
                val thumb = thumbUrlOf(file)
                if (thumb != null) {
                    AsyncImage(
                        model = thumb,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = Color(0xFF70B7FF),
                        modifier = Modifier.size(104.dp),
                    )
                }
                if (loading) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(
                file.name,
                color = Color.White,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (error.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(error, color = Color(0xFFFF8A80), fontSize = 13.sp)
            }

            Spacer(Modifier.height(24.dp))
            Slider(
                value = progress.coerceIn(0f, 1f),
                onValueChange = { value ->
                    dragging = true
                    progress = value
                },
                onValueChangeFinished = {
                    dragging = false
                    if (duration > 0) player.seekTo((progress * duration).toLong())
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDuration(position), color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                Text(formatDuration(duration), color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
            }

            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { move(-1) }, modifier = Modifier.size(58.dp)) {
                    Icon(
                        Icons.Default.SkipPrevious,
                        "上一曲",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp),
                    )
                }
                IconButton(
                    onClick = { if (player.isPlaying) player.pause() else player.play() },
                    enabled = !loading && error.isBlank(),
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                ) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        "播放/暂停",
                        tint = Color(0xFF07111F),
                        modifier = Modifier.size(42.dp),
                    )
                }
                IconButton(onClick = { move(1) }, modifier = Modifier.size(58.dp)) {
                    Icon(
                        Icons.Default.SkipNext,
                        "下一曲",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }
        }

        Spacer(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .height(12.dp),
        )
    }
}
