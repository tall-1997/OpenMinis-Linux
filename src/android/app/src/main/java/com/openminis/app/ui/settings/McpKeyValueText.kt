package com.openminis.app.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.openminis.app.R

// [T-lemon-integration] Pure key/value helpers extracted from
// MCPIntegrationsScreen when the lemon catalog launcher pushed that file past
// its architecture ceiling. Bodies unchanged.
internal fun mapToLines(map: Map<String, String>?, joiner: String): String {
    if (map.isNullOrEmpty()) return ""
    return map.entries.joinToString("\n") { "${it.key}$joiner${it.value}" }
}

internal fun parseKeyValueLines(text: String, sep: Char): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (line in text.lines()) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue
        val idx = trimmed.indexOf(sep)
        if (idx <= 0) continue
        val key = trimmed.substring(0, idx).trim()
        val value = trimmed.substring(idx + 1).trim()
        if (key.isNotEmpty()) out[key] = value
    }
    return out
}

@Composable
internal fun FieldLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// [T-mcp-server-export-android] Share [json] (a single-server mcpServers config) via ACTION_SEND using the shared FileProvider helper.
internal fun shareMcpServerJson(context: android.content.Context, serverId: String, json: String) {
    val safeName = serverId.ifBlank { "mcp-server" }
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
    val dir = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
    val file = java.io.File(dir, "$safeName-mcp.json")
    runCatching { file.writeText(json) }.onFailure { return }
    // [T-share-fileprovider-unify] Shared FileProvider helper (clip + double grant hardening).
    shareViaFileProvider(
        context, file, "application/json",
        context.getString(R.string.mcp_share_chooser_title),
    )
}
