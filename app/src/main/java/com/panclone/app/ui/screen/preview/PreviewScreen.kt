package com.panclone.app.ui.screen.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.panclone.app.data.model.PanFile
import com.panclone.app.ui.components.TopFadeBlur
import com.panclone.app.ui.screen.files.downloadAll
import com.panclone.app.ui.screen.files.thumbUrlOf
import com.panclone.app.ui.theme.LocalAppColors

/** 图片预览：控件默认隐藏；单击显示，翻页自动收起，长按打开下载操作栏。 */
@Composable
fun PreviewScreen(
    files: List<PanFile>,
    initialIndex: Int,
    onBack: () -> Unit,
    vm: PreviewViewModel = viewModel(),
) {
    if (files.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Text("没有可预览的图片", color = Color.White)
        }
        return
    }

    val context = LocalContext.current
    val previewBackdrop = rememberLayerBackdrop()
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(files.indices),
        pageCount = { files.size },
    )
    val state by vm.state.collectAsState()
    val currentIndex = pagerState.currentPage.coerceIn(files.indices)
    val currentFile = files[currentIndex]
    var controlsVisible by remember { mutableStateOf(false) }
    var actionFile by remember { mutableStateOf<PanFile?>(null) }

    LaunchedEffect(currentIndex) {
        controlsVisible = false
        actionFile = null
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(previewBackdrop),
        ) {
            HorizontalPager(
                state = pagerState,
                key = { files[it].fsId },
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val file = files[page]
                val thumb = thumbUrlOf(file)
                val imageUrl = state.imageUrls[file.fsId]
                LaunchedEffect(file.fsId) { vm.load(file) }
                ZoomableImage(
                    fileId = file.fsId,
                    model = imageUrl ?: thumb,
                    thumbnail = thumb,
                    error = state.errors[file.fsId],
                    onTap = { controlsVisible = !controlsVisible },
                    onLongPress = {
                        controlsVisible = false
                        actionFile = file
                    },
                )
            }
        }

        if (controlsVisible) {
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
                    currentFile.name,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${currentIndex + 1} / ${files.size}",
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }

        actionFile?.let { file ->
            ImageActionBar(
                file = file,
                backdrop = previewBackdrop,
                onDownload = {
                    downloadAll(context, listOf(file))
                    actionFile = null
                },
                onDismiss = { actionFile = null },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }
    }
}

@Composable
private fun ZoomableImage(
    fileId: Long,
    model: String?,
    thumbnail: String?,
    error: String?,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    var scale by remember(fileId) { mutableFloatStateOf(1f) }
    var offset by remember(fileId) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = nextScale
        offset = if (nextScale > 1f) offset + panChange else Offset.Zero
    }

    Box(
        Modifier
            .fillMaxSize()
            .transformable(
                state = transformState,
                canPan = { scale > 1f },
                lockRotationOnZoomPan = true,
            )
            .pointerInput(fileId) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                    onDoubleTap = {
                        scale = if (scale > 1f) 1f else 2.5f
                        if (scale == 1f) offset = Offset.Zero
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            model != null -> SubcomposeAsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                loading = {
                    if (thumbnail != null) {
                        AsyncImage(
                            model = thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        CircularProgressIndicator(color = Color.White)
                    }
                },
                error = {
                    if (thumbnail != null && thumbnail != model) {
                        AsyncImage(
                            model = thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(error ?: "图片加载失败", color = Color.White)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            error != null -> Text(error, color = Color.White)
            else -> CircularProgressIndicator(color = Color.White)
        }
    }
}

@Composable
private fun ImageActionBar(
    file: PanFile,
    backdrop: Backdrop,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(24.dp)
    Box(modifier.clip(shape)) {
        TopFadeBlur(backdrop = backdrop, modifier = Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.28f)))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val thumb = thumbUrlOf(file)
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                if (thumb != null) {
                    AsyncImage(
                        model = thumb,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.Default.Download, null, tint = Color.White)
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                file.name,
                color = Color.White,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .clickable(onClick = onDownload),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Download, "下载", tint = Color.White)
            }
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, "收起", tint = Color.White)
            }
        }
    }
}
