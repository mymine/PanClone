package com.panclone.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panclone.app.ui.theme.LocalAppColors

/**
 * 文件页悬浮操作钮。
 *
 * 直径 56dp 的玻璃圆钮，点击展开「上传文件 / 新建文件夹」两个玻璃胶囊。
 * 静态玻璃质感（不采样 backdrop，避免与页面 layer 自引用导致原生崩溃）。
 */
@Composable
fun FloatingActionFab(
    onUpload: () -> Unit,
    onCreateFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    var expanded by remember { mutableStateOf(false) }

    val rotate by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "fabRotate",
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.Bottom,
    ) {
        // 展开项
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
        ) {
            Column(horizontalAlignment = Alignment.End) {
                GlassPill(
                    label = "上传文件",
                    icon = Icons.Outlined.Upload,
                    onClick = { expanded = false; onUpload() },
                )
                Spacer(Modifier.height(10.dp))
                GlassPill(
                    label = "新建文件夹",
                    icon = Icons.Outlined.CreateNewFolder,
                    onClick = { expanded = false; onCreateFolder() },
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        // 主圆钮
        Box(
            Modifier
                .size(56.dp)
                .graphicsLayer {
                    rotationZ = rotate
                    scaleX = if (expanded) 0.96f else 1f
                    scaleY = if (expanded) 0.96f else 1f
                }
                .shadow(8.dp, CircleShape)
                .clip(CircleShape)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            if (colors.isDark) Color(0xFF3A3A3C) else Color(0xFFFFFFFF),
                            if (colors.isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7),
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = !expanded },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = if (expanded) "收起" else "新建",
                tint = colors.accent,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun GlassPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 900f),
        label = "pillPress",
    )

    Box(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(8.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        if (colors.isDark) Color(0xFF3A3A3C) else Color(0xFFFFFFFF),
                        if (colors.isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7),
                    )
                )
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = colors.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}
