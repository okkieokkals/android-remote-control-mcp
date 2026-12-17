package com.danielealbano.androidremotecontrolmcp.core.triggers

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Log tag for trigger dispatch, the safety-mode tile, and shortcut publishing. */
const val TRIGGER_LOG_TAG: String = "SwitchboardTriggers"

/** Intent action for Automate, KeyMapper, launcher shortcuts, and the Quick Settings tile. */
const val RUN_ACTION: String = "io.github.okkieokkals.switchboard.RUN_ACTION"

const val EXTRA_ACTION_ID: String = "action_id"
const val EXTRA_PROMPT: String = "prompt"
const val EXTRA_TARGET: String = "target"
const val EXTRA_OPEN_ASSISTANT: String = "open_assistant"

enum class BuiltInAction(
    val id: String,
) {
    PUSH_SCREEN_TO_PC("push_screen_to_pc"),
    PUSH_CLIPBOARD_TO_PC("push_clipboard_to_pc"),
    OPEN_CONTROL_ASSISTANT("open_control_assistant"),
    CYCLE_SAFETY_MODE("cycle_safety_mode"),
    CUSTOM_PROMPT_PUSH("custom_prompt_push"),
    ;

    companion object {
        fun fromId(id: String?): BuiltInAction? = entries.firstOrNull { it.id == id }
    }
}

enum class KeyGesture { SINGLE, DOUBLE, TRIPLE, LONG_PRESS }

interface ActionDispatcher {
    fun dispatch(
        actionId: String,
        extraPrompt: String? = null,
        targetOverride: String? = null,
    )
}

/**
 * Process-wide dispatcher handle. [McpApplication] glue may assign it; [ShortcutTriggerActivity]
 * also resolves it from Hilt so a cold start still dispatches.
 */
object TriggerBridge {
    @Volatile var dispatcher: ActionDispatcher? = null
}

/**
 * Drop inside McpAccessibilityService.onKeyEvent(event).
 * Stays completely dormant while isEnabled() == false.
 * Nothing Phone (3) Essential Key sends keyCode == 0 and scanCode == 250.
 */
@Suppress("LongParameterList", "ReturnCount", "MagicNumber", "CyclomaticComplexMethod")
class EssentialKeyGestureDetector(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isEnabled: () -> Boolean,
    private val ignoreWhenLocked: () -> Boolean,
    private val onGesture: (KeyGesture) -> Unit,
    private val targetScanCode: Int = 250,
    private val multiTapWindowMs: Long = 320L,
    private val longPressThresholdMs: Long = 550L,
) {
    private var tapCount = 0
    private var isKeyDown = false
    private var longPressFired = false
    private var longPressJob: Job? = null
    private var multiTapJob: Job? = null

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (!isEnabled()) return false
        if (event.keyCode != KeyEvent.KEYCODE_UNKNOWN || event.scanCode != targetScanCode) {
            return false
        }
        if (ignoreWhenLocked() && isDeviceLocked()) return false

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (isKeyDown) return true
                isKeyDown = true
                longPressFired = false
                multiTapJob?.cancel()

                longPressJob?.cancel()
                longPressJob =
                    scope.launch {
                        delay(longPressThresholdMs)
                        if (isKeyDown) {
                            longPressFired = true
                            tapCount = 0
                            onGesture(KeyGesture.LONG_PRESS)
                        }
                    }
                return true
            }

            KeyEvent.ACTION_UP -> {
                isKeyDown = false
                longPressJob?.cancel()
                if (longPressFired) return true

                tapCount++
                if (tapCount >= 3) {
                    multiTapJob?.cancel()
                    tapCount = 0
                    onGesture(KeyGesture.TRIPLE)
                } else {
                    multiTapJob?.cancel()
                    multiTapJob =
                        scope.launch {
                            delay(multiTapWindowMs)
                            val resolved =
                                when (tapCount) {
                                    1 -> KeyGesture.SINGLE
                                    2 -> KeyGesture.DOUBLE
                                    else -> KeyGesture.TRIPLE
                                }
                            tapCount = 0
                            onGesture(resolved)
                        }
                }
                return true
            }
        }
        return false
    }

    private fun isDeviceLocked(): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        return km?.isKeyguardLocked == true
    }
}

/** Cap for action ids copied into logs and toasts. Longer values are truncated. */
internal const val MAX_ACTION_ID_CHARS: Int = 64

/** Launcher short labels stay within the shortcut grid. */
internal const val MAX_SHORT_LABEL_CHARS: Int = 12

/**
 * Drops ISO control characters and caps the length.
 * [ShortcutTriggerActivity] is exported, so a local app can pass an arbitrary `action_id`.
 */
internal fun sanitizeActionId(raw: String): String {
    val out = StringBuilder(minOf(raw.length, MAX_ACTION_ID_CHARS))
    for (ch in raw) {
        if (ch.isISOControl()) continue
        out.append(ch)
        if (out.length == MAX_ACTION_ID_CHARS) break
    }
    return out.toString()
}

internal fun clampShortLabel(label: String): String = label.take(MAX_SHORT_LABEL_CHARS)

/** Reads an action id from the spec extras or from a `?action=` URI, then sanitizes it. */
internal fun readActionId(intent: Intent?): String? {
    val raw = intent?.getStringExtra(EXTRA_ACTION_ID) ?: intent?.data?.getQueryParameter("action")
    return raw?.let(::sanitizeActionId)
}
