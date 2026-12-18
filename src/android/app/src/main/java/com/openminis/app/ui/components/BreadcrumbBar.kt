package com.openminis.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openminis.app.ui.theme.m3Icon
import com.openminis.app.ui.tokens.Minis

/**
 * 路径面包屑：`根 / 段 / 段`，每段可点回跳。
 *
 * 之前有两份实现（sandbox/FileBrowserScreen 与 settings/backup/RestoreBrowseScreen），
 * 都是「横向滚动的 Row + 箭头分隔 + 可点文本」，但细节漂移了：
 *
 * | 项            | FileBrowser | RestoreBrowse |
 * |---------------|-------------|---------------|
 * | 根节点        | 混在 components 里 | 独立 rootLabel |
 * | 末段可点      | 是          | 否            |
 * | 自动滚到末尾  | 无          | 有            |
 * | 底部分隔线    | 无          | 有            |
 * | 字号          | labelMedium | bodyMedium    |
 *
 * 这些差异没有设计理由，是实现时各写各的。这里用参数表达真实需求：
 * 需要根节点就传 [rootLabel]，需要滚到当前段就开 [autoScrollToEnd]，
 * 需要视觉分隔就开 [showDivider]；末段不可点是默认行为（当前目录点了没意义）。
 */
@Composable
fun BreadcrumbBar(
    segments: List<String>,
    onNavigate: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** 固定根节点标签（如「备份」）。为空时 [segments] 的第一项即为根。 */
    rootLabel: String? = null,
    /** 路径变化时自动滚到最右端，让当前段始终可见。 */
    autoScrollToEnd: Boolean = false,
    /** 底部 0.5dp 分隔线。 */
    showDivider: Boolean = false,
) {
    val scroll = rememberScrollState()
    if (autoScrollToEnd) {
        LaunchedEffect(segments.size) { scroll.animateScrollTo(scroll.maxValue) }
    }

    val rootOffset = if (rootLabel != null) 1 else 0
    val total = segments.size + rootOffset

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll)
                .padding(
                    horizontal = Minis.dimens.spaceXl.dp,
                    vertical = Minis.dimens.spaceMd.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (rootLabel != null) {
                Crumb(
                    text = rootLabel,
                    enabled = segments.isNotEmpty(),
                    onClick = { onNavigate(0) },
                )
            }
            segments.forEachIndexed { index, segment ->
                val crumbIndex = index + rootOffset
                if (crumbIndex > 0) {
                    Icon(
                        m3Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Minis.dimens.spaceXl.dp),
                    )
                }
                Crumb(
                    text = segment,
                    // 末段是当前目录，点击无效果，因此不可点。
                    enabled = crumbIndex < total - 1,
                    onClick = { onNavigate(crumbIndex) },
                )
            }
        }
        if (showDivider) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(Minis.dimens.strokeHairline.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

@Composable
private fun Crumb(text: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (enabled) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(
                horizontal = Minis.dimens.spaceXs.dp,
                vertical = Minis.dimens.spaceXxs.dp,
            ),
    )
}
