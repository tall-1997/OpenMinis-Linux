package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openminis.app.ui.tokens.Minis
import com.openminis.app.R
import com.openminis.app.ui.tokens.MinisShape

/**
 * [T-mcp-unreadable-surfaced] Shown when servers.json exists but could not be
 * read or parsed ([com.openminis.app.data.repository.MCPRepository.isDiskUnreadable]).
 *
 * The repository already refuses to persist in this state, because writing the
 * in-memory (empty) list over a corrupt-but-populated file would delete every
 * server definition including OAuth config ([T-mcp-empty-load-wipe]). What was
 * missing is the reason: the screen rendered an empty list, so the user
 * re-added a server and the save was rejected with nothing on screen to
 * explain why.
 *
 * Deliberately states what to do (check or delete the file) rather than only
 * naming the failure — the user cannot act on "unreadable".
 *
 * Lives in its own file: MCPIntegrationsScreen sits at its architecture-policy
 * ceiling, and the ceiling never rises.
 */
@Composable
internal fun McpDiskUnreadableBanner() {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Minis.dimens.spaceXl.dp)
            .padding(bottom = Minis.dimens.spaceLg2.dp)
            .clip(MinisShape.card),
    ) {
        Column(modifier = Modifier.padding(Minis.dimens.spaceLg2.dp)) {
            Text(
                text = stringResource(R.string.mcp_disk_unreadable_title),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(modifier = Modifier.height(Minis.dimens.spaceXs.dp))
            Text(
                text = stringResource(R.string.mcp_disk_unreadable_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}
