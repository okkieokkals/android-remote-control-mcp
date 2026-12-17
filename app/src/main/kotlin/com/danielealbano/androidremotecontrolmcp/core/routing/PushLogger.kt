package com.danielealbano.androidremotecontrolmcp.core.routing

import android.util.Log
import javax.inject.Inject

/** Log tag for outbound pushes. Lines must not contain tokens, keys, or captured content. */
const val SWITCHBOARD_PUSH_TAG: String = "SwitchboardPush"

/** Share-sheet action id. Not a built-in trigger slot. */
const val SHARE_SHEET_ACTION_ID: String = "share_sheet"

interface PushLogger {
    fun info(message: String)

    fun warn(message: String)
}

class AndroidPushLogger
    @Inject
    constructor() : PushLogger {
        override fun info(message: String) {
            Log.i(SWITCHBOARD_PUSH_TAG, redactPushLog(message))
        }

        override fun warn(message: String) {
            Log.w(SWITCHBOARD_PUSH_TAG, redactPushLog(message))
        }
    }

private val BEARER_TOKEN = Regex("Bearer\\s+\\S+", RegexOption.IGNORE_CASE)
private val SECRET_PREFIX = Regex("(?:xai-|sk-)[A-Za-z0-9_\\-]+")
private const val MAX_LOG_CHARS: Int = 300

/** Drops bearer tokens and common key prefixes, then caps the length. */
internal fun redactPushLog(message: String): String {
    val redacted =
        SECRET_PREFIX.replace(BEARER_TOKEN.replace(message, "Bearer [redacted]"), "[redacted]")
    return if (redacted.length <= MAX_LOG_CHARS) redacted else redacted.take(MAX_LOG_CHARS)
}
