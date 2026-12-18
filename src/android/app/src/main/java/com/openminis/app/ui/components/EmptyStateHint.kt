package com.openminis.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.clip
import com.openminis.app.ui.tokens.Minis
import com.openminis.app.ui.tokens.MinisShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared "no content yet" placeholder: a centered icon above one (optionally
 * two) muted line(s), inside a full-size 32dp-padded box.
 *
 * [v3-P2-4] Replaces the three ad-hoc private empty states (scheduled tasks,
 * scheduled task runs, mounted folders) that each re-implemented the same
 * Box(padding 32) + Column(center) + Icon(onSurfaceVariant) + muted text
 * rhythm. The component encodes their common denominator:
 *   - 64dp icon (override with [iconSize]) tinted onSurfaceVariant
 *   - 16dp gap before [text], rendered centered in onSurfaceVariant
 *   - optional [subText] rendered 4dp below in bodyMedium
 *
 * Pass the icon exactly as it should render — the component does not wrap it
 * in [com.openminis.app.ui.theme.m3Icon]; callers keep that decision at the
 * call site (e.g. `EmptyStateHint(m3Icon(Icons.Outlined.FolderShared), ...)`).
 */
@Composable
fun EmptyStateHint(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    subText: String? = null,
    iconSize: Dp = 64.dp,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(iconSize),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = text,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (subText != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 卡片式空态：与 [EmptyStateHint] 同一套视觉语言，但作为**列表里的一张卡片**
 * 呈现，而不是撑满整屏。
 *
 * 为什么需要这个变体：设置类页面（供应商、模型组、共享文件夹…）的空态都是
 * 「圆角卡片 + 图标 + 标题 + 副标题」，之前每个屏幕各写一遍——同样的
 * Column + Icon + Text 结构在四处重复，间距和字号却不完全一致。
 * [EmptyStateHint] 的 fillMaxSize() 让它没法放进列表项，于是谁也没去复用它。
 *
 * 差异只在容器：这里用 surfaceContainerLow 圆角卡片 + 上下 32dp 内边距，
 * 内部节奏（图标 / 16dp / 标题 / 4dp / 副标题）与 [EmptyStateHint] 完全一致。
 */
@Composable
fun EmptyStateCard(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    subText: String? = null,
    iconSize: Dp = Minis.dimens.spaceHuge2.dp,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MinisShape.tile)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(vertical = Minis.dimens.spaceHuge.dp, horizontal = Minis.dimens.spaceXl.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Minis.dimens.spaceMd.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (subText != null) {
            Text(
                text = subText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
