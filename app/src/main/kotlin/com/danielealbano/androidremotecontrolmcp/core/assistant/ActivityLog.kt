package com.danielealbano.androidremotecontrolmcp.core.assistant

import com.danielealbano.androidremotecontrolmcp.core.routing.redactPushLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** One push or tool line. The message is redacted and never holds captured screen text. */
data class ActivityLogLine(
    val atMs: Long,
    val kind: String,
    val message: String,
)

/**
 * In-memory ring of recent push and tool lines for the Approvals & Feed tab.
 * Process death clears it. Secrets are stripped with the same rules as the push log.
 */
@Singleton
class ActivityLog
    @Inject
    constructor() {
        private val _lines = MutableStateFlow<List<ActivityLogLine>>(emptyList())
        val lines: StateFlow<List<ActivityLogLine>> = _lines.asStateFlow()

        fun append(
            kind: String,
            message: String,
            atMs: Long = System.currentTimeMillis(),
        ) {
            val line = ActivityLogLine(atMs, kind, redactPushLog(message))
            _lines.update { current -> (current + line).takeLast(ACTIVITY_LOG_LIMIT) }
        }

        companion object {
            const val KIND_PUSH: String = "push"
            const val KIND_TOOL: String = "tool"
        }
    }

const val ACTIVITY_LOG_LIMIT: Int = 40
