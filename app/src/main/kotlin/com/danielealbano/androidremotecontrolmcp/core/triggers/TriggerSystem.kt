package com.danielealbano.androidremotecontrolmcp.core.triggers

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.util.Log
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
const val EXTRA_SLOT: String = "slot"
const val EXTRA_OPEN_ASSISTANT: String = "open_assistant"

/** Hardware-key log tag. Lines are gesture plus mapped action id. No tokens or prompts. */
const val KEY_LOG_TAG: String = "SwitchboardKey"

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

/** Slot name the gesture dispatches through [ActionDispatcher.dispatchMappedSlot]. */
fun KeyGesture.essentialSlot(): String =
    when (this) {
        KeyGesture.SINGLE -> TriggerSlot.ESSENTIAL_SINGLE
        KeyGesture.DOUBLE -> TriggerSlot.ESSENTIAL_DOUBLE
        KeyGesture.TRIPLE -> TriggerSlot.ESSENTIAL_TRIPLE
        KeyGesture.LONG_PRESS -> TriggerSlot.ESSENTIAL_LONG
    }

/**
 * One log line for [KEY_LOG_TAG]. [actionId] is sanitized and nothing else is appended,
 * so a prompt or bearer token cannot land in the line.
 */
internal fun essentialKeyLogLine(
    gesture: KeyGesture,
    actionId: String,
): String {
    val action = sanitizeActionId(actionId).ifBlank { "none" }
    return "gesture=${gesture.name} action=$action"
}

internal fun logEssentialKey(
    gesture: KeyGesture,
    actionId: String,
) {
    Log.i(KEY_LOG_TAG, essentialKeyLogLine(gesture, actionId))
}

interface ActionDispatcher {
    fun dispatch(
        actionId: String,
        extraPrompt: String? = null,
        targetOverride: String? = null,
    )

    /**
     * Runs whatever action id is stored for [slot]. Used by the Essential Key and by
     * `RUN_ACTION --es slot essential_double` on the existing shortcut activity.
     */
    fun dispatchMappedSlot(
        slot: String,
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
    private val onGesture: suspend (KeyGesture) -> Unit,
    private val targetScanCode: Int = 250,
    private val multiTapWindowMs: Long = 320L,
    private val longPressThresholdMs: Long = 550L,
    private val deviceLocked: (() -> Boolean)? = null,
) {
    private var tapCount = 0
    private var isKeyDown = false
    private var longPressFired = false
    private var longPressJob: Job? = null
    private var multiTapJob: Job? = null

    fun handleKeyEvent(event: KeyEvent): Boolean {
        val ours = event.keyCode == KeyEvent.KEYCODE_UNKNOWN && event.scanCode == targetScanCode
        if (!isEnabled()) {
            reset()
            return false
        }
        if (!ours) return false
        if (lockedOut()) {
            reset()
            return false
        }

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.flags and KeyEvent.FLAG_CANCELED != 0) {
                    isKeyDown = false
                    longPressJob?.cancel()
                    return true
                }
                if (event.repeatCount > 0 || isKeyDown) return true
                isKeyDown = true
                longPressFired = false
                multiTapJob?.cancel()

                longPressJob?.cancel()
                longPressJob =
                    scope.launch {
                        delay(longPressThresholdMs)
                        if (isKeyDown && armed()) {
                            longPressFired = true
                            tapCount = 0
                            onGesture(KeyGesture.LONG_PRESS)
                        }
                    }
                return true
            }

            KeyEvent.ACTION_UP -> {
                if (event.flags and KeyEvent.FLAG_CANCELED != 0 || !isKeyDown) {
                    isKeyDown = false
                    longPressJob?.cancel()
                    return true
                }
                isKeyDown = false
                longPressJob?.cancel()
                if (longPressFired) return true

                tapCount++
                if (tapCount >= 3) {
                    multiTapJob?.cancel()
                    tapCount = 0
                    if (armed()) {
                        scope.launch { onGesture(KeyGesture.TRIPLE) }
                    }
                } else {
                    multiTapJob?.cancel()
                    multiTapJob =
                        scope.launch {
                            delay(multiTapWindowMs)
                            if (!armed()) {
                                tapCount = 0
                                return@launch
                            }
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

    private fun armed(): Boolean = isEnabled() && !lockedOut()

    private fun lockedOut(): Boolean = ignoreWhenLocked() && isDeviceLocked()

    private fun reset() {
        isKeyDown = false
        longPressFired = false
        tapCount = 0
        longPressJob?.cancel()
        longPressJob = null
        multiTapJob?.cancel()
        multiTapJob = null
    }

    private fun isDeviceLocked(): Boolean = deviceLocked?.invoke() ?: keyguardLocked(context)
}

/** True when the keyguard is showing. Production lock check for the Essential Key. */
internal fun keyguardLocked(context: Context): Boolean {
    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    return km?.isKeyguardLocked == true
}

/**
 * `RUN_ACTION` with a `slot` extra wins over `action_id`, so a debug gesture
 * (`--es slot essential_double`) dispatches the mapped action. A blank slot falls through.
 */
internal sealed interface RunActionRequest {
    data class Slot(
        val slot: String,
    ) : RunActionRequest

    data class Action(
        val actionId: String,
    ) : RunActionRequest
}

internal fun selectRunAction(
    slot: String?,
    actionId: String?,
): RunActionRequest? {
    val safeSlot = slot?.let(::sanitizeActionId)?.takeIf { it.isNotBlank() }
    if (safeSlot != null) return RunActionRequest.Slot(safeSlot)
    val safeAction = actionId?.takeIf { it.isNotBlank() } ?: return null
    return RunActionRequest.Action(safeAction)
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
