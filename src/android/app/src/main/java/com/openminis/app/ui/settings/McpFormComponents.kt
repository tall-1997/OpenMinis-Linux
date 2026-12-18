package com.openminis.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.ui.theme.m3Icon

/**
 * MCP 表单的通用组件。
 *
 * 与 [MCPIntegrationsScreen] 里那些业务函数分开的原因：这里的组件只依赖
 * 基本类型与回调（[McpEnvVarPickerSheet] 收 `List<String>` 和一个 `(String) -> Unit`），
 * 不认识 MCPRepository、MCPServerConfig 或任何 transport 概念，因此可以原样
 * 复用到其它需要「从应用环境变量里挑一个插进去」的表单。
 *
 * 业务函数留在 MCPIntegrationsScreen.kt 与 McpFormTab.kt；这里只放能跨功能
 * 复用的东西。拆分同时让主文件回到架构行数上限以内。
 */

/** [T-mcp-env-var-picker-android] Bottom sheet of App env var keys; picking one inserts a `$$KEY` via [onPick]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun McpEnvVarPickerSheet(
    keys: List<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.mcp_env_picker_title),
                style = MaterialTheme.typography.titleMedium,
            )
            if (keys.isEmpty()) {
                Text(
                    stringResource(R.string.mcp_env_picker_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                for (key in keys) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(key) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "$\$$key",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/**
 * [T-mcp-form-progressive] 「高级选项」折叠标题。
 *
 * 首次添加 MCP 服务器只需要 name + url（或 command）；headers / args / env /
 * 启动超时 / 备注都是调优项。全部平铺会让首次配置面对十几个输入框，而这些
 * 字段对大多数服务器都留空。
 *
 * 编辑已有服务器时由调用方决定初始展开状态（这些字段非空则展开），否则
 * 用户看不到自己配过的值。
 *
 * 与 OAuth 分区的折叠保持同一形态：整行可点、右侧箭头、展开才渲染内容。
 */
@Composable
internal fun McpAdvancedSectionHeader(
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
    ) {
        Text(
            stringResource(R.string.mcp_form_advanced_section),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Icon(
            imageVector = if (expanded) {
                m3Icon(Icons.Default.KeyboardArrowUp)
            } else {
                m3Icon(Icons.Default.KeyboardArrowDown)
            },
            contentDescription = null,
        )
    }
}
