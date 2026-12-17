package com.danielealbano.androidremotecontrolmcp.core.triggers

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import com.danielealbano.androidremotecontrolmcp.core.assistant.AssistantOpener
import com.danielealbano.androidremotecontrolmcp.core.routing.ScreenPush
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import com.danielealbano.androidremotecontrolmcp.di.SwitchboardScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** Names of the hardware and launcher slots that map onto an action id. */
object TriggerSlot {
    const val SHORTCUT_1: String = "shortcut_1"
    const val SHORTCUT_2: String = "shortcut_2"
    const val SHORTCUT_3: String = "shortcut_3"
    const val SHORTCUT_4: String = "shortcut_4"
    const val QS_TILE: String = "qs_tile"
    const val ESSENTIAL_SINGLE: String = "essential_single"
    const val ESSENTIAL_DOUBLE: String = "essential_double"
    const val ESSENTIAL_TRIPLE: String = "essential_triple"
    const val ESSENTIAL_LONG: String = "essential_long"
}

/**
 * Default slot to action-id map.
 *
 * The Quick Settings tile cycles the safety mode. Shortcuts 1–4 cover the push and assistant
 * actions. Essential Key taps use the essential_* slots when the key hook is enabled.
 */
val DEFAULT_TRIGGER_SLOTS: Map<String, String> =
    mapOf(
        TriggerSlot.SHORTCUT_1 to BuiltInAction.PUSH_SCREEN_TO_PC.id,
        TriggerSlot.SHORTCUT_2 to BuiltInAction.OPEN_CONTROL_ASSISTANT.id,
        TriggerSlot.SHORTCUT_3 to BuiltInAction.CYCLE_SAFETY_MODE.id,
        TriggerSlot.SHORTCUT_4 to BuiltInAction.PUSH_CLIPBOARD_TO_PC.id,
        TriggerSlot.QS_TILE to BuiltInAction.CYCLE_SAFETY_MODE.id,
        TriggerSlot.ESSENTIAL_SINGLE to BuiltInAction.PUSH_SCREEN_TO_PC.id,
        TriggerSlot.ESSENTIAL_DOUBLE to BuiltInAction.OPEN_CONTROL_ASSISTANT.id,
        TriggerSlot.ESSENTIAL_TRIPLE to BuiltInAction.CYCLE_SAFETY_MODE.id,
        TriggerSlot.ESSENTIAL_LONG to BuiltInAction.CUSTOM_PROMPT_PUSH.id,
    )

/** Minimum gap between external pushes (RUN_ACTION, shortcuts, the tile, the Essential Key). */
internal const val EXTERNAL_PUSH_INTERVAL_MS: Long = 2_000L

/** Test hook. Production reads the wall clock. */
internal object ExternalPushClock {
    var nowMs: () -> Long = { System.currentTimeMillis() }
}

/** Push actions routed through [ScreenPush]. The assistant opens the in-app sheet. */
private val PUSH_ACTION_IDS: Set<String> =
    setOf(
        BuiltInAction.PUSH_SCREEN_TO_PC.id,
        BuiltInAction.PUSH_CLIPBOARD_TO_PC.id,
        BuiltInAction.CUSTOM_PROMPT_PUSH.id,
    )

/** Side effects of a fired action. Tests record these; production logs and shows a toast. */
interface TriggerEffects {
    fun report(
        message: String,
        warn: Boolean = false,
        toastMessage: String? = null,
    )

    fun refreshSafetyTile()
}

class AndroidTriggerEffects(
    private val context: Context,
) : TriggerEffects {
    override fun report(
        message: String,
        warn: Boolean,
        toastMessage: String?,
    ) {
        if (warn) Log.w(TRIGGER_LOG_TAG, message) else Log.i(TRIGGER_LOG_TAG, message)
        val shown = toastMessage ?: message
        val show = { Toast.makeText(context.applicationContext, shown, Toast.LENGTH_SHORT).show() }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            show()
        } else {
            Handler(Looper.getMainLooper()).post(show)
        }
    }

    override fun refreshSafetyTile() {
        val component = ComponentName(context, SafetyModeTileService::class.java)
        runCatching { TileService.requestListeningState(context, component) }
            .onFailure { error -> Log.w(TRIGGER_LOG_TAG, "Safety tile refresh failed", error) }
    }
}

/**
 * Maps trigger slots to action ids and runs them.
 *
 * Unknown ids and unknown slots log a warning and toast. They do not throw.
 * [BuiltInAction.CYCLE_SAFETY_MODE] persists [SafetyMode.nextRestricted] inside one DataStore edit.
 * That cycle is only Read-Only and Ask First. Full Auto stays on the in-app segmented toggle.
 * The log line stays `cycle_safety_mode OLD -> NEW`; the toast uses the friendly mode name.
 * Push actions hand off to [ScreenPush]. [BuiltInAction.OPEN_CONTROL_ASSISTANT] opens the in-app sheet.
 * A `custom_prompt_push` slot uses its saved prompt template when the caller did not pass one.
 */
@Singleton
class ActionRegistry
    @Inject
    constructor(
        private val settings: SwitchboardSettingsRepository,
        private val effects: TriggerEffects,
        private val pushes: ScreenPush,
        @SwitchboardScope private val scope: CoroutineScope,
        private val assistant: AssistantOpener,
    ) : ActionDispatcher {
        private val lastExternalPushAtMs = AtomicLong(0)
        /** Snapshot of the slot map. Mutating the returned map does not change the registry. */
        fun slots(): MutableMap<String, String> = LinkedHashMap(settings.triggerSlots.value)

        suspend fun setSlot(
            slot: String,
            actionId: String,
        ) {
            settings.mapTrigger(slot, actionId)
        }

        override fun dispatch(
            actionId: String,
            extraPrompt: String?,
            targetOverride: String?,
        ) {
            val safeActionId = sanitizeActionId(actionId)
            scope.launch {
                if (safeActionId in PUSH_ACTION_IDS && !claimExternalPush()) {
                    effects.report("push rate limited", warn = true)
                    return@launch
                }
                runCatching { perform(safeActionId, extraPrompt, targetOverride) }
                    .onFailure { error ->
                        effects.report("action $safeActionId failed: ${error.message}", warn = true)
                    }
            }
        }

        override fun dispatchMappedSlot(
            slot: String,
            extraPrompt: String?,
            targetOverride: String?,
        ) {
            val safeSlot = sanitizeActionId(slot)
            if (safeSlot.isBlank()) {
                effects.report("unknown slot: ", warn = true)
                return
            }
            scope.launch {
                runCatching {
                    val actionId = settings.readSnapshot().triggerSlots[safeSlot]
                    if (actionId in PUSH_ACTION_IDS && !claimExternalPush()) {
                        effects.report("push rate limited", warn = true)
                        return@runCatching
                    }
                    dispatchSlot(safeSlot, extraPrompt, targetOverride)
                }.onFailure { error ->
                    effects.report("slot $safeSlot failed: ${error.message}", warn = true)
                }
            }
        }

        suspend fun dispatchSlot(
            slot: String,
            extraPrompt: String? = null,
            targetOverride: String? = null,
        ) {
            val snapshot = settings.readSnapshot()
            val actionId = snapshot.triggerSlots[slot]
            if (actionId.isNullOrBlank()) {
                effects.report("unknown slot: $slot", warn = true)
                return
            }
            val prompt = extraPrompt ?: promptTemplate(snapshot.promptTemplates, slot, actionId)
            perform(actionId, prompt, targetOverride)
        }

        private fun claimExternalPush(): Boolean {
            val now = ExternalPushClock.nowMs()
            while (true) {
                val previous = lastExternalPushAtMs.get()
                if (now - previous < EXTERNAL_PUSH_INTERVAL_MS) return false
                if (lastExternalPushAtMs.compareAndSet(previous, now)) return true
            }
        }

        internal suspend fun perform(
            actionId: String,
            extraPrompt: String?,
            targetOverride: String?,
        ) {
            val safeActionId = sanitizeActionId(actionId)
            when {
                safeActionId == BuiltInAction.CYCLE_SAFETY_MODE.id -> {
                    cycleSafetyMode()
                }

                safeActionId == BuiltInAction.OPEN_CONTROL_ASSISTANT.id -> {
                    effects.report(safeActionId, toastMessage = "Assistant")
                    assistant.open(extraPrompt)
                }

                safeActionId in PUSH_ACTION_IDS -> {
                    pushes.pushBuiltIn(safeActionId, extraPrompt, targetOverride)
                }

                else -> {
                    effects.report("unknown action: $safeActionId", warn = true)
                }
            }
        }

        private suspend fun cycleSafetyMode() {
            val (previous, next) = settings.cycleSafetyMode()
            effects.report(
                "cycle_safety_mode ${previous.name} -> ${next.name}",
                toastMessage = "Safety mode: ${next.displayName()}",
            )
            effects.refreshSafetyTile()
        }
    }

private fun promptTemplate(
    templates: Map<String, String>,
    slot: String,
    actionId: String,
): String? {
    if (actionId != BuiltInAction.CUSTOM_PROMPT_PUSH.id) return null
    return templates[slot]?.takeIf { it.isNotBlank() }
}
