package com.openminis.app.ui.settings

import com.openminis.app.ui.theme.IosBlue
import com.openminis.app.ui.theme.IosGray
import com.openminis.app.ui.theme.IosGreen
import com.openminis.app.ui.theme.IosIndigo
import com.openminis.app.ui.theme.IosOrange
import com.openminis.app.ui.theme.IosTeal
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.FrontHand
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.openminis.app.ui.components.MinisCenterTopBar
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.openminis.app.ProjectRepo
import com.openminis.app.BuildConfig
import com.openminis.app.R
import com.openminis.app.knowledge.AppNotes
import com.openminis.app.knowledge.AppNotesStore
import com.openminis.app.ui.components.openExternalUrl
import com.openminis.app.ui.theme.m3Icon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onProvidersClick: () -> Unit,
    onModelGroupsClick: () -> Unit,
    // [T-model-connection] 设置里「模型与连接」聚合页；默认回落到原有分工，
    // 未接线时行为与旧版一致。
    onModelConnectionClick: () -> Unit = onProvidersClick,
    onRootfsClick: () -> Unit = {},
    onBackupClick: () -> Unit = {},
    // [port-upstream-1.16] Settings > Network (Routing / Tailscale / Proxies).
    onNetworkClick: () -> Unit = {},
    onEnvVarsClick: () -> Unit = {},
    onSkillsClick: () -> Unit = {},
    onMultiAgentClick: () -> Unit = {},
    onTerminalClick: () -> Unit = {},
    onMemoryClick: () -> Unit = {},
    // [T-mcp-integration-android] MCP Integrations page, listed directly below
    // Memory. Default no-op for callers that haven't wired the route yet.
    onMcpClick: () -> Unit = {},
    onPluginMarketClick: () -> Unit = {},
    // [T-soul-md] Soul settings page lives between Skills and Memory in the
    // Agent Runtime section; default no-op for callers that haven't wired
    // the route yet.
    onSoulClick: () -> Unit = {},
    // [T-dead-character-extras] onEvolutionClick removed: no Settings row ever
    // invoked it (the Evolution entry migrated into the Memory hub).
    onPermissionsClick: () -> Unit = {},
    onUsageClick: () -> Unit = {},
    onAppearanceClick: () -> Unit = {},
    onLogsClick: () -> Unit = {},
    // T219-2: Mount External Folders entry. Default no-op for any caller
    // that hasn't wired the route yet.
    onMountedFoldersClick: () -> Unit = {},
    // T235: Shared Folders entry (Shared / Skills / Memory). Default no-op
    // for back-compat with callers wired before T235.
    onSharedFoldersClick: () -> Unit = {},
    // T50: Background & Notifications screen (battery optimisation +
    // OEM autostart guidance). Default no-op so older callers/tests
    // don't need to be retrofitted.
    onBackgroundClick: () -> Unit = {},
    onWebSearchClick: () -> Unit = {},
    // [GH#131] Lifecycle hooks (session start / response / end → sandbox script).
    onLifecycleHooksClick: () -> Unit = {},
    // [T-dead-character-extras] onCharacterExtrasClick removed: no row invoked
    // it, so the CHARACTER_EXTRAS page was unreachable — deleted along with
    // its navigation destination.
    onTranslateClick: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
    onBrowserSettings: () -> Unit = {},
    onAboutClick: () -> Unit = {},
) {
    val context = LocalContext.current
    var showFeedbackSheet by remember { mutableStateOf(false) }
    // [T-ssh-workspace] (#32) Inline host-management sheet (no nav route).
    var showSshWorkspaceSheet by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            MinisCenterTopBar(
                title = { Text(stringResource(R.string.settings_title)) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            // -- LLM Providers --
            SettingsSection(
                header = stringResource(R.string.settings_section_llm_providers),
                footer = stringResource(R.string.settings_section_llm_providers_footer),
            ) {
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Lock),
                    iconColor = IosBlue,
                    title = stringResource(R.string.model_connection_title),
                    onClick = onModelConnectionClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.BarChart),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_token_usage),
                    subtitle = stringResource(R.string.settings_token_usage_subtitle),
                    onClick = onUsageClick,
                    showDivider = false,
                )
            }

            // -- Appearance --
            SettingsSection(header = stringResource(R.string.settings_section_appearance)) {
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Palette),
                    iconColor = IosIndigo,
                    title = stringResource(R.string.settings_section_appearance),
                    subtitle = stringResource(R.string.settings_appearance_subtitle),
                    onClick = onAppearanceClick,
                    showDivider = false,
                )
            }

            // -- Agent Runtime --
            SettingsSection(header = stringResource(R.string.settings_section_agent_runtime)) {
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Groups),
                    iconColor = IosIndigo,
                    title = stringResource(R.string.settings_multi_agent),
                    subtitle = stringResource(R.string.settings_multi_agent_subtitle),
                    onClick = onMultiAgentClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Extension),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_skills),
                    subtitle = stringResource(R.string.settings_skills_subtitle),
                    onClick = onSkillsClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.AutoAwesome),
                    iconColor = IosOrange,
                    title = stringResource(R.string.settings_soul),
                    subtitle = stringResource(R.string.settings_soul_subtitle),
                    onClick = onSoulClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Psychology),
                    iconColor = IosIndigo,
                    title = stringResource(R.string.settings_memory),
                    subtitle = stringResource(R.string.settings_memory_subtitle),
                    onClick = onMemoryClick,
                )
                // Evolution lives inside Memory. Translation lives on the message bubble.
                // [T-mcp-integration-android] MCP Integrations — directly below Memory.
                // [T-android-mcp-icon-distinct] Dashboard (2x2 block grid) instead of
                // Extension so MCP no longer shares the Skills row's puzzle-piece icon —
                // the grid reads as "multiple composed blocks/servers". teal unchanged.
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Dashboard),
                    iconColor = IosTeal,
                    title = stringResource(R.string.settings_mcp),
                    subtitle = stringResource(R.string.settings_mcp_subtitle),
                    onClick = onMcpClick,
                    showDivider = false,
                )
            }

            // [T-settings-ia-split] 原本 10 项的「Agent 运行时」拆成两组。
            // 上组回答「它能做什么」（多智能体 / 技能 / 灵魂 / 记忆 / MCP），
            // 下组回答「它怎么做事」（联网、生命周期、翻译、插件市场、环境变量）。
            // 原顺序里两类是交错的（联网夹在技能和灵魂之间），找 MCP 和找翻译
            // 要翻同一份长列表；重排后每组内部是同一类问题。
            SettingsSection(header = stringResource(R.string.settings_section_agent_behavior)) {
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.TravelExplore),
                    iconColor = IosGreen,
                    title = stringResource(R.string.settings_web_search),
                    subtitle = stringResource(R.string.settings_web_search_subtitle),
                    onClick = onWebSearchClick,
                )
                // [GH#131] Session lifecycle hooks (start / response / end).
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Build),
                    iconColor = IosOrange,
                    title = stringResource(R.string.settings_lifecycle_hooks),
                    subtitle = stringResource(R.string.settings_lifecycle_hooks_subtitle),
                    onClick = onLifecycleHooksClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Translate),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_translate),
                    subtitle = stringResource(R.string.settings_translate_subtitle),
                    onClick = onTranslateClick,
                )
                // [T-soul-md] insertion between Skills and Memory per spec.
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Extension),
                    iconColor = IosOrange,
                    title = stringResource(R.string.plugin_market_title),
                    subtitle = stringResource(R.string.plugin_market_subtitle),
                    onClick = onPluginMarketClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Terminal),
                    iconColor = IosGreen,
                    title = stringResource(R.string.settings_env_vars),
                    subtitle = stringResource(R.string.settings_env_vars_subtitle),
                    onClick = onEnvVarsClick,
                    showDivider = false,
                )
            }

            SettingsSection(header = stringResource(R.string.settings_section_tools)) {
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Terminal),
                    iconColor = IosIndigo,
                    title = stringResource(R.string.sessionlist_shell_terminal),
                    subtitle = stringResource(R.string.settings_section_tools),
                    onClick = onTerminalClick,
                )
                // [T-ssh-workspace] (#32) SSH host registry + connection test.
                // Hosted inline as a sheet — AppNavigation is pinned at its
                // architecture ceiling, so this destination does not get a
                // nav route. Per-session binding lives in the chat menu.
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Dns),
                    iconColor = IosTeal,
                    title = stringResource(R.string.ssh_workspace_menu_title),
                    subtitle = stringResource(R.string.ssh_hosts_row_subtitle),
                    onClick = { showSshWorkspaceSheet = true },
                )
                // [T-tool-approval-removed] 审批门按 LO 裁决移除。
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Language),
                    iconColor = IosGreen,
                    title = stringResource(R.string.sessionlist_open_browser),
                    subtitle = stringResource(R.string.sessionlist_browser_settings),
                    onClick = onOpenBrowser,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Settings),
                    iconColor = IosGray,
                    title = stringResource(R.string.sessionlist_browser_settings),
                    subtitle = null,
                    onClick = onBrowserSettings,
                    showDivider = false,
                )
            }

            // -- Storage --
            SettingsSection(header = stringResource(R.string.settings_section_storage)) {
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Inventory2),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_section_storage),
                    subtitle = stringResource(R.string.settings_storage_subtitle),
                    onClick = onRootfsClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Folder),
                    iconColor = IosGreen,
                    title = stringResource(R.string.settings_shared_folders),
                    subtitle = stringResource(R.string.settings_shared_folders_subtitle),
                    onClick = onSharedFoldersClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.FolderShared),
                    iconColor = IosOrange,
                    title = stringResource(R.string.settings_mount_external_folders),
                    subtitle = stringResource(R.string.settings_mount_external_folders_subtitle),
                    onClick = onMountedFoldersClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Backup),
                    iconColor = IosGreen,
                    title = stringResource(R.string.settings_backup_restore),
                    subtitle = stringResource(R.string.settings_backup_restore_subtitle),
                    onClick = onBackupClick,
                    showDivider = false,
                )
            }

            // -- Network [port-upstream-1.16] --
            // [T-settings-ia-split] 网络与权限原本各是一个单条目分组，
            // 两行标题只为两行内容。它们同属「系统级配置」（能连什么、
            // 被允许做什么），合并后标题数与内容数匹配。
            SettingsSection(header = stringResource(R.string.settings_section_system)) {
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Wifi),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_network_title),
                    subtitle = stringResource(R.string.settings_network_subtitle),
                    onClick = onNetworkClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Shield),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_section_permissions),
                    subtitle = stringResource(R.string.settings_permissions_subtitle),
                    // [T-settings-single-permissions-entry] One entry: the
                    // permissions page also carries the OS-level grants
                    // (a11y repair, OEM keep-alive, voice-correction consent)
                    // that used to live on a separate screen.
                    onClick = onPermissionsClick,
                    showDivider = false,
                )
            }

            // -- Runtime & diagnostics --
            // [T-settings-ia-split] 后台通知与日志原本是两个单条目分组，
            // 各占一行标题。它们回答同一类问题（应用在后台怎么运行、出问题
            // 去哪看），合并后少一层标题，也少一次视觉跳跃。
            SettingsSection(
                header = stringResource(R.string.settings_section_runtime),
                footer = stringResource(R.string.bg_section_footer),
            ) {
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.BatteryFull),
                    iconColor = IosOrange,
                    title = stringResource(R.string.bg_section_header),
                    subtitle = stringResource(R.string.bg_section_subtitle),
                    onClick = onBackgroundClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Description),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_section_logs),
                    subtitle = stringResource(R.string.settings_logs_subtitle),
                    onClick = onLogsClick,
                    showDivider = false,
                )
            }

            // -- About --
            SettingsSection(header = stringResource(R.string.settings_section_about)) {
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Info),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_about_minis),
                    subtitle = stringResource(R.string.settings_about_subtitle),
                    onClick = onAboutClick,
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.FrontHand),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_privacy_policy),
                    subtitle = null,
                    // iOS canonical URL — ContentView.swift / AddProviderView.swift
                    onClick = { openExternalUrl(context, "https://openminis.github.io/privacy-policy.html") },
                )
                SettingsRow(
                    icon = m3Icon(Icons.Outlined.Feedback),
                    iconColor = IosBlue,
                    title = stringResource(R.string.settings_feedback),
                    subtitle = null,
                    onClick = { showFeedbackSheet = true },
                    showDivider = false,
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    // [T-ssh-workspace] (#32) SSH hosts: add / test / remove. Inline sheet,
    // same hosting style as the feedback sheet above.
    if (showSshWorkspaceSheet) {
        SshHostsManagerSheet(onDismiss = { showSshWorkspaceSheet = false })
    }

    if (showFeedbackSheet) {
        ModalBottomSheet(onDismissRequest = { showFeedbackSheet = false }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                // [v3-P2-2] Was a private FeedbackSheetItem; the shared
                // SettingsRow covers it — bare icon via the `leading` slot
                // (no accent tile), no chevron, no divider.
                SettingsRow(
                    title = stringResource(R.string.settings_submit_github_issues),
                    leading = {
                        Icon(
                            imageVector = m3Icon(Icons.Outlined.BugReport),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    onClick = {
                        showFeedbackSheet = false
                        openExternalUrl(context, buildBugReportUrl())
                    },
                    showChevron = false,
                    showDivider = false,
                )
                SettingsRow(
                    title = stringResource(R.string.settings_feedback_telegram),
                    leading = {
                        Icon(
                            imageVector = m3Icon(Icons.AutoMirrored.Outlined.Send),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    onClick = {
                        showFeedbackSheet = false
                        openExternalUrl(context, "https://t.me/+2NzhOJuzRyI1YmM1")
                    },
                    showChevron = false,
                    showDivider = false,
                )
                SettingsRow(
                    title = stringResource(R.string.settings_feedback_email),
                    leading = {
                        Icon(
                            imageVector = m3Icon(Icons.Outlined.Email),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    onClick = {
                        showFeedbackSheet = false
                        openExternalUrl(context, buildFeedbackMailto())
                    },
                    showChevron = false,
                    showDivider = false,
                )
            }
        }
    }
}

/**
 * Build the GitHub Issues "new bug report" URL with the body pre-filled
 * from the existing bug-report template. Platform / OS version / app
 * version / device model are injected so the report arrives ready to
 * triage instead of asking the user to fill in environment details.
 *
 * URL shape:
 *   https://github.com/OpenMinis/OpenMinis/issues/new
 *     ?template=bug_report.md
 *     &title=[Bug]
 *     &body=<percent-encoded markdown>
 *
 * The body is a Markdown template with sections for Problem Summary,
 * Basic Information (table — auto-filled), Steps to Reproduce, Error
 * Details (fenced code block), Expected Behavior, and Additional
 * Information.
 */
private fun buildBugReportUrl(): String {
    val osVersion = android.os.Build.VERSION.RELEASE
    val sdkInt = android.os.Build.VERSION.SDK_INT
    val versionName = BuildConfig.VERSION_NAME
    val versionCode = BuildConfig.VERSION_CODE
    val manufacturer = android.os.Build.MANUFACTURER
    val model = android.os.Build.MODEL

    // Body matches the spec template. Triple-backtick fences are written
    // as "```" — they survive percent-encoding cleanly. Indentation here
    // is significant: trimIndent() removes the common Kotlin indentation
    // but preserves the Markdown structure as-is.
    val body = """
        ## 📝 Problem Summary

        <!-- Briefly describe the issue you encountered -->


        ## 📱 Basic Information

        | Field | Value |
        |-------|-------|
        | Platform | Android |
        | OS Version | Android $osVersion (API $sdkInt) |
        | Minis Version | $versionName (build $versionCode) |
        | Device Model | $manufacturer $model |

        ## 🔁 Steps to Reproduce

        1.
        2.
        3.

        ## ❌ Error Details

        ```
        paste error here
        ```

        ## ✅ Expected Behavior



        ## 🗂️ Additional Information

    """.trimIndent()

    val encodedBody = java.net.URLEncoder.encode(body, "UTF-8")
    // Title carries a "[Bug] " prefix with a trailing space so the cursor
    // lands after it on GitHub's page; encode the space as %20 explicitly
    // since URLEncoder turns spaces into '+' which GitHub also accepts but
    // the spec calls for the literal "[Bug] " form.
    val title = java.net.URLEncoder.encode("[Bug] ", "UTF-8")
    return ProjectRepo.ISSUES_NEW_URL +
        "?template=bug_report.md" +
        "&title=$title" +
        "&body=$encodedBody"
}

/**
 * Compose a `mailto:` URL with a prefilled subject and body that include
 * app version, Android version, and device model. Mirrors iOS
 * `ContentView.makeFeedbackEmailURL()`.
 */
private fun buildFeedbackMailto(): String {
    val body = """
        Please describe your feedback:


        ---
        App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})
        Android Version: ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})
        Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}

        Screenshot (optional): Please attach a screenshot if relevant.
    """.trimIndent()
    val subject = java.net.URLEncoder.encode("Minis Feedback", "UTF-8")
    val encodedBody = java.net.URLEncoder.encode(body, "UTF-8")
    return "mailto:dev@openminis.app?subject=$subject&body=$encodedBody"
}

// [v3-P2-2] The private SettingsSection / SettingsItem / FeedbackSheetItem
// that used to live here were folded into the shared primitives in
// SettingsComponents.kt (SettingsSection / SettingsRow). The feedback-sheet
// rows keep their bare-icon look via SettingsRow's `leading` slot instead of
// a private composable.


