package com.openminis.app.ui.chat

// [T-android-split-chat] Tool-detail sheet + reveal/editor helpers extracted
// verbatim from ChatScreen.kt: ToolDetailSheet, extractShellCommand,
// extractPartialJsonString, chunkToolOutput, initialRevealChunks,
// LazyRevealToolText, EditorCard. Imports trimmed after ChatScreen.kt split.
// Externally-called ones are internal; cluster-only ones stay private.

import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material.icons.filled.Schedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Terminal
import com.openminis.app.R
import com.openminis.app.ui.DisplayBitmapLimits
import com.openminis.app.logging.AppLogger
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.key
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.sp
import com.openminis.app.ui.theme.ChatColors
import com.openminis.app.ui.theme.m3Icon
import com.openminis.app.ui.tokens.MinisTypography
/**
 * The page URL a `browser_use` block points at: [block]'s live `browserURL` →
 * its own `url` argument ([argsUrl]) → the nearest PRECEDING `browser_use`
 * block's URL, which is what a `click` / `screenshot` / `scroll` action that
 * carries no url falls back to (mirrors iOS `resolvedBrowserURL`).
 *
 * The sheet header's "open in browser" action and the body's URL bar used to
 * hand-maintain two copies of this walk, and the body's copy was missing the
 * `browser_use` filter on the back-scan — so for the same block the pill could
 * show a file path (any earlier tool's `toolArgs.url`-shaped field) while the
 * header opened something else, even though the header comment promised they
 * resolve "the same way". One helper, one rule.
 */
private fun resolveBrowserUrl(
    block: AssistantBlock,
    toolBlocks: List<AssistantBlock>,
    argsUrl: String,
): String =
    block.browserURL?.takeIf { it.isNotEmpty() }
        ?: argsUrl.takeIf { it.isNotEmpty() }
        ?: run {
            val idx = toolBlocks.indexOfFirst { it.id == block.id }
            if (idx > 0) {
                (idx - 1 downTo 0).firstNotNullOfOrNull { i ->
                    val prev = toolBlocks[i]
                    if (prev.toolName != "browser_use") return@firstNotNullOfOrNull null
                    prev.browserURL?.takeIf { it.isNotEmpty() }
                        ?: try {
                            org.json.JSONObject(prev.toolArgs)
                                .optString("url", "")
                                .takeIf { it.isNotEmpty() }
                        } catch (_: Exception) { null }
                }
            } else null
        } ?: ""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToolDetailSheet(
    toolBlocks: List<AssistantBlock>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    onOpenTerminalWithCommand: (String) -> Unit = {},
    onOpenBrowserForUrl: (String) -> Unit = {},
    onOpenSpillPath: (String) -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var currentIdx by remember { mutableStateOf(initialIndex.coerceIn(0, toolBlocks.lastIndex.coerceAtLeast(0))) }
    val block = toolBlocks.getOrNull(currentIdx)
    if (block == null) {
        // Dismissing during composition crashes the activity and the foreground
        // service leaves the process alive on the launcher.
        androidx.compose.runtime.LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val isLive = block.toolStatus == ToolBlockStatus.RUNNING ||
        block.toolStatus == ToolBlockStatus.STREAMING ||
        block.toolStatus == ToolBlockStatus.PENDING
    val toolAccent = toolAccentColor(block.toolName)
    val dim = Dims.dimens
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .background(ChatColors.secondaryBg),
        ) {
            // ── Top Nav Bar (iOS: X button + "Minis Computer" + action button) ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChatColors.sheetHeaderBg)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Close button (iOS: xmark in circle)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(ChatColors.secondaryBg, CircleShape)
                        .border(0.5.dp, ChatColors.inputIconBorder, CircleShape)
                        .clip(CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        m3Icon(Icons.Default.Close),
                        contentDescription = "Close",
                        tint = ChatColors.primaryText,
                        modifier = Modifier.size(16.dp),
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // [T-step-timestamp v3 aa8b1128] Sheet header reverted to a single-line title. The HH:mm:ss + duration line was moved out to the inline ToolCallPill's trailing column (under
                // the elapsed-duration text) so it sits next to where the
                // user is already scanning timing info.
                Text(
                    text = stringResource(R.string.tool_detail_title),
                    fontSize = MinisTypography.title,
                    fontWeight = FontWeight.SemiBold,
                    color = ChatColors.primaryText,
                )

                Spacer(modifier = Modifier.weight(1f))

                // Action button: dispatches per tool kind.
                //  - shell_execute → opens the in-app terminal pre-filled
                //    with the running command (mirrors iOS ToolLiveSheet
                //    `Button { showTerminal = true }` →
                //    `ISHTerminalView(initCommand: shell command)`).
                //  - browser_use → fires Intent.ACTION_VIEW for the
                //    resolved page URL so the user can jump to the system
                //    browser (or any chooser) and continue from there.
                //  - everything else → still copies the tool output to clipboard.
                val clipboardManager = LocalClipboardManager.current
                val actionContext = LocalContext.current
                var copyDone by remember { mutableStateOf(false) }
                val isShellTool = block.toolName == "shell_execute"
                val isBrowserTool = block.toolName == "browser_use"
                val toolArgsForAction = remember(block.toolArgs) {
                    try { org.json.JSONObject(block.toolArgs) } catch (_: Exception) { org.json.JSONObject() }
                }
                // Resolve the browser URL through [resolveBrowserUrl], the SAME
                // helper the URL pill below uses, so the top-right action and
                // the pill can never name two different pages.
                val browserActionUrl = remember(block.id, block.browserURL, block.toolArgs, toolBlocks) {
                    if (!isBrowserTool) ""
                    else resolveBrowserUrl(
                        block,
                        toolBlocks,
                        toolArgsForAction.optString("url", ""),
                    )
                }
                val hasBrowserUrl = isBrowserTool && browserActionUrl.isNotEmpty()
                val spillPath = remember(block.content, block.toolName) {
                    com.openminis.app.tools.ToolOutputSpill.parseGuestPath(block.content, storedToolName = block.toolName)
                }
                if (spillPath != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(ChatColors.secondaryBg, CircleShape)
                            .border(0.5.dp, ChatColors.inputIconBorder, CircleShape)
                            .clip(CircleShape)
                            .clickable { onOpenSpillPath(spillPath) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            m3Icon(Icons.Default.Description),
                            contentDescription = stringResource(R.string.tool_detail_open_full_output),
                            tint = ChatColors.primaryText,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(ChatColors.secondaryBg, CircleShape)
                        .border(0.5.dp, ChatColors.inputIconBorder, CircleShape)
                        .clip(CircleShape)
                        .clickable {
                            if (isShellTool) {
                                val command = extractShellCommand(toolArgsForAction, block)
                                if (command.isNotBlank() && command != SHELL_COMMAND_PLACEHOLDER) {
                                    AppLogger.info(
                                        "ChatScreen",
                                        "opening terminal with prefill: ${command.take(120)}",
                                    )
                                    onDismiss()
                                    onOpenTerminalWithCommand(command)
                                }
                            } else if (hasBrowserUrl) {
                                // Mirror iOS ToolLiveSheet: nav-bar globe routes back into the Session WebView pool (BrowserTabPool.selectOrCreateTabForURL) so an existing browser_use tab for this
                                // URL is reused; otherwise a new tab is spawned and loaded. Avoids dumping the
                                // user into a system chooser for what is
                                // already a live in-app browser session.
                                AppLogger.info(
                                    "ChatScreen",
                                    "browser_use action → open in session pool: ${browserActionUrl.take(160)}",
                                )
                                onOpenBrowserForUrl(browserActionUrl)
                            } else if (block.content.isNotEmpty()) {
                                clipboardManager.setText(AnnotatedString(block.content))
                                copyDone = true
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        when {
                            copyDone -> m3Icon(Icons.Default.Check)
                            isShellTool -> m3Icon(Icons.Default.Terminal)
                            isBrowserTool -> m3Icon(Icons.Outlined.Public)
                            else -> m3Icon(Icons.Default.ContentCopy)
                        },
                        // [T-tool-detail-i18n] Were bare English literals in all 17 locales.
                        contentDescription = when {
                            isShellTool -> stringResource(R.string.tool_detail_open_in_terminal)
                            isBrowserTool -> stringResource(R.string.tool_detail_open_in_session_browser)
                            else -> stringResource(R.string.common_copy)
                        },
                        tint = ChatColors.primaryText,
                        modifier = Modifier.size(16.dp),
                    )
                }
                LaunchedEffect(copyDone) {
                    if (copyDone) {
                        kotlinx.coroutines.delay(2000)
                        copyDone = false
                    }
                }
            }

            // Divider
            HorizontalDivider(thickness = 1.dp, color = ChatColors.sheetHeaderBorder)

            // ── Content Area (iOS: tool-specific rendering) ──
            val outputScrollState = rememberScrollState()
            // [P1-21] One-shot args resolution per toolArgs change: the JSONObject parse AND the streaming partial-JSON fallbacks for every key the branches below need were previously re-run on
            // each recomposition (the `.ifEmpty { extractPartialJsonString… }` chains). Resolving them here inside the same remember makes
            // them allocation-once per args buffer; values are pure functions
            // of block.toolArgs, so this is byte-equivalent.
            val toolArgsResolved = remember(block.toolArgs) {
                val obj = try {
                    org.json.JSONObject(block.toolArgs)
                } catch (_: Exception) {
                    org.json.JSONObject()
                }
                fun res(key: String): String =
                    obj.optString(key, "").ifEmpty { extractPartialJsonString(key, block.toolArgs) ?: "" }
                ToolArgsResolved(
                    obj = obj,
                    path = res("path"),
                    oldString = res("old_string"),
                    newString = res("new_string"),
                    content = res("content"),
                    keywords = res("keywords"),
                )
            }
            val toolArgsObj = toolArgsResolved.obj

            // [G-batch tool cards] Dual-channel result cards: derived at render
            // time from (toolName, args, result text) by cards/CardDerivers.kt —
            // the model channel (block.content) is untouched. Emits nothing when
            // no card derives, so every branch below is unchanged otherwise.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                com.openminis.app.cards.ToolCardSection(
                    toolName = block.toolName,
                    argsJson = block.toolArgs,
                    resultText = block.content,
                    callId = block.id,
                    imagePath = block.imageFilePath,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    when (block.toolName) {
                    // ── Shell: black rounded terminal card (mirrors iOS ToolLiveSheet) ──
                    "shell_execute" -> {
                        val command = extractShellCommand(toolArgsObj, block)
                        // [T-shell-detail-dedupe GH#339] The card prints `$ command`
                        // itself; a persisted block whose content still starts with
                        // that same echoed line would show the command twice.
                        val outputText = remember(block.content, command) {
                            stripShellCommandEcho(block.content, command)
                        }
                        // T141: monitor active only while the tool is still running;
                        // sheet may stay open after the run completes (user reading
                        // output), and we don't want a stuck HUD there.
                        val sheetMonitor = rememberSystemResourceMonitor(active = isLive)
                        // BoxWithConstraints lets us mirror the iOS GeometryReader
                        // computation `cardWidth = width - 24; cardMinHeight =
                        // cardWidth * 3/4` so the terminal card stays at a 4:3
                        // floor when output is short (ToolLiveSheet.swift L1490).
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp)
                                .padding(top = 12.dp, bottom = 16.dp),
                        ) {
                            // T177 / T179: card grows from a 4:3 floor and fills the surrounding weight(1f) Box so the footer sits directly beneath it. The outer
                            // ModalBottomSheet column is already clamped at 0.85f viewport, so the card's effective max height is automatically the sheet body minus
                            // header + footer — no separate cardMaxHeight cap needed (and a 55%-screen cap was actively wrong: it left a ~200dp gray gap between the
                            // card's bottom edge and the footer Column on tall devices, which is the T179 user report).
                            // Internal verticalScroll takes over once the
                            // command + output exceed the card height.
                            val cardMinHeight = maxWidth * 3f / 4f
                            // T141 ribbon's measured height (vertical 2.5dp +
                            // 11sp text ≈ 22dp). Reserve enough bottom padding
                            // inside the scroll content so the last output line
                            // never slides under the HUD when scrolled to end.
                            val hudReservePadding = if (isLive) 28.dp else 0.dp
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .heightIn(min = cardMinHeight)
                                    .clip(RoundedCornerShape(dim.radiusMd3.dp))
                                    .background(MinisTokens.colors.terminalBg.tc)
                                    .border(
                                        width = 0.5.dp,
                                        color = MinisTokens.colors.terminalBorder.tc,
                                        shape = RoundedCornerShape(dim.radiusMd3.dp),
                                    ),
                            ) {
                                // [P1-14] Plain text — no SelectionContainer here. This whole subtree lives inside the ToolDetailSheet ModalBottomSheet (its own
                                // window/composition, hoisted out of the chat LazyColumn), so there is no outer chat-list registrar to conflict with and the
                                // T193 nested-container rationale no longer applies. The sheet header carries a dedicated copy action for the output, and a
                                // selection container would only fight the linkified URLs and the
                                // pinned HUD for gestures.
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(outputScrollState)
                                        .padding(14.dp)
                                        .padding(bottom = hudReservePadding),
                                ) {
                                    Text(
                                        text = "$ $command",
                                        fontSize = MinisTypography.code,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color.White,
                                        lineHeight = MinisTypography.lineCode,
                                    )
                                    if (outputText.isNotEmpty()) {
                                        // T38: linkify http/https URLs in shell output so the user can
                                        // tap them to open the in-app web preview (matches iOS
                                        // TerminalCanvasView.addURLLinks → MinisOpenURLBroker).
                                        val urlClick = LocalMarkdownUrlClickHandler.current
                                        val linkified = remember(outputText, urlClick) {
                                            if (urlClick != null) {
                                                com.openminis.app.ui.util.linkifyUrls(
                                                    text = outputText,
                                                    onClick = urlClick,
                                                    linkColor = Color(0xFF7CC4FF), // light blue on dark terminal bg
                                                )
                                            } else androidx.compose.ui.text.AnnotatedString(outputText)
                                        }
                                        Text(
                                            text = linkified,
                                            fontSize = MinisTypography.code,
                                            fontFamily = FontFamily.Monospace,
                                            color = RawC.systemGreen.tc,  // iOS .green
                                            lineHeight = MinisTypography.lineCode,
                                        )
                                    }
                                }
                                // T141 / T173 / T177: live CPU/MEM HUD ribbon overlaid on the card's bottom edge, *outside* the verticalScroll so it stays pinned even
                                // when the command/output content scrolls.
                                // Mirrors iOS ToolLiveSheet.swift L1523
                                // `.overlay(alignment: .bottom)`.
                                if (isLive) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .background(MinisTokens.colors.terminalHudBg.tc)
                                            .padding(vertical = 2.5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = sheetMonitor.formattedCpu(),
                                            fontSize = MinisTypography.codeSm,
                                            fontWeight = FontWeight.Medium,
                                            fontFamily = FontFamily.Monospace,
                                            color = RawC.systemGreen.tc,  // iOS .green
                                        )
                                        Text(
                                            text = sheetMonitor.formattedMem(),
                                            fontSize = MinisTypography.codeSm,
                                            fontWeight = FontWeight.Medium,
                                            fontFamily = FontFamily.Monospace,
                                            color = RawC.systemGreen.tc,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ── File Edit: mock-editor card (iOS ToolLiveSheet.swift L1051-1190) ──
                    // T131-B: replace the previous flat red/green stripes with a
                    // bordered card — title bar with `(size)` label, ribbon-style
                    // diff body (no inter-line gaps), and a `Edited <path> (detail)`
                    // footer once the tool finishes. minHeight=cardWidth × 3/4 keeps
                    // small diffs from collapsing into a thin stripe.
                    "file_edit" -> {
                        val path = toolArgsResolved.path
                        val fileName = if (path.contains("/")) path.substringAfterLast("/") else path
                        val oldStr = toolArgsResolved.oldString
                        val newStr = toolArgsResolved.newString

                        // T126-fix: the in-app theme override wins over the system
                        // setting; the light/dark pairs live in MinisColors now.
                        val tk = MinisTokens.colors
                        val cardBg = tk.editorCardBg.tc
                        val cardBorder = tk.editorCardBorder.tc
                        val redBg = tk.diffRemovedBg.tc
                        val redText = tk.diffRemovedText.tc
                        val greenBg = tk.diffAddedBg.tc
                        val greenText = tk.diffAddedText.tc

                        val bytes = (oldStr.toByteArray(Charsets.UTF_8).size +
                            newStr.toByteArray(Charsets.UTF_8).size)
                        val sizeLabel = when {
                            isLive -> "streaming…"
                            bytes < 1024 -> "$bytes B"
                            else -> "${bytes / 1024} KB"
                        }
                        // Mirrors iOS — pull `(N replacement(s), N bytes)` etc.
                        // out of the tool result to surface alongside the path.
                        val resultDetail = block.content
                            .takeIf { it.isNotEmpty() && !isLive }
                            ?.let { Regex("""\(([^)]+)\)""").find(it)?.value }

                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                        ) {
                            val cardMinHeight = maxWidth * 3f / 4f
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // T260: bound the Column to the parent
                                    // BoxWithConstraints' maxHeight so the inner
                                    // verticalScroll ribbon (Minis Computer sheet
                                    // edit-card body) actually scrolls. Without
                                    // fillMaxHeight the Column's vertical constraint
                                    // is unbounded, the inner Column.verticalScroll
                                    // degenerates (each row laid out at full height
                                    // instead of scrolling), and the overflow
                                    // bleeds past the parent Box(weight=1f) onto
                                    // the footer ("Minis is editing File / 2/3 /
                                    // prev-next" at L5094). Mirrors the shell
                                    // branch (L4489) which already does this.
                                    .fillMaxHeight()
                                    .heightIn(min = cardMinHeight)
                                    .clip(RoundedCornerShape(dim.radiusMd3.dp))
                                    .background(cardBg)
                                    .border(0.5.dp, cardBorder, RoundedCornerShape(dim.radiusMd3.dp)),
                            ) {
                                // Title bar — filename + (size) label
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(ChatColors.secondaryBg)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        m3Icon(Icons.Default.EditNote),
                                        contentDescription = null,
                                        tint = RawC.systemOrange.tc,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (fileName.isNotEmpty()) fileName else "(file)",
                                        fontSize = MinisTypography.code,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = FontFamily.Monospace,
                                        color = ChatColors.primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "($sizeLabel)",
                                        fontSize = MinisTypography.codeSm,
                                        color = if (isLive) Color(0xCCFF9500) else ChatColors.tertiaryText,
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = cardBorder)

                                // Diff ribbon — scrollable body, zero inter-line spacing.
                                // [P1-14] Plain diff lines — no SelectionContainer (see the shell
                                // branch above): the sheet renders in an isolated
                                // ModalBottomSheet window and has its own copy affordances, so
                                // nested text selection is unnecessary and would only compete
                                // with the scroll gesture.
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(outputScrollState),
                                    verticalArrangement = Arrangement.spacedBy(0.dp),
                                ) {
                                    if (oldStr.isNotEmpty()) {
                                        oldStr.lines().forEach { line ->
                                            Text(
                                                text = "- $line",
                                                fontSize = MinisTypography.code,
                                                fontFamily = FontFamily.Monospace,
                                                color = redText,
                                                lineHeight = MinisTypography.lineCodeDiff,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(redBg)
                                                    .padding(horizontal = 14.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    if (newStr.isNotEmpty()) {
                                        newStr.lines().forEach { line ->
                                            Text(
                                                text = "+ $line",
                                                fontSize = MinisTypography.code,
                                                fontFamily = FontFamily.Monospace,
                                                color = greenText,
                                                lineHeight = MinisTypography.lineCodeDiff,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(greenBg)
                                                    .padding(horizontal = 14.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }

                                // Footer — only after streaming completes and we have
                                // a path or a parenthesized detail to show.
                                if (!isLive && (path.isNotEmpty() || resultDetail != null)) {
                                    Spacer(modifier = Modifier.weight(1f))
                                    HorizontalDivider(thickness = 0.5.dp, color = cardBorder)
                                    Column(
                                        modifier = Modifier.padding(
                                            horizontal = 14.dp,
                                            vertical = 10.dp,
                                        ),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = stringResource(R.string.chat_tool_edited),
                                                fontSize = MinisTypography.code,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ChatColors.primaryText,
                                            )
                                            if (path.isNotEmpty()) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = path,
                                                    fontSize = MinisTypography.codeFoot,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = ChatColors.secondaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                        if (resultDetail != null) {
                                            Text(
                                                text = resultDetail,
                                                fontSize = MinisTypography.foot,
                                                color = ChatColors.tertiaryText,
                                                modifier = Modifier.padding(top = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ── File Read / File Write: editor-style with title bar (mirrors iOS fileEditorContent) ──
                    "file_read", "file_write" -> {
                        val path = toolArgsResolved.path
                        val fileName = if (path.contains("/")) path.substringAfterLast("/") else path
                        val displayText = if (block.toolName == "file_write") {
                            toolArgsResolved.content.ifEmpty { block.content }
                        } else {
                            block.content
                        }
                        EditorCard(
                            title = fileName.ifEmpty { "file" },
                            icon = if (block.toolName == "file_read") m3Icon(Icons.Default.Description)
                                   else Icons.AutoMirrored.Filled.NoteAdd,
                            iconTint = ChatColors.secondaryText,
                            titleColor = ChatColors.primaryText,
                            sizeColor = ChatColors.tertiaryText,
                            bodyText = displayText,
                            bodyColor = ChatColors.primaryText,
                            isStreaming = isLive,
                            scrollState = outputScrollState,
                            trailingText = if (block.toolName == "file_write" &&
                                block.content.isNotEmpty() && block.content != displayText) block.content else null,
                        )
                    }

                    // ── Browser: action capsule + URL bar + screenshot + result text ──
                    "browser_use" -> {
                        val action = toolArgsObj.optString("action", "")
                        val argsUrl = toolArgsObj.optString("url", "")
                        // [resolveBrowserUrl] — the same resolution the header
                        // action button uses, including the browser_use-only
                        // back-scan this site used to skip.
                        val resolvedUrl = resolveBrowserUrl(block, toolBlocks, argsUrl)
                        // Preview priority (matches iOS): live WebView snapshot while the
                        // tool is running → current block's saved imageFilePath → most
                        // recent preceding browser_use block's screenshot.
                        val liveBitmap = rememberBrowserLiveSnapshot(block)
                        // T285: decode off main thread. Pre-T285 this was a
                        // synchronous BitmapFactory.decodeFile inside `remember{}`
                        // — for a multi-MB browser screenshot it ran a ~150-350ms
                        // blocking decode on the composition thread, stuttering
                        // any concurrent navigation transition (chat → image
                        // preview is the worst case because that recomposition
                        // runs the same frame the destination begins to slide in).
                        // Decode goes through DisplayBitmapLimits.decodeFileForDisplay
                        // (sampled two-pass): oversized screenshots never reach Canvas at native size.
                        // Preserve the look-back-to-prev-browser_use semantics:
                        // try the current block's screenshot first, fall back to
                        // the most recent prior browser_use block's screenshot.
                        val savedBitmap by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
                            initialValue = null,
                            block.imageFilePath,
                            toolBlocks.map { it.imageFilePath },
                        ) {
                            value = withContext(Dispatchers.IO) {
                                block.imageFilePath?.let { path ->
                                    DisplayBitmapLimits.decodeFileForDisplay(path)
                                } ?: run {
                                    val blockIdx = toolBlocks.indexOfFirst { it.id == block.id }
                                    if (blockIdx <= 0) null
                                    else (blockIdx - 1 downTo 0).firstNotNullOfOrNull { i ->
                                        val prev = toolBlocks[i]
                                        if (prev.toolName == "browser_use" && prev.imageFilePath != null) {
                                            DisplayBitmapLimits.decodeFileForDisplay(prev.imageFilePath)
                                        } else null
                                    }
                                }
                            }
                        }
                        val screenshotBitmap = liveBitmap ?: savedBitmap

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(outputScrollState)
                                .padding(top = 12.dp, bottom = 16.dp),
                        ) {
                            // Action + URL capsules row (iOS: HStack { action capsule, URL capsule })
                            if (action.isNotEmpty() || resolvedUrl.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (action.isNotEmpty()) {
                                        Text(
                                            text = action,
                                            fontSize = MinisTypography.foot,
                                            fontWeight = FontWeight.SemiBold,
                                            // [T-apple-accent-pair] Accent fill + paired on-accent label.
                                            color = ChatColors.thinkingOn,
                                            modifier = Modifier
                                                .background(ChatColors.thinking, CircleShape)
                                                .padding(horizontal = 10.dp, vertical = 2.dp),
                                        )
                                    }
                                    if (resolvedUrl.isNotEmpty()) {
                                        val clipboardManager = LocalClipboardManager.current
                                        // iOS CopyableURLCapsule: Color(white: 0.85) fill,
                                        // Color(white: 0.35) text — distinct pill against sheet bg.
                                        Text(
                                            text = resolvedUrl,
                                            fontSize = MinisTypography.foot,
                                            color = MinisTokens.colors.urlCapsuleText.tc,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f)
                                                .background(MinisTokens.colors.urlCapsuleBg.tc, CircleShape)
                                                .clip(CircleShape)
                                                .clickable { clipboardManager.setText(AnnotatedString(resolvedUrl)) }
                                                .padding(horizontal = 10.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }

                            // Screenshot image (iOS: shadowed card)
                            if (screenshotBitmap != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                // aspectRatio binds the intrinsic bitmap ratio into the
                                // layout; without it, Image on a bitmap source ignores
                                // fillMaxWidth and draws at native px dimensions, causing
                                // wide screenshots to clip on the right.
                                val aspect = screenshotBitmap.width.toFloat() /
                                    screenshotBitmap.height.coerceAtLeast(1)
                                Image(
                                    bitmap = screenshotBitmap.asImageBitmap(),
                                    contentDescription = "Browser screenshot",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp)
                                        .aspectRatio(aspect)
                                        .shadow(8.dp, RoundedCornerShape(dim.radiusMd3.dp))
                                        .clip(RoundedCornerShape(dim.radiusMd3.dp)),
                                )
                            } else if (isLive) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp)
                                        .height(200.dp)
                                        .clip(RoundedCornerShape(dim.radiusMd3.dp))
                                        .background(ChatColors.secondaryBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp,
                                            color = ChatColors.link,
                                        )
                                        Text(stringResource(R.string.loading), fontSize = MinisTypography.foot, color = ChatColors.tertiaryText)
                                    }
                                }
                            }

                            // Result content
                            if (block.content.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp)
                                        .background(ChatColors.toolBg, RoundedCornerShape(dim.radiusMd3.dp))
                                        .border(0.5.dp, ChatColors.toolBorder, RoundedCornerShape(dim.radiusMd3.dp)),
                                ) {
                                    // Result header
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            m3Icon(Icons.Default.Language),
                                            contentDescription = null,
                                            tint = ChatColors.tertiaryText,
                                            modifier = Modifier.size(12.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.chat_tool_result_label),
                                            fontSize = MinisTypography.code,
                                            fontWeight = FontWeight.Medium,
                                            color = ChatColors.secondaryText,
                                        )
                                    }
                                    HorizontalDivider(thickness = 0.5.dp, color = ChatColors.separator)
                                    Text(
                                        text = block.content,
                                        fontSize = MinisTypography.code,
                                        fontFamily = FontFamily.Monospace,
                                        color = ChatColors.primaryText,
                                        lineHeight = MinisTypography.type.lineHeightMono(13f).sp,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                }
                            }
                        }
                    }

                    // ── Memory: pink editor card (iOS: memoryEditorContent) ──
                    "memory_write", "memory_get" -> {
                        // memory_write: content comes from tool args.
                        // memory_get: content comes from the tool's result text.
                        val memContent = if (block.toolName == "memory_write") {
                            toolArgsResolved.content.ifEmpty { block.content }
                        } else {
                            block.content
                        }
                        val keywords = toolArgsResolved.keywords
                        val prefix = if (keywords.isNotEmpty() && block.toolName == "memory_get")
                            "Keywords: $keywords\n\n" else ""
                        EditorCard(
                            title = block.toolName,
                            icon = m3Icon(Icons.Default.Psychology),
                            iconTint = ToolMemoryAccent.copy(alpha = 0.6f),
                            titleColor = ToolMemoryAccent,
                            sizeColor = ToolMemoryAccent.copy(alpha = 0.5f),
                            bodyText = prefix + memContent,
                            bodyColor = ToolMemoryAccent.copy(alpha = 0.85f),
                            isStreaming = isLive,
                            scrollState = outputScrollState,
                        )
                    }

                    // ── read_image: inline image preview + metadata (iOS parity) ──
                    "read_image" -> {
                        val imgPath = block.imageFilePath
                        // T285: async decode (was sync inside remember{}, blocking the
                        // composition thread when the chat list scrolled into view).
                        val bitmap by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
                            initialValue = null,
                            imgPath,
                        ) {
                            value = if (imgPath == null) null else withContext(Dispatchers.IO) {
                                val f = File(imgPath)
                                if (!f.exists()) null
                                else DisplayBitmapLimits.decodeFileForDisplay(f.absolutePath)
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(ChatColors.background)
                                .verticalScroll(outputScrollState)
                                .padding(16.dp),
                        ) {
                            val bmp = bitmap
                            if (bmp != null) {
                                // [T-android-read-image-preview] Bind the bitmap's
                                // intrinsic ratio into the layout. Without
                                // aspectRatio, Image on a bitmap source ignores
                                // fillMaxWidth and lays out at native px height, so
                                // a wide screenshot rendered small/letterboxed at
                                // the top with dead space below (same fix the
                                // browser_use screenshot branch already applies).
                                val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(aspect)
                                        .clip(RoundedCornerShape(dim.radiusMd3.dp))
                                        .border(0.5.dp, ChatColors.separator, RoundedCornerShape(dim.radiusMd3.dp)),
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                            if (block.content.isNotEmpty()) {
                                Text(
                                    text = block.content,
                                    fontSize = MinisTypography.code,
                                    fontFamily = FontFamily.Monospace,
                                    color = ChatColors.primaryText,
                                    lineHeight = MinisTypography.lineCode,
                                )
                            }
                        }
                    }

                    // ── Default: generic text output ──
                    else -> {
                        if (block.content.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ChatColors.background)
                                    .verticalScroll(outputScrollState)
                                    .padding(16.dp),
                            ) {
                                // T38: linkify URLs in fallback tool-result text so curl /
                                // file_read / generic command output produces tappable links
                                // that route through the in-app web preview.
                                // [T-android-tool-result-lazy-render] Reveal large
                                // generic output incrementally (LazyRevealToolText
                                // handles the linkify + reveal window).
                                // [P1-14] No SelectionContainer (see the shell branch
                                // above): isolated sheet window + the header's dedicated
                                // copy action make nested text selection unnecessary.
                                LazyRevealToolText(
                                    bodyText = block.content,
                                    color = ChatColors.primaryText,
                                    scrollState = outputScrollState,
                                    linkify = true,
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        m3Icon(toolIconFor(block.toolName)),
                                        contentDescription = null,
                                        tint = toolAccent.copy(alpha = 0.3f),
                                        modifier = Modifier.size(40.dp),
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (isLive) "Running..." else "No output",
                                        color = ChatColors.tertiaryText,
                                        fontSize = MinisTypography.bodyLg,
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }

            // ── Bottom Bar (iOS: tool info row + navigation row) ──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChatColors.background)
                    .navigationBarsPadding(),
            ) {
                HorizontalDivider(thickness = 0.5.dp, color = ChatColors.separator)

                // Tool info row: status icon + title/subtitle + duration
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 10.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Status icon (iOS: 18x18)
                    if (isLive) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = toolAccent,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        val (icon, tint) = when (block.toolStatus) {
                            ToolBlockStatus.SUCCESS -> m3Icon(Icons.Default.CheckCircle) to ToolCheckColor
                            ToolBlockStatus.FAILED -> m3Icon(Icons.Default.Error) to ToolErrorColor
                            ToolBlockStatus.CANCELLED -> m3Icon(Icons.Default.Cancel) to ToolCancelColor
                            ToolBlockStatus.TIMEOUT -> Icons.Default.Schedule to ToolErrorColor
                            else -> m3Icon(Icons.Default.CheckCircle) to ToolCheckColor
                        }
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // [T-tool-card-semantic-detail v337] Apple three-tier
                    // header: tool-type eyebrow / semantic headline / full
                    // argument detail. Keeps the pre-#334 "Minis is reading"
                    // affordance AND the user-visible Chinese detail line.
                    ToolCardLabel(
                        presentation = presentToolCard(block.toolName, block.toolArgs, block.toolTitle),
                        modifier = Modifier.weight(1f),
                        eyebrow = toolTitleLabel(block.toolName),
                    )

                    // [T-step-timestamp v3-fix aa8b1128] Trailing column in
                    // the detail-view bottom bar: duration on top, the
                    // step's HH:mm:ss start time on a smaller / lighter
                    // line right beneath it. This is where the user goes
                    // to inspect a single step, so the timestamp lives
                    // here instead of on every pill in the message list.
                    if ((block.durationMs > 0 && !isLive) || block.startTimeMs > 0L) {
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            if (block.durationMs > 0 && !isLive) {
                                Text(
                                    text = formatToolDuration(block.durationMs),
                                    fontSize = MinisTypography.codeSm,
                                    fontFamily = FontFamily.Monospace,
                                    color = ChatColors.tertiaryText,
                                )
                            }
                            if (block.startTimeMs > 0L) {
                                Text(
                                    text = formatStepTimestamp(block.startTimeMs),
                                    fontSize = MinisTypography.cap2,
                                    fontFamily = FontFamily.Monospace,
                                    color = ChatColors.tertiaryText.copy(alpha = 0.75f),
                                )
                            }
                        }
                    }
                }

                // Navigation row: |< ... 1/N ... >|
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Back button (iOS: backward.end.fill)
                    IconButton(
                        onClick = { if (currentIdx > 0) currentIdx-- },
                        enabled = currentIdx > 0,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            m3Icon(Icons.Default.SkipPrevious),
                            contentDescription = stringResource(R.string.tool_detail_prev_desc),
                            tint = if (currentIdx > 0) ChatColors.primaryText else ChatColors.disabledText,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // Center: Live indicator or pagination
                    if (isLive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(RawC.systemGreen.tc, CircleShape),
                            )
                            Text(
                                "Live",
                                fontSize = MinisTypography.body,
                                fontWeight = FontWeight.Medium,
                                color = ChatColors.primaryText,
                            )
                        }
                    } else {
                        Text(
                            "${currentIdx + 1} / ${toolBlocks.size}",
                            fontSize = MinisTypography.code,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                            color = ChatColors.secondaryText,
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // Forward button (iOS: forward.end.fill)
                    IconButton(
                        onClick = { if (currentIdx < toolBlocks.lastIndex) currentIdx++ },
                        enabled = currentIdx < toolBlocks.lastIndex,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            m3Icon(Icons.Default.SkipNext),
                            contentDescription = stringResource(R.string.tool_detail_next_desc),
                            tint = if (currentIdx < toolBlocks.lastIndex) ChatColors.primaryText else ChatColors.disabledText,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

// extractShellCommand / extractPartialJsonString moved to ToolBlockTextExtractors.kt
// (same package) to keep this file under its line ceiling.

/**
 * Shared editor-card layout used by file_read / file_write / memory_* detail
 * views. Mirrors iOS `fileEditorContent` + `memoryEditorContent` from
 * ToolLiveSheet.swift: an inner card with:
 *  - 10dp rounded corners + 0.5dp outline
 *  - header row (icon + title + size label) on a slightly darker strip
 *  - divider
 *  - monospaced body padded to 14dp (horizontal) / 14dp (vertical)
 *  - optional trailing footer text below the card
 *
 * Colors are parameterized so callers can tint the whole card (e.g. memory
 * uses pink everywhere; file uses neutral primary text).
 */

// ─── [T-android-tool-result-lazy-render] ────────────────────────────────────
// Opening a tool-result detail with a big memory_get / file-read payload janked:
// the body was one Text laid out at once inside a verticalScroll Column (which,
// like a ScrollView, does NOT virtualize), so 70KB+ composed on open. Mirrors
// iOS 9d81ba18 (ToolLiveSheet lazy-reveal).
// We chunk the body into 40-line groups and reveal an initial window (~200
// lines / 10KB, whichever is fewer), growing the window each time the user
// reaches the bottom (auto-bump on the footer's onGloballyPositioned) or taps
// "Load more" / "Load all". Only the revealed Texts are composed, so open is
// cheap regardless of total size. Still scrollable. [P1-14] No longer
// wrapped in a SelectionContainer: every call site renders inside the
// ToolDetailSheet's isolated window, where the header's dedicated copy
// action covers copying (NOT MinisTextKit, which is the chat-list markdown
// layer and isn't involved here).

private const val LAZY_TOOL_CHUNK_LINES = 40
private const val LAZY_TOOL_INITIAL_CHUNKS = 5            // ~200 lines
private const val LAZY_TOOL_BATCH_CHUNKS = 5              // +200 lines per reveal
private const val LAZY_TOOL_INITIAL_BYTE_CAP = 10 * 1024 // clamp first window to ~10KB

/** Split [text] into ordered 40-line chunks. Each chunk keeps its trailing
 *  newline so concatenation round-trips. */
private fun chunkToolOutput(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val lines = text.split("\n")
    val out = ArrayList<String>((lines.size / LAZY_TOOL_CHUNK_LINES) + 1)
    var i = 0
    while (i < lines.size) {
        val end = minOf(i + LAZY_TOOL_CHUNK_LINES, lines.size)
        // Re-join with "\n"; the final chunk omits the trailing separator that
        // split() consumed, which is fine — we never re-concatenate for display.
        out.add(lines.subList(i, end).joinToString("\n"))
        i = end
    }
    return out
}

/** Initial reveal count: up to [LAZY_TOOL_INITIAL_CHUNKS], further clamped so
 *  the first window stays under [LAZY_TOOL_INITIAL_BYTE_CAP] (covers a few very
 *  long lines that fit in < 5 chunks but exceed 10KB). */
private fun initialRevealChunks(chunks: List<String>): Int {
    if (chunks.isEmpty()) return 0
    var count = 0
    var bytes = 0
    for (chunk in chunks.take(LAZY_TOOL_INITIAL_CHUNKS)) {
        bytes += chunk.toByteArray(Charsets.UTF_8).size
        count++
        if (bytes >= LAZY_TOOL_INITIAL_BYTE_CAP) break
    }
    return count.coerceAtLeast(1)
}

/**
 * [T-android-tool-result-lazy-render] Render [bodyText] with incremental reveal.
 * Builds the revealed prefix as ONE AnnotatedString (optionally linkified) so
 * selection/copy spans the whole revealed window as a single contiguous Text,
 * then a "Load more / Load all" footer. Caller supplies the surrounding
 * verticalScroll (passed in as [scrollState]). [P1-14] Callers no longer wrap
 * this in a SelectionContainer — see the shell branch note in ToolDetailSheet.
 *
 * Auto-reveal is gated on the scroll position reaching the bottom — NOT on the
 * footer being positioned. The body lives inside a `verticalScroll` Column,
 * which composes + positions ALL children (it doesn't virtualize), so a
 * position-based trigger would fire for the off-screen footer immediately and
 * reveal everything at once, defeating the laziness. Watching
 * `scrollState.value` vs `maxValue` instead only grows the window once the user
 * has actually scrolled near the end of what's currently revealed.
 */
@Composable
private fun LazyRevealToolText(
    bodyText: String,
    color: Color,
    scrollState: androidx.compose.foundation.ScrollState,
    modifier: Modifier = Modifier,
    linkify: Boolean = false,
) {
    val chunks = remember(bodyText) { chunkToolOutput(bodyText) }
    // Reset the reveal window whenever the underlying text changes (e.g. the
    // user pages to a different tool block, which swaps bodyText).
    var revealed by remember(bodyText) { mutableStateOf(initialRevealChunks(chunks)) }
    val total = chunks.size
    val shownText = remember(bodyText, revealed) {
        chunks.take(revealed.coerceIn(1, total.coerceAtLeast(1))).joinToString("\n")
    }
    val urlClick = LocalMarkdownUrlClickHandler.current
    val linkColor = ChatColors.link
    val displayed = remember(shownText, urlClick, linkify, linkColor) {
        if (linkify && urlClick != null) {
            com.openminis.app.ui.util.linkifyUrls(shownText, urlClick, linkColor)
        } else androidx.compose.ui.text.AnnotatedString(shownText)
    }

    // Auto-grow the window when the user scrolls within ~600px of the bottom of
    // the currently-revealed content. derivedStateOf keeps the predicate from
    // recomposing on every scroll pixel; it only flips at the threshold.
    val nearBottom by remember {
        derivedStateOf {
            val max = scrollState.maxValue
            max > 0 && max != Int.MAX_VALUE && scrollState.value >= max - 600
        }
    }
    LaunchedEffect(nearBottom, revealed, total) {
        if (nearBottom && revealed < total) {
            revealed = (revealed + LAZY_TOOL_BATCH_CHUNKS).coerceAtMost(total)
        }
    }

    Column(modifier = modifier) {
        Text(
            text = displayed,
            fontSize = MinisTypography.code,
            fontFamily = FontFamily.Monospace,
            color = color,
            lineHeight = MinisTypography.lineCode,
            modifier = Modifier.fillMaxWidth(),
        )
        if (revealed < total) {
            val remainingChunks = total - revealed
            val nextLines = minOf(LAZY_TOOL_BATCH_CHUNKS, remainingChunks) * LAZY_TOOL_CHUNK_LINES
            val remainingLines = remainingChunks * LAZY_TOOL_CHUNK_LINES
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.chat_tool_load_more, nextLines),
                    fontSize = MinisTypography.code,
                    fontWeight = FontWeight.Medium,
                    color = color.copy(alpha = 0.9f),
                    modifier = Modifier.clickable {
                        revealed = (revealed + LAZY_TOOL_BATCH_CHUNKS).coerceAtMost(total)
                    },
                )
                Text(
                    text = stringResource(R.string.chat_tool_load_all, remainingLines),
                    fontSize = MinisTypography.code,
                    fontWeight = FontWeight.Medium,
                    color = color.copy(alpha = 0.9f),
                    modifier = Modifier.clickable { revealed = total },
                )
            }
        }
    }
}

@Composable
private fun EditorCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    titleColor: Color,
    sizeColor: Color,
    bodyText: String,
    bodyColor: Color,
    isStreaming: Boolean,
    scrollState: androidx.compose.foundation.ScrollState,
    trailingText: String? = null,
) {
    val bytes = bodyText.toByteArray(Charsets.UTF_8).size
    val sizeLabel = when {
        bodyText.isEmpty() -> null
        bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
    // Match iOS fileEditorContent (ToolLiveSheet.swift:1350) instead of the
    // generic chat palette: the editor card needs its own dark/light grayscale
    // ramp so the body stands out from the sheet container and the header
    // strip reads as one notch lighter than the body.
    //   iOS dark  : body white:0.10 (#1A1A1A), header white:0.13 (#212121),
    //               border white:0.25 (#404040)
    //   iOS light : body white:0.94 (#F0F0F0), header white:0.92 (#EBEBEB),
    //               border white:0.82 (#D1D1D1)
    // T126-fix: use ChatPalette.isDark so the in-app theme override (Settings →
    // Appearance) wins over the system setting. Otherwise users on Light system
    // + Dark in-app would see white card on black chat.
    val isDark = ChatColors.isDark
    val cardBg = if (isDark) Color(0xFF1A1A1A) else Color(0xFFF0F0F0)
    val headerBg = if (isDark) Color(0xFF212121) else Color(0xFFEBEBEB)
    val cardBorder = if (isDark) Color(0xFF404040) else Color(0xFFD1D1D1)
    val dim = Dims.dimens
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = dim.spaceLg.dp, vertical = dim.spaceLg.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(dim.radiusMd3.dp))
                .background(cardBg)
                .border(0.5.dp, cardBorder, RoundedCornerShape(dim.radiusMd3.dp)),
        ) {
            // Header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBg)
                    .padding(vertical = dim.spaceMd2.dp, horizontal = dim.spaceLg2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dim.spaceSm.dp),
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(14.dp))
                Text(
                    text = title,
                    fontSize = MinisTypography.code,
                    fontWeight = FontWeight.Medium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (sizeLabel != null) {
                    Text(
                        text = if (isStreaming) "($sizeLabel received)" else "($sizeLabel)",
                        fontSize = MinisTypography.cap,
                        color = if (isStreaming) RawC.systemOrange.tc.copy(alpha = 0.8f) else sizeColor,
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = cardBorder)

            // Body
            if (bodyText.isNotEmpty()) {
                // [P1-14] Plain body — no SelectionContainer: EditorCard only renders
                // inside the ToolDetailSheet ModalBottomSheet (own window, hoisted out
                // of the chat LazyColumn), so the T193 cross-tree findCommonAncestor
                // rationale no longer applies; the sheet header covers copying.
                // [T-android-tool-result-lazy-render] Reveal large bodies
                // incrementally (a 70KB memory_get janked for seconds).
                LazyRevealToolText(
                    bodyText = bodyText,
                    color = bodyColor,
                    scrollState = scrollState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                )
            } else if (isStreaming) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = iconTint,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
        if (trailingText != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = trailingText,
                fontSize = MinisTypography.foot,
                color = ChatColors.tertiaryText,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/**
 * [P1-21] One-shot resolution of the tool args plus the streaming
 * partial-JSON fallbacks for every key the sheet branches render. Computed
 * once per [AssistantBlock.toolArgs] change inside the ToolDetailSheet's
 * remember; see the note at the remember site.
 */
private data class ToolArgsResolved(
    val obj: org.json.JSONObject,
    val path: String,
    val oldString: String,
    val newString: String,
    val content: String,
    val keywords: String,
)
