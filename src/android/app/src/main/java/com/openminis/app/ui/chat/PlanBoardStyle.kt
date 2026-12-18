package com.openminis.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.openminis.app.ui.tokens.MinisShape
import com.openminis.app.R
import com.openminis.app.tools.AgentPlanStore
import com.openminis.app.ui.theme.m3Icon

/**
 * [T-plan-card-visual-redesign] The agent_plan board segment of
 * [PlanGoalCard]. State, presence and linger stay in PlanGoalCard; this file
 * owns how the board looks and how the toggle is reached.
 *
 * What changed from the [T-android-planboard-restyle] version, and why:
 *
 * - **No dedicated toggle strip.** The board used to spend a 32dp full-width
 *   strip at its bottom on the sheet drag pill + chevron, which made a
 *   one-line summary card as tall as two lines and put the affordance in the
 *   middle of the screen — the worst spot for a thumb. The chevron now rides
 *   the END of the summary row (iOS disclosure position) and the WHOLE row is
 *   the target: a >=44dp iOS-sized hit area that expands and collapses from
 *   the same place. Swipe still works: up expands, down collapses. Nothing is
 *   lost but ~30dp of dead chrome.
 * - **The list opens upward.** The card is anchored to the composer, so the
 *   rows render ABOVE the summary row: expanding grows the card into the
 *   transcript while the toggle stays under the thumb that pressed it, which
 *   is what one-handed use needs. The old order (rows below the summary)
 *   slid the toggle up out of reach on every expand.
 * - **No progress bar.** "3/5" already states progress exactly; a 4dp M3
 *   LinearProgressIndicator under it repeated the number in a heavier visual
 *   weight than the row it described, and read as an underline on the title.
 *   The count span is the progress indicator now.
 * - **One accent, from the theme.** The board wore the chat tool card's
 *   agent_plan identity (Dashboard glyph, hardcoded indigo #5856D6) which
 *   competed with the app accent (#5A8AD2, or the wallpaper-derived primary
 *   under dynamic color). Identity is the checklist glyph; color is
 *   `colorScheme.primary` (green once every step is done), so the card
 *   follows the same accent as the rest of the surface it floats on.
 * - **Bespoke glyphs, one optical weight.** See [PlanBoardGlyphs]: stroke-only
 *   outlines instead of Material filled discs, drawn at a weight that reads
 *   like a line of UI text. The old CheckCircle/Error/RadioButtonUnchecked
 *   trio mixed a solid disc, a heavy circle and a thin ring in one column.
 * - **Row rhythm.** Rows are 28dp with a hairline rule between the summary and
 *   the list, so the expanded card reads as one grouped list instead of text
 *   stacked under a bar.
 */

/** The step the summary names: the active one, else the first unfinished. */
private const val BOARD_CONTENT_ANIM_MS = 180

internal fun planBoardCurrentStep(board: List<AgentPlanStore.Plan>): AgentPlanStore.Plan? =
    board.firstOrNull { it.status == "active" }
        ?: board.firstOrNull { it.status != "done" }

/**
 * Collapsed-bar summary text: count leads ("2/5"), the current step follows
 * after a middle dot; the count alone when there is no title to show.
 */
internal fun planBoardSummary(done: Int, total: Int, title: String?): String {
    val count = "$done/$total"
    return if (title.isNullOrBlank()) count else "$count · $title"
}

/**
 * [T-plan-board-dismiss] May the USER close this board right now?
 *
 * A board whose every step is static — done lingering in its retire window,
 * failed lanes the model already reported, a stale manual list — is closed
 * work, and the card used to have no exit for any of it: retireFinished only
 * clears ALL-DONE boards, so a "1/3 done, 2 failed" zombie sat above the
 * composer forever. A board holding an ACTIVE step is live progress and
 * stays until it settles; an empty board has nothing to dismiss.
 */
internal fun planBoardDismissible(board: List<AgentPlanStore.Plan>): Boolean =
    board.isNotEmpty() && board.none { it.status == "active" }

/**
 * The board segment: summary row (identity glyph + "2/5 · current step" +
 * disclosure chevron), the row list when [expanded]. Signature unchanged from
 * the pre-redesign version — the card calls it exactly as before.
 */
@Composable
internal fun PlanBoardBody(
    board: List<AgentPlanStore.Plan>,
    done: Int,
    total: Int,
    allDone: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    /**
     * [T-plan-step-retry] Retry affordance for FAILED steps, null when the
     * host has no VM to route to. Only failed rows grow the trailing retry
     * glyph and become tappable — retry is a deliberate second attempt at
     * something that errored, never a way to re-open landed or pending work.
     */
    onRetryStep: ((String) -> Unit)? = null,
    /**
     * [T-plan-goal-one-row] The session Goal's objective, when one exists.
     *
     * The goal used to own a separate 44dp header row above this one, so a chat
     * with both a goal and a board spent ~90dp of the composer's space on two
     * lines that answer the same question ("what is this, how far along").
     * The objective takes over the summary line's title slot instead.
     */
    goalObjective: String? = null,
    /**
     * [T-goal-panel-reachability] Opens the session Goal sheet.
     *
     * Before this, the goal row in [PlanGoalCard] was the ONLY tap target that
     * opened the sheet, and it is rendered only when there is NO board
     * (`headerVisible && !boardVisible`). Any session with a task board — i.e.
     * every long task — therefore had no way to reach the goal panel at all:
     * the objective was visible as this row's title but nothing could be
     * tapped to pause, retune, or clear it. A trailing flag on the summary row
     * restores that entry without adding a second row.
     */
    onOpenGoal: (() -> Unit)? = null,
    /**
     * [T-plan-board-dismiss] User-side exit for a static board: clears the
     * store, and the emptied board routes through the card's presence driver
     * for the same exit animation the all-done retire uses. Null when the
     * host wires no callback; the control also hides while any step is
     * ACTIVE ([planBoardDismissible]) so a live board can never be swiped
     * away mid-run.
     */
    onDismissBoard: (() -> Unit)? = null,
) {
    val accent = if (allDone) ToolCheckColor else MaterialTheme.colorScheme.primary
    val title: String? = goalObjective?.takeIf { it.isNotBlank() } ?: if (allDone) {
        stringResource(R.string.plan_board_all_done)
    } else {
        planBoardCurrentStep(board)?.title
    }
    val toggleLabel = stringResource(R.string.cd_plan_board_toggle)
    // 200ms/standard easing: long enough to read as a direction change,
    // short enough that a second tap never lands mid-rotation.
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "planChevronRotation",
    )
    Column {
        // The list sits ABOVE the summary row, not below it: the card is
        // anchored to the composer, so growing upward keeps the toggle the
        // thumb just pressed exactly where it was and never buries the rows
        // under the home gesture. Rows slide out from behind the summary
        // (expandFrom = Bottom) so the direction is legible.
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(BOARD_CONTENT_ANIM_MS)) +
                expandVertically(
                    animationSpec = tween(BOARD_CONTENT_ANIM_MS),
                    expandFrom = Alignment.Bottom,
                ),
            exit = fadeOut(tween(BOARD_CONTENT_ANIM_MS)) +
                shrinkVertically(
                    animationSpec = tween(BOARD_CONTENT_ANIM_MS),
                    shrinkTowards = Alignment.Bottom,
                ),
        ) {
            Column {
                Column(
                    Modifier
                        // [T-plan-card-dense] 200dp cap (was 300): the card sits
                        // above the composer, and a long board used to push the
                        // transcript — the thing the user is reading — off the
                        // top of the screen. The list still scrolls inside.
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    board.forEach { step ->
                        val retry: (() -> Unit)? = onRetryStep?.let { cb -> { cb(step.id) } }
                        PlanBoardRow(step, onRetry = retry)
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(top = 2.dp),
                    thickness = 1.dp,
                    color = planCardHairline,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // [T-plan-card-dense] 36dp (was 44): compact single line, same
                // as the sub-agent chips. The row is full-width, so the
                // finger target is horizontal, not vertical.
                .heightIn(min = 36.dp)
                .clip(MinisShape.field)
                .pointerInput(expanded) {
                    // Directional swipe, one fire per gesture past 24dp.
                    // Keyed on `expanded` so the closure reads live state.
                    var accumulated = 0f
                    var fired = false
                    val threshold = 24.dp.toPx()
                    detectVerticalDragGestures(
                        onDragStart = {
                            accumulated = 0f
                            fired = false
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            if (!fired) {
                                accumulated += dragAmount
                                if (accumulated < -threshold && !expanded) {
                                    onToggle()
                                    fired = true
                                } else if (accumulated > threshold && expanded) {
                                    onToggle()
                                    fired = true
                                }
                            }
                        },
                    )
                }
                .clickable(role = Role.Button, onClickLabel = toggleLabel) { onToggle() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (allDone) PlanBoardGlyphs.CheckCircle else PlanBoardGlyphs.Checklist,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(10.dp))
            // One string from [planBoardSummary] (the testable display source):
            // the count wears the accent at semibold, the title drops to
            // onSurfaceVariant so the eye lands on progress first. Ellipsis
            // only ever eats the title.
            val summary = planBoardSummary(done, total, title)
            val countLength = "$done/$total".length
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = accent)) {
                        append(summary.take(countLength))
                    }
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        append(summary.drop(countLength))
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            // [T-goal-panel-reachability] Goal-sheet entry; only present while
            // a Goal exists, so a plain board keeps exactly its old shape.
            // 36dp stays inside the summary row's 44dp minimum while keeping
            // the target finger-sized (a 28dp hit area undershot it).
            if (onOpenGoal != null) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onOpenGoal() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = m3Icon(Icons.Filled.Flag),
                        contentDescription = stringResource(R.string.cd_goal_header),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
            // [T-plan-board-dismiss] The user-side exit, same 36dp circular
            // grammar as the flag button (Apple inset-grouped rows: quiet
            // glyph, no border, finger-sized target). Only a static board
            // grows it — an active board is live progress and must not be
            // dismissible mid-run.
            if (onDismissBoard != null && planBoardDismissible(board)) {
                val dismissLabel = stringResource(R.string.cd_plan_board_dismiss)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = dismissLabel) { onDismissBoard() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = m3Icon(Icons.Filled.Close),
                        contentDescription = dismissLabel,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
            Icon(
                imageVector = PlanBoardGlyphs.ChevronDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
        // [T-plan-board-progress] The fraction, drawn rather than only counted.
        // The earlier restyle dropped the bar because the "3/5" already states
        // the number; in use the count alone does not read as progress. It
        // takes no row of its own — it rides under the summary, inset to the
        // text origin so it reads as part of that line.
        PlanBoardProgress(
            fraction = if (total == 0) 0f else done.toFloat() / total,
            color = accent,
        )
    }
}

/**
 * Hairline between stacked card segments and between the board summary and its
 * rows: the card-border token, thinned so the outer edge stays the strongest
 * line on the surface. Full-strength outlineVariant inside the card competed
 * with the border and cut the card into boxes.
 */
internal val planCardHairline: Color
    @Composable get() = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)

/** 2dp track under the summary row. Empty until the first step lands. */
@Composable
private fun PlanBoardProgress(fraction: Float, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            // [T-plan-card-dense] 2dp of breathing room under the bar (was 6):
            // the bar already reads as the row's underline.
            .padding(start = 26.dp, end = 26.dp, bottom = 2.dp)
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(2.dp)
                .background(color),
        )
    }
}

/**
 * One board item: status glyph + title (strikethrough when done).
 *
 * [T-plan-step-retry] A FAILED row with [onRetry] also carries a trailing
 * refresh glyph and is tappable end-to-end (44dp-equivalent within the 28dp
 * rhythm via the row's full width) — the only row-level action the board
 * offers, so a failed step never dead-ends: one tap re-arms it and kicks the
 * run through [ChatViewModel.retryPlanStep].
 */
@Composable
private fun PlanBoardRow(plan: AgentPlanStore.Plan, onRetry: (() -> Unit)? = null) {
    val done = plan.status == "done"
    val active = plan.status == "active"
    val failed = plan.status == "failed"
    val retryable = failed && onRetry != null
    val retryLabel = stringResource(R.string.cd_plan_step_retry)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 28.dp)
            .then(
                if (retryable) {
                    Modifier
                        .clip(MinisShape.field)
                        .clickable(role = Role.Button, onClickLabel = retryLabel) { onRetry() }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Fixed 14dp slot so every title starts on the same x no matter which
        // glyph the state draws.
        Box(modifier = Modifier.size(14.dp), contentAlignment = Alignment.Center) {
            when {
                done -> Icon(
                    imageVector = PlanBoardGlyphs.Check,
                    contentDescription = null,
                    tint = ToolCheckColor,
                    modifier = Modifier.size(13.dp),
                )
                active -> CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 1.6.dp,
                )
                plan.status == "failed" -> Icon(
                    imageVector = PlanBoardGlyphs.XCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp),
                )
                else -> Icon(
                    imageVector = PlanBoardGlyphs.Ring,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        // 14dp glyph slot + 12dp = 26dp, the same text origin the summary
        // row and the goal row land on, so the card reads as one column.
        Spacer(Modifier.width(12.dp))
        Text(
            text = plan.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = when {
                active -> FontWeight.SemiBold
                failed -> FontWeight.Medium
                else -> FontWeight.Normal
            },
            textDecoration = if (done) TextDecoration.LineThrough else null,
            color = if (done) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (retryable) {
            // The affordance rides the END like the summary row's chevron; the
            // title took a weight(1f) so the glyph stays pinned to the edge.
            Icon(
                imageVector = m3Icon(Icons.Filled.Refresh),
                contentDescription = retryLabel,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
    }
}