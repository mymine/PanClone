package com.panclone.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.isRuntimeShaderSupported
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.panclone.app.ui.theme.LocalAppColors

data class NavItem(val label: String, val icon: ImageVector)

/**
 * 液态玻璃悬浮底栏。
 *
 * 真玻璃效果依赖 AGSL RuntimeShader，部分设备（尤其 Android 12 + 某些 GPU 驱动）
 * 在 RenderThread 里会 SIGSEGV，所以在不支持的设备上直接退化为半透明胶囊，
 * 不再创建 backdrop 渲染节点。
 */
@Composable
fun LiquidBottomBar(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    // AGSL RuntimeShader 从 API 33 起才可用；12 上强制降级，避免 RenderThread 崩溃
    val glassSupported = remember { android.os.Build.VERSION.SDK_INT >= 33 && isRuntimeShaderSupported() }

    val container = if (colors.isDark) Color(0xFF121212).copy(alpha = 0.72f) else Color(0xFFFFFFFF).copy(alpha = 0.78f)
    val accent = colors.accent

    if (!glassSupported) {
        // 降级：普通半透明胶囊，无 backdrop 渲染
        Row(
            modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .height(64.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(container),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEachIndexed { index, item ->
                BarItem(item, index == selectedIndex, accent, colors.textSecondary, onSelect, index)
            }
        }
        return
    }

    val backdrop = rememberLayerBackdrop()

    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .height(64.dp)
            .layerBackdrop(backdrop)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { Capsule() },
                effects = {
                    vibrancy()
                    blur(10f.dp.toPx())
                },
                shadow = { Shadow() },
                onDrawSurface = { drawRect(container) },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        items.forEachIndexed { index, item ->
            BarItem(item, index == selectedIndex, accent, colors.textSecondary, onSelect, index)
        }
    }
}

@Composable
private fun RowScope.BarItem(
    item: NavItem,
    selected: Boolean,
    accent: Color,
    inactive: Color,
    onSelect: (Int) -> Unit,
    index: Int,
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "tabScale",
    )
    val tint = if (selected) accent else inactive
    Box(
        Modifier
            .weight(1f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable { onSelect(index) }
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                item.icon,
                contentDescription = item.label,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
            if (selected) {
                Text(
                    "  " + item.label,
                    color = tint,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}
