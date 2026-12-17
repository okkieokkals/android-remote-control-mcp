package com.danielealbano.androidremotecontrolmcp.core.assistant

import android.content.Context
import android.content.Intent
import com.danielealbano.androidremotecontrolmcp.core.triggers.EXTRA_OPEN_ASSISTANT
import com.danielealbano.androidremotecontrolmcp.core.triggers.EXTRA_PROMPT
import com.danielealbano.androidremotecontrolmcp.ui.MainActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** One request to show the assistant sheet. [id] lets the UI acknowledge a single open. */
data class AssistantOpenRequest(
    val id: Long,
    val prompt: String?,
)

/**
 * Process-wide open signal. A shortcut can fire before the activity exists.
 * Acknowledging clears it so the next cold start does not reopen a stale sheet.
 */
@Singleton
class AssistantSession
    @Inject
    constructor() {
        private val ids = AtomicLong(0)
        private val _request = MutableStateFlow<AssistantOpenRequest?>(null)
        val request: StateFlow<AssistantOpenRequest?> = _request.asStateFlow()

        fun requestOpen(prompt: String?) {
            _request.value = AssistantOpenRequest(ids.incrementAndGet(), prompt)
        }

        fun acknowledge(id: Long) {
            _request.update { current -> if (current?.id == id) null else current }
        }
    }

/** Brings the app forward so the sheet can show. The activity turns the extra into [AssistantSession]. */
fun interface AssistantOpener {
    fun open(prompt: String?)
}

@Singleton
class AndroidAssistantOpener
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : AssistantOpener {
        override fun open(prompt: String?) {
            val intent =
                Intent(context, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP,
                    )
                    putExtra(EXTRA_OPEN_ASSISTANT, true)
                    if (!prompt.isNullOrBlank()) putExtra(EXTRA_PROMPT, prompt)
                }
            context.startActivity(intent)
        }
    }
