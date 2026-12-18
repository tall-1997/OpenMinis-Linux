package com.openminis.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openminis.app.R
import com.openminis.app.data.repository.MCPRepository
import com.openminis.app.ui.theme.m3Icon
import com.openminis.app.ui.components.DialogTextField
import com.openminis.app.ui.components.MinisTextButton

/**
 * MCP 服务器表单 —— 功能层，与通用组件分开。
 *
 * 这里认识 MCPRepository / MCPServerConfig / transport 三态等业务概念，
 * 换一个产品就不能复用，所以留在功能性文件；能跨功能复用的组件在
 * McpFormComponents.kt，可复用的键值解析在 McpKeyValueText.kt。
 *
 * 从 MCPIntegrationsScreen.kt 抽出时函数体未改动，仅改可见性为 internal
 * （同包调用）——那个文件已在架构行数上限，且上限只降不升。
 */
@Composable
internal fun McpFormTab(
    mcpRepository: MCPRepository,
    envVarRepository: com.openminis.app.data.repository.EnvVarRepository?,
    editServer: MCPRepository.MCPServerConfig?,
    onDone: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val context = LocalContext.current
    val isEdit = editServer != null
    // [T-mcp-disk-io] Save writes servers.json on IO; isSaving guards double-taps.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }
    // [T-mcp-server-export-android] Clipboard for "Copy JSON".
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // [T-mcp-env-var-picker-android] App env var keys for the STDIO env picker.
    val appEnvEntries by (envVarRepository?.entries
        ?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyList<com.openminis.app.data.repository.EnvVarRepository.EnvVarEntry>()) })
    val appEnvKeys = remember(appEnvEntries) { appEnvEntries.map { it.key } }
    var showEnvVarPicker by remember { mutableStateOf(false) }
    // [T-mcp-http-headers-env-picker-android] Same $$VAR picker on HTTP/SSE headers + URL fields.
    var showHeaderVarPicker by remember { mutableStateOf(false) }
    var showUrlVarPicker by remember { mutableStateOf(false) }
    // [T-mcp-review-fixes-android] FIX 4: transport 0=HTTP, 1=SSE, 2=STDIO; HTTP/SSE store as url-only, STDIO uses command/args/env.
    var transport by remember { mutableIntStateOf(if (editServer?.isStdio == true) 2 else 0) }
    var name by remember { mutableStateOf(editServer?.id ?: "") }
    var note by remember { mutableStateOf(editServer?.note ?: "") }
    var url by remember { mutableStateOf(editServer?.url ?: "") }
    var headers by remember { mutableStateOf(mapToLines(editServer?.headers, ": ")) }
    var command by remember { mutableStateOf(editServer?.command ?: "") }
    var args by remember { mutableStateOf(editServer?.args?.joinToString(" ") ?: "") }
    var env by remember { mutableStateOf(mapToLines(editServer?.env, "=")) }
    // [T-mcp-startup-timeout] Optional STDIO startup timeout (seconds), text; blank = default 60s.
    var startupTimeout by remember { mutableStateOf(editServer?.startupTimeoutSeconds?.toString() ?: "") }
    var errorText by remember { mutableStateOf<String?>(null) }
    // [T-mcp-form-progressive] 进阶字段（headers / args / env / 启动超时 / 备注）
    // 默认收起：首次添加只需 name + url（或 command）即可完成，其余是调优项。
    // 编辑已有服务器时若这些字段非空则展开，否则用户看不到自己配过的值。
    var advancedExpanded by remember {
        mutableStateOf(
            editServer != null && (
                editServer.headers?.isNotEmpty() == true ||
                    editServer.args?.isNotEmpty() == true ||
                    editServer.env?.isNotEmpty() == true ||
                    editServer.startupTimeoutSeconds != null ||
                    editServer.note?.isNotBlank() == true
                ),
        )
    }

    // [T-android-mcp-oauth] Static-OAuth fields (expanded when an oauth block exists); secret lives in MCPOAuthStore, not JSON.
    val oauthScope = androidx.compose.runtime.rememberCoroutineScope()
    var oauthExpanded by remember { mutableStateOf(editServer?.oauth != null) }
    var oauthClientId by remember { mutableStateOf(editServer?.oauth?.clientId ?: "") }
    var oauthClientSecret by remember {
        mutableStateOf(
            editServer?.id?.let {
                com.openminis.app.mcp.oauth.MCPOAuthStore.clientSecret(context, it)
            } ?: "",
        )
    }
    var oauthAuthEndpoint by remember { mutableStateOf(editServer?.oauth?.authorizationEndpoint ?: "") }
    var oauthTokenEndpoint by remember { mutableStateOf(editServer?.oauth?.tokenEndpoint ?: "") }
    var oauthScopes by remember { mutableStateOf(editServer?.oauth?.scopes ?: "") }
    var oauthAuthorized by remember {
        mutableStateOf(
            editServer?.id?.let {
                com.openminis.app.mcp.oauth.MCPOAuthStore.isAuthorized(context, it)
            } ?: false,
        )
    }
    var oauthBusy by remember { mutableStateOf(false) }

    fun currentOAuthConfig(): com.openminis.app.mcp.oauth.MCPOAuthConfig? {
        val cfg = com.openminis.app.mcp.oauth.MCPOAuthConfig(
            clientId = oauthClientId.trim(),
            authorizationEndpoint = oauthAuthEndpoint.trim(),
            tokenEndpoint = oauthTokenEndpoint.trim(),
            scopes = oauthScopes.trim().ifBlank { null },
        )
        return cfg.takeIf { it.isConfigured }
    }
    // [T-mcp-env-var-delete-confirm-android] Confirm before clearing a non-empty env field.
    var showClearEnvConfirm by remember { mutableStateOf(false) }

    // True for the url-based transports (HTTP / SSE).
    val isUrlTransport = transport != 2

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = transport == 0,
                onClick = { transport = 0; errorText = null },
                shape = SegmentedButtonDefaults.itemShape(0, 3),
            ) { Text(stringResource(R.string.mcp_transport_http)) }
            SegmentedButton(
                selected = transport == 1,
                onClick = { transport = 1; errorText = null },
                shape = SegmentedButtonDefaults.itemShape(1, 3),
            ) { Text(stringResource(R.string.mcp_transport_sse)) }
            SegmentedButton(
                selected = transport == 2,
                onClick = { transport = 2; errorText = null },
                shape = SegmentedButtonDefaults.itemShape(2, 3),
            ) { Text(stringResource(R.string.mcp_transport_stdio)) }
        }

        FieldLabel(stringResource(R.string.mcp_form_name))
        DialogTextField(
            value = name,
            onValueChange = { name = it; errorText = null },
            placeholder = stringResource(R.string.mcp_form_name_placeholder),
            singleLine = true,
            // Editing keys by name/id; renaming would orphan the row, so lock it.
            enabled = !isEdit,
        )

        if (isUrlTransport) {
            // [T-mcp-http-headers-env-picker-android] $$VAR picker on URL + Custom Headers; selecting appends `$$KEY`.
            Row(verticalAlignment = Alignment.CenterVertically) {
                FieldLabel(stringResource(R.string.mcp_form_url))
                if (envVarRepository != null) {
                    Spacer(Modifier.weight(1f))
                    MinisTextButton(
                        onClick = { showUrlVarPicker = true },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 8.dp, vertical = 0.dp,
                        ),
                    ) {
                        Text(stringResource(R.string.mcp_form_env_insert_app_var))
                    }
                }
            }
            DialogTextField(
                value = url,
                onValueChange = { url = it; errorText = null },
                placeholder = stringResource(R.string.mcp_form_url_placeholder),
                singleLine = true,
            )
            McpAdvancedSectionHeader(
                expanded = advancedExpanded,
                onToggle = { advancedExpanded = !advancedExpanded },
            )
            if (advancedExpanded) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FieldLabel(stringResource(R.string.mcp_form_headers))
                if (envVarRepository != null) {
                    Spacer(Modifier.weight(1f))
                    MinisTextButton(
                        onClick = { showHeaderVarPicker = true },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 8.dp, vertical = 0.dp,
                        ),
                    ) {
                        Text(stringResource(R.string.mcp_form_env_insert_app_var))
                    }
                }
            }
            DialogTextField(
                value = headers,
                onValueChange = { headers = it },
                placeholder = stringResource(R.string.mcp_form_headers_placeholder),
                singleLine = false,
                modifier = Modifier.height(72.dp),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
            }

            // [T-android-mcp-oauth] Static OAuth section (collapsible); PKCE authorize + attach bearer token at connect.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { oauthExpanded = !oauthExpanded },
            ) {
                FieldLabel(stringResource(R.string.mcp_form_oauth_section))
                Spacer(Modifier.weight(1f))
                if (oauthAuthorized) {
                    Text(
                        stringResource(R.string.mcp_form_oauth_authorized),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Icon(
                    imageVector = if (oauthExpanded) m3Icon(Icons.Default.KeyboardArrowUp)
                    else m3Icon(Icons.Default.KeyboardArrowDown),
                    contentDescription = null,
                )
            }
            if (oauthExpanded) {
                FieldLabel(stringResource(R.string.mcp_form_oauth_client_id))
                DialogTextField(
                    value = oauthClientId,
                    onValueChange = { oauthClientId = it },
                    placeholder = stringResource(R.string.mcp_form_oauth_client_id_placeholder),
                    singleLine = true,
                )
                FieldLabel(stringResource(R.string.mcp_form_oauth_client_secret))
                DialogTextField(
                    value = oauthClientSecret,
                    onValueChange = { oauthClientSecret = it },
                    placeholder = stringResource(R.string.mcp_form_oauth_client_secret_placeholder), singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), // [GH#285] secret masked like provider keys
                )
                FieldLabel(stringResource(R.string.mcp_form_oauth_auth_endpoint))
                DialogTextField(
                    value = oauthAuthEndpoint,
                    onValueChange = { oauthAuthEndpoint = it },
                    placeholder = stringResource(R.string.mcp_form_oauth_auth_endpoint_placeholder),
                    singleLine = true,
                )
                FieldLabel(stringResource(R.string.mcp_form_oauth_token_endpoint))
                DialogTextField(
                    value = oauthTokenEndpoint,
                    onValueChange = { oauthTokenEndpoint = it },
                    placeholder = stringResource(R.string.mcp_form_oauth_token_endpoint_placeholder),
                    singleLine = true,
                )
                FieldLabel(stringResource(R.string.mcp_form_oauth_scopes))
                DialogTextField(
                    value = oauthScopes,
                    onValueChange = { oauthScopes = it },
                    placeholder = stringResource(R.string.mcp_form_oauth_scopes_placeholder),
                    singleLine = true,
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (oauthAuthorized) {
                        MinisTextButton(
                            enabled = !oauthBusy,
                            onClick = {
                                val sid = name.trim()
                                if (sid.isNotEmpty()) {
                                    com.openminis.app.mcp.oauth.MCPOAuthStore.signOut(context, sid)
                                    oauthAuthorized = false
                                }
                            },
                        ) {
                            Text(
                                stringResource(R.string.mcp_form_oauth_sign_out),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    MinisTextButton(
                        enabled = !oauthBusy,
                        onClick = {
                            val sid = name.trim()
                            val cfg = currentOAuthConfig()
                            when {
                                sid.isEmpty() ->
                                    errorText = context.getString(R.string.mcp_form_error_no_name)
                                url.isBlank() ->
                                    errorText = context.getString(R.string.mcp_form_error_no_transport)
                                cfg == null ->
                                    errorText = context.getString(R.string.mcp_form_oauth_incomplete)
                                else -> {
                                    errorText = null
                                    // Persist the secret for the token exchange; harmless if cancelled.
                                    com.openminis.app.mcp.oauth.MCPOAuthStore.setClientSecret(
                                        context, sid, oauthClientSecret.trim().ifBlank { null },
                                    )
                                    oauthBusy = true
                                    oauthScope.launch {
                                        val result = com.openminis.app.mcp.oauth.MCPOAuthController(context)
                                            .authorize(sid, url.trim(), cfg)
                                        oauthBusy = false
                                        when (result) {
                                            is com.openminis.app.mcp.oauth.MCPOAuthController.Result.Success -> {
                                                oauthAuthorized = true
                                                android.widget.Toast.makeText(
                                                    context,
                                                    context.getString(R.string.mcp_form_oauth_authorized),
                                                    android.widget.Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                            is com.openminis.app.mcp.oauth.MCPOAuthController.Result.Cancelled -> {}
                                            is com.openminis.app.mcp.oauth.MCPOAuthController.Result.Failed -> {
                                                errorText = result.message
                                            }
                                        }
                                    }
                                }
                            }
                        },
                    ) {
                        Text(
                            stringResource(
                                if (oauthAuthorized) R.string.mcp_form_oauth_reauthorize
                                else R.string.mcp_form_oauth_authorize,
                            ),
                        )
                    }
                }
            }
        } else {
            FieldLabel(stringResource(R.string.mcp_form_command))
            DialogTextField(
                value = command,
                onValueChange = { command = it; errorText = null },
                placeholder = stringResource(R.string.mcp_form_command_placeholder),
                singleLine = true,
            )
            McpAdvancedSectionHeader(
                expanded = advancedExpanded,
                onToggle = { advancedExpanded = !advancedExpanded },
            )
            if (advancedExpanded) {
            FieldLabel(stringResource(R.string.mcp_form_args))
            DialogTextField(
                value = args,
                onValueChange = { args = it },
                placeholder = stringResource(R.string.mcp_form_args_placeholder),
                singleLine = true,
            )
            // [T-mcp-env-var-picker-android] "insert app var" picker appends a `KEY=$$KEY` line (resolved at runtime in PRoot).
            Row(verticalAlignment = Alignment.CenterVertically) {
                FieldLabel(stringResource(R.string.mcp_form_env))
                Spacer(Modifier.weight(1f))
                if (envVarRepository != null) {
                    MinisTextButton(
                        onClick = { showEnvVarPicker = true },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 8.dp, vertical = 0.dp,
                        ),
                    ) {
                        Text(stringResource(R.string.mcp_form_env_insert_app_var))
                    }
                }
                // [T-mcp-env-var-delete-confirm-android] Clear affordance: confirm when non-empty, else clear immediately.
                MinisTextButton(
                    onClick = {
                        if (env.isBlank()) env = "" else showClearEnvConfirm = true
                    },
                    enabled = env.isNotBlank(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 8.dp, vertical = 0.dp,
                    ),
                ) {
                    Text(
                        stringResource(R.string.mcp_form_env_clear),
                        color = if (env.isNotBlank()) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            DialogTextField(
                value = env,
                onValueChange = { env = it },
                placeholder = stringResource(R.string.mcp_form_env_placeholder),
                singleLine = false,
                modifier = Modifier.height(72.dp),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
            FieldLabel(stringResource(R.string.mcp_form_startup_timeout))
            DialogTextField(
                value = startupTimeout,
                onValueChange = { startupTimeout = it.filter { c -> c.isDigit() } },
                placeholder = stringResource(R.string.mcp_form_startup_timeout_placeholder),
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                ),
            )
            }
        }

        FieldLabel(stringResource(R.string.mcp_form_note))
        DialogTextField(
            value = note,
            onValueChange = { note = it },
            placeholder = stringResource(R.string.mcp_form_note_placeholder),
            singleLine = false,
            modifier = Modifier.height(64.dp),
        )

        if (errorText != null) {
            Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        // [T-mcp-server-export-android] Build config from current form fields (null + errorText when invalid).
        fun buildServerFromForm(): MCPRepository.MCPServerConfig? {
            if (name.isBlank()) {
                errorText = context.getString(R.string.mcp_form_error_no_name); return null
            }
            return if (isUrlTransport) {
                if (url.isBlank()) {
                    errorText = context.getString(R.string.mcp_form_error_no_transport); return null
                }
                MCPRepository.MCPServerConfig(
                    id = name.trim(),
                    note = note.trim().ifBlank { null },
                    enabled = editServer?.enabled ?: true,
                    url = url.trim(),
                    headers = parseKeyValueLines(headers, ':'),
                    // [T-android-mcp-oauth] Persist the non-secret OAuth config.
                    oauth = currentOAuthConfig(),
                    createdAt = editServer?.createdAt ?: System.currentTimeMillis(),
                )
            } else {
                if (command.isBlank()) {
                    errorText = context.getString(R.string.mcp_form_error_no_transport); return null
                }
                MCPRepository.MCPServerConfig(
                    id = name.trim(),
                    note = note.trim().ifBlank { null },
                    enabled = editServer?.enabled ?: true,
                    command = command.trim(),
                    args = args.trim().split(Regex("\\s+")).filter { it.isNotEmpty() },
                    env = parseKeyValueLines(env, '='),
                    startupTimeoutSeconds = startupTimeout.trim().toIntOrNull(),
                    createdAt = editServer?.createdAt ?: System.currentTimeMillis(),
                )
            }
        }

        // [T-mcp-server-export-android] Copy/Share the current config as mcpServers JSON.
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MinisTextButton(onClick = {
                val server = buildServerFromForm() ?: return@MinisTextButton
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(mcpRepository.exportServerJSON(server)))
                android.widget.Toast.makeText(
                    context, context.getString(R.string.mcp_export_copied), android.widget.Toast.LENGTH_SHORT,
                ).show()
            }) { Text(stringResource(R.string.mcp_export_copy)) }
            MinisTextButton(onClick = {
                val server = buildServerFromForm() ?: return@MinisTextButton
                shareMcpServerJson(context, server.id, mcpRepository.exportServerJSON(server))
            }) { Text(stringResource(R.string.mcp_export_share)) }
        }

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // FIX 1: Delete lives inside the edit sheet (plain row tap no longer deletes).
            if (isEdit) {
                MinisTextButton(onClick = onRequestDelete) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.weight(1f))
            MinisTextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) }
            MinisTextButton(onClick = {
                if (isSaving) return@MinisTextButton
                val server = buildServerFromForm() ?: return@MinisTextButton
                isSaving = true
                scope.launch {
                    // [T-mcp-disk-io] update/add + OAuth secret write run off-main; isSaving guards double-taps.
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        // [T-android-mcp-oauth] Store the client secret in the encrypted store (keyed by id); never in servers.json.
                        if (isUrlTransport) {
                            com.openminis.app.mcp.oauth.MCPOAuthStore.setClientSecret(
                                context, server.id,
                                if (server.oauth != null) oauthClientSecret.trim().ifBlank { null } else null,
                            )
                        }
                        if (isEdit) mcpRepository.update(server) else mcpRepository.add(server)
                    }
                    isSaving = false
                    onDone()
                }
            },
            enabled = !isSaving,
        ) { Text(stringResource(R.string.mcp_form_save)) }
        }
    }

    // [T-mcp-env-var-picker-android] App env var picker; appends a `KEY=$$KEY` line to the env editor.
    if (showEnvVarPicker) {
        McpEnvVarPickerSheet(
            keys = appEnvKeys,
            onPick = { key ->
                // [T-mcp-env-picker-insert-android] Append (not replace) a new KEY=$$KEY line so multiple vars accumulate.
                val line = "$key=$\$$key"
                env = if (env.isBlank()) line else env.trimEnd('\n') + "\n" + line
                showEnvVarPicker = false
            },
            onDismiss = { showEnvVarPicker = false },
        )
    }

    // [T-mcp-http-headers-env-picker-android] Headers/URL pickers append `$$KEY` (with a leading space if needed).
    if (showHeaderVarPicker) {
        McpEnvVarPickerSheet(
            keys = appEnvKeys,
            onPick = { key ->
                val ref = "$\$$key"
                headers = if (headers.isEmpty() || headers.last().isWhitespace()) {
                    headers + ref
                } else {
                    "$headers $ref"
                }
                showHeaderVarPicker = false
            },
            onDismiss = { showHeaderVarPicker = false },
        )
    }
    if (showUrlVarPicker) {
        McpEnvVarPickerSheet(
            keys = appEnvKeys,
            onPick = { key ->
                val ref = "$\$$key"
                url = if (url.isEmpty() || url.last().isWhitespace()) url + ref else "$url$ref"
                errorText = null
                showUrlVarPicker = false
            },
            onDismiss = { showUrlVarPicker = false },
        )
    }

    // [T-mcp-env-var-delete-confirm-android] Confirm before wiping a non-empty env field.
    if (showClearEnvConfirm) {
        AlertDialog(
            onDismissRequest = { showClearEnvConfirm = false },
            title = { Text(stringResource(R.string.mcp_form_env_clear_confirm_title)) },
            text = { Text(stringResource(R.string.mcp_form_env_clear_confirm_message)) },
            confirmButton = {
                MinisTextButton(onClick = {
                    env = ""
                    showClearEnvConfirm = false
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                MinisTextButton(onClick = { showClearEnvConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

