package com.openminis.app.ui.chat

import android.content.Context
import com.openminis.app.R
import androidx.compose.material3.SnackbarHostState

/**
 * [T-generation-run] 崩溃恢复提示：上次进程死亡时本会话有中断的生成。
 * Extracted from ChatScreen so the giant composable stays under the
 * architecture policy line cap. Reads GenerationRunStore, shows one snackbar
 * for the latest abandoned run.
 */
internal suspend fun showCrashRecoverySnackbar(
    context: Context,
    sessionId: String,
    snackbarHostState: SnackbarHostState,
) {
    val broken = com.openminis.app.agent.GenerationRunStore.recentlyAbandonedFor(context, sessionId)
    if (broken.isEmpty()) return
    val r = broken.last()
    val whenStr = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
        .format(java.util.Date(r.startedAtMs))
    // [T-android-chat-strings-resource] Non-composable scope — resolve the
    // text via context.getString.
    snackbarHostState.showSnackbar(
        context.getString(R.string.crash_recovery_snackbar, r.modelId, whenStr),
    )
}
