package com.openminis.app.ui.settings
import com.openminis.app.ui.theme.m3Icon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.data.repository.MCPRepository
import com.openminis.app.mcp.server.McpHttpServer
import com.openminis.app.mcp.server.McpServerConfigStore
import com.openminis.app.mcp.server.McpServerManager
import com.openminis.app.ui.components.DialogTextField
import com.openminis.app.ui.components.MinisTextButton
/** MCP integrations: server rows, add/edit sheet, built-in server + approval inbox. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MCPIntegrationsScreen(
    mcpRepository: MCPRepository,
    onBack: () -> Unit,
    onOpenTools: (MCPRepository.MCPServerConfig) -> Unit = {},
    /** [T-lemon-integration] Opens the bundled tool panel (assets/lemon/panel.html). */
    onOpenLemonPanel: (Int) -> Unit = {},
    // [T-mcp-env-var-picker-android] App env vars for the STDIO env "insert app var" picker; null hides the affordance.
    envVarRepository: com.openminis.app.data.repository.EnvVarRepository? = null,
) {
    val servers by mcpRepository.servers.collectAsStateWithLifecycle()

    // [T-mcp-unreadable-surfaced] Explained by McpDiskUnreadableBanner.
    val diskUnreadable by mcpRepository.diskUnreadable.collectAsStateWithLifecycle()

    // [T-android-mcp-list-reload-on-appear] Re-read servers.json on entry so CLI-added servers show without restart.
    LaunchedEffect(Unit) {
        mcpRepository.reloadFromDisk()
    }

    var showAddSheet by remember { mutableStateOf(false) }
    // [T-mcp-review-fixes-android] FIX 1: row tap opens EDIT mode; null = add flow.
    var editServer by remember { mutableStateOf<MCPRepository.MCPServerConfig?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) }

    // ─── 内置 MCP Server（实验）─────────────────────────────────────────────
    // Config store is created in init(); null-safe reads fall back to defaults pre-init.
    val mcpStore = remember { McpServerManager.configStore() }
    val mcpConfig = mcpStore?.config?.collectAsStateWithLifecycle()?.value
        ?: McpServerConfigStore.Config()
    val mcpState by McpServerManager.state.collectAsStateWithLifecycle()
    var showPortDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var showShellPolicyDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // [T-mcp-disk-io] delete/setPort/regenerateToken run off the main thread.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var builtinServerBusy by remember { mutableStateOf(false) }

    SettingsScaffold(
        title = stringResource(R.string.mcp_title),
        onBack = null,
        actions = {
            IconButton(onClick = { showAddSheet = true }) {
                Icon(m3Icon(Icons.Default.Add), contentDescription = stringResource(R.string.mcp_add))
            }
        },
    ) {
        if (diskUnreadable) {
            McpDiskUnreadableBanner()
        }
        MCPMergedServerList(
            servers = servers,
            mcpRepository = mcpRepository,
            onEditServer = { editServer = it },
            onOpenTools = onOpenTools,
        )
        // ─── 内置 MCP Server（实验）──────────────────────────────────────────
        val builtInPort = mcpConfig.port
        SettingsSection(
            header = stringResource(R.string.mcp_builtin_section),
            footer = null,
        ) {
            SettingsSwitchRow(
                title = stringResource(R.string.mcp_builtin_enable),
                subtitle = when (mcpState.status) {
                    McpServerManager.Status.RUNNING -> {
                        val actual = mcpState.actualPort ?: builtInPort
                        if (actual != builtInPort) {
                            stringResource(
                                R.string.mcp_status_running_shifted,
                                actual, builtInPort, mcpState.handledRequests,
                            )
                        } else {
                            stringResource(
                                R.string.mcp_status_running,
                                actual, mcpState.handledRequests,
                            )
                        }
                    }
                    McpServerManager.Status.ERROR -> stringResource(
                        R.string.mcp_status_error,
                        mcpState.error ?: stringResource(R.string.mcp_error_unknown),
                    )
                    McpServerManager.Status.STOPPED -> stringResource(
                        R.string.mcp_status_stopped, builtInPort,
                    )
                },
                icon = m3Icon(Icons.Outlined.Dns),
                checked = mcpConfig.enabled,
                onCheckedChange = { checked ->
                    if (checked) {
                        mcpStore?.setEnabled(true)
                        if (!McpServerManager.start()) {
                            mcpStore?.setEnabled(false)
                            android.widget.Toast.makeText(
                                context,
                                context.getString(
                                    R.string.mcp_start_failed_toast,
                                    McpServerManager.state.value.error
                                        ?: context.getString(R.string.mcp_error_unknown),
                                ),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    } else {
                        mcpStore?.setEnabled(false)
                        McpServerManager.stop()
                    }
                },
            )
            SettingsRow(
                title = stringResource(R.string.mcp_builtin_port),
                subtitle = stringResource(R.string.mcp_builtin_port_sub, builtInPort),
                icon = m3Icon(Icons.Outlined.Terminal),
                onClick = { showPortDialog = true },
            )
            SettingsRow(
                title = stringResource(R.string.mcp_builtin_token),
                subtitle = mcpConfig.token?.let { stringResource(R.string.mcp_builtin_token_configured, it.take(4) + "****" + it.takeLast(4)) }
                    ?: stringResource(R.string.mcp_builtin_token_missing),
                icon = m3Icon(Icons.Outlined.Key),
                onClick = { showTokenDialog = true },
            )
            SettingsRow(
                title = stringResource(R.string.mcp_builtin_shell_policy),
                subtitle = if (mcpConfig.shellPolicy == McpServerConfigStore.SHELL_POLICY_STRICT)
                    stringResource(R.string.mcp_builtin_shell_strict)
                else
                    stringResource(R.string.mcp_builtin_shell_auto),
                icon = m3Icon(Icons.Outlined.Info),
                onClick = { showShellPolicyDialog = true },
            )
            SettingsRow(
                title = stringResource(R.string.mcp_builtin_pc_connect),
                subtitle = stringResource(R.string.mcp_builtin_pc_connect_sub, builtInPort),
                icon = m3Icon(Icons.Outlined.Language),
                showChevron = false,
            )
            com.openminis.app.ui.lemon.LemonPanelLauncherRow(
                port = builtInPort,
                enabled = mcpConfig.enabled,
                onEnableServer = {
                    mcpStore?.setEnabled(true)
                    McpServerManager.start()
                },
                onOpen = onOpenLemonPanel,
            )
        }
        // [T-mcp-approval-ui] Decision inbox for waiting clients; silent when idle.
        val approvalRuntime = remember { McpServerManager.ensureApprovalRuntime() }
        McpApprovalSection(approvalRuntime) { McpServerManager.approvalSurface() }
        Spacer(Modifier.height(24.dp))
    }

    if (showAddSheet) {
        MCPAddSheet(
            mcpRepository = mcpRepository,
            envVarRepository = envVarRepository,
            editServer = null,
            onDismiss = { showAddSheet = false },
            onRequestDelete = {},
        )
    }

    editServer?.let { server ->
        MCPAddSheet(
            mcpRepository = mcpRepository,
            envVarRepository = envVarRepository,
            editServer = server,
            onDismiss = { editServer = null },
            onRequestDelete = {
                editServer = null
                deleteId = server.id
            },
        )
    }

    if (deleteId != null) {
        val id = deleteId!!
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.mcp_delete_title, id)) },
            text = { Text(stringResource(R.string.mcp_delete_message)) },
            confirmButton = {
                MinisTextButton(onClick = {
                    deleteId = null
                    scope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            mcpRepository.delete(id)
                        }
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                MinisTextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    // ─── 内置 Server：端口修改对话框 ─────────────────────────────────────────
    if (showPortDialog) {
        var portText by remember(showPortDialog) { mutableStateOf(mcpConfig.port.toString()) }
        AlertDialog(
            onDismissRequest = { showPortDialog = false },
            title = { Text(stringResource(R.string.mcp_builtin_port_edit)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.mcp_builtin_port_edit_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    DialogTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                MinisTextButton(onClick = {
                    val p = portText.toIntOrNull()
                    if (p != null && p in McpHttpServer.MIN_PORT..McpHttpServer.MAX_PORT && !builtinServerBusy) {
                        builtinServerBusy = true
                        showPortDialog = false
                        scope.launch {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                mcpStore?.setPort(p)
                            }
                            builtinServerBusy = false
                            if (mcpState.status == McpServerManager.Status.RUNNING) {
                                McpServerManager.restart()
                            }
                        }
                    }
                }) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                MinisTextButton(onClick = { showPortDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    // ─── 内置 Server：Token 对话框 ──────────────────────────────────────
    if (showTokenDialog) {
        val currentToken = mcpConfig.token
        AlertDialog(
            onDismissRequest = { showTokenDialog = false },
            title = { Text(stringResource(R.string.mcp_builtin_token_dialog_title)) },
            text = {
                Column {
                    Text(
                        currentToken?.let { it.take(4) + "****" + it.takeLast(4) }
                            ?: stringResource(R.string.mcp_builtin_token_not_generated),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                    Text(
                        stringResource(R.string.mcp_builtin_token_dialog_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Row {
                    MinisTextButton(onClick = {
                        if (builtinServerBusy) return@MinisTextButton
                        builtinServerBusy = true
                        scope.launch {
                            // [T-mcp-disk-io] Token generation writes the config store off-main, guarded by builtinServerBusy.
                            val newToken = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                mcpStore?.regenerateToken()
                            }
                            builtinServerBusy = false
                            if (newToken != null) {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(newToken))
                                android.widget.Toast.makeText(context, context.getString(R.string.mcp_builtin_token_regenerated_toast), android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) { Text(stringResource(R.string.mcp_builtin_token_regenerate)) }
                    currentToken?.let {
                        MinisTextButton(onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(it))
                            android.widget.Toast.makeText(context, context.getString(R.string.mcp_export_copied), android.widget.Toast.LENGTH_SHORT).show()
                        }) { Text(stringResource(R.string.common_copy)) }
                    }
                }
            },
            dismissButton = {
                MinisTextButton(onClick = { showTokenDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    // ─── 内置 Server：Shell 策略对话框 ────────────────────────────────
    if (showShellPolicyDialog) {
        AlertDialog(
            onDismissRequest = { showShellPolicyDialog = false },
            title = { Text(stringResource(R.string.mcp_builtin_shell_dialog_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.mcp_builtin_shell_dialog_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = mcpConfig.shellPolicy == McpServerConfigStore.SHELL_POLICY_AUTO,
                            onClick = {
                                mcpStore?.setShellPolicy(McpServerConfigStore.SHELL_POLICY_AUTO)
                            },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text("auto") }
                        SegmentedButton(
                            selected = mcpConfig.shellPolicy == McpServerConfigStore.SHELL_POLICY_STRICT,
                            onClick = {
                                mcpStore?.setShellPolicy(McpServerConfigStore.SHELL_POLICY_STRICT)
                            },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text("strict") }
                    }
                }
            },
            confirmButton = {
                MinisTextButton(onClick = { showShellPolicyDialog = false }) { Text(stringResource(R.string.common_done)) }
            },
        )
    }
}

// ─── Add Sheet (Form / Import tabs) ─────────────────────────────────────────

/** Add/Edit bottom sheet: add flow (Form/Import tabs) when [editServer] is null, else edit flow with Delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MCPAddSheet(
    mcpRepository: MCPRepository,
    envVarRepository: com.openminis.app.data.repository.EnvVarRepository?,
    editServer: MCPRepository.MCPServerConfig?,
    onDismiss: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    // [T-android-mcp-sheet-ime-occlusion] GH#44: open full-height so the keyboard doesn't cover lower fields.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    val isEdit = editServer != null

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // [T-android-mcp-sheet-ime-occlusion] GH#44: verticalScroll + imePadding keep fields reachable while the keyboard is up.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .padding(bottom = 32.dp)
                .imePadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (isEdit) R.string.mcp_edit else R.string.mcp_add),
                style = MaterialTheme.typography.titleMedium,
            )

            if (!isEdit) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }) {
                        Text(stringResource(R.string.mcp_tab_form), modifier = Modifier.padding(12.dp))
                    }
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }) {
                        Text(stringResource(R.string.mcp_tab_import), modifier = Modifier.padding(12.dp))
                    }
                }
            }

            if (isEdit || selectedTab == 0) {
                McpFormTab(
                    mcpRepository = mcpRepository,
                    envVarRepository = envVarRepository,
                    editServer = editServer,
                    onDone = onDismiss,
                    onRequestDelete = onRequestDelete,
                )
            } else {
                MCPImportTab(mcpRepository = mcpRepository, onDone = onDismiss)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MCPImportTab(
    mcpRepository: MCPRepository,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    // [T-mcp-import-debounce] Debounced to one parse per 300 ms of typing silence.
    var previewCount by remember { mutableStateOf(0) }
    LaunchedEffect(text) {
        kotlinx.coroutines.delay(300)
        val t = text
        previewCount = if (t.isBlank()) 0
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            mcpRepository.previewImport(t)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.mcp_import_instruction),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DialogTextField(
            value = text,
            onValueChange = { text = it; errorText = null },
            placeholder = stringResource(R.string.mcp_import_placeholder),
            singleLine = false,
            modifier = Modifier.height(200.dp),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        )
        if (text.isNotBlank()) {
            Text(
                stringResource(R.string.mcp_import_found, previewCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (errorText != null) {
            Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            MinisTextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) }
            MinisTextButton(
                onClick = {
                    val imported = mcpRepository.importJSON(text)
                    if (imported.isEmpty()) errorText = context.getString(R.string.mcp_import_none)
                    else onDone()
                },
                enabled = previewCount > 0,
            ) { Text(stringResource(R.string.mcp_import_submit)) }
        }
    }
}

