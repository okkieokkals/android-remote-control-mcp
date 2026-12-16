package com.danielealbano.androidremotecontrolmcp.core.triggers

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import com.danielealbano.androidremotecontrolmcp.di.SwitchboardScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

internal val LAUNCHER_SHORTCUT_SLOTS: List<String> =
    listOf(
        TriggerSlot.SHORTCUT_1,
        TriggerSlot.SHORTCUT_2,
        TriggerSlot.SHORTCUT_3,
        TriggerSlot.SHORTCUT_4,
    )

internal data class ShortcutPlan(
    val slot: String,
    val actionId: String,
    val labelRes: Int,
    val labelArg: String?,
)

internal fun labelRes(action: BuiltInAction): Int =
    when (action) {
        BuiltInAction.PUSH_SCREEN_TO_PC -> R.string.switchboard_action_push_screen_to_pc
        BuiltInAction.PUSH_CLIPBOARD_TO_PC -> R.string.switchboard_action_push_clipboard_to_pc
        BuiltInAction.OPEN_CONTROL_ASSISTANT -> R.string.switchboard_action_open_control_assistant
        BuiltInAction.CYCLE_SAFETY_MODE -> R.string.switchboard_action_cycle_safety_mode
        BuiltInAction.CUSTOM_PROMPT_PUSH -> R.string.switchboard_action_custom_prompt_push
    }

/** Up to four launcher shortcuts, in slot order. Blank ids are omitted. */
internal fun planShortcuts(slots: Map<String, String>): List<ShortcutPlan> =
    LAUNCHER_SHORTCUT_SLOTS.mapNotNull { slot ->
        val actionId = slots[slot]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val builtIn = BuiltInAction.fromId(actionId)
        if (builtIn == null) {
            ShortcutPlan(slot, actionId, R.string.switchboard_shortcut_custom, actionId)
        } else {
            ShortcutPlan(slot, actionId, labelRes(builtIn), null)
        }
    }

/**
 * Publishes `shortcut_1`..`shortcut_4` as dynamic shortcuts that fire [RUN_ACTION].
 * Started when the action dispatcher is first created, including a cold start of [ShortcutTriggerActivity].
 */
@Singleton
class SwitchboardShortcutManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: SwitchboardSettingsRepository,
        @SwitchboardScope private val scope: CoroutineScope,
    ) {
        private val started = AtomicBoolean(false)

        fun ensureStarted() {
            if (!started.compareAndSet(false, true)) return
            scope.launch {
                settings.triggerSlots.collect { slots -> publish(slots) }
            }
        }

        internal fun publish(slots: Map<String, String>) {
            val shortcuts =
                planShortcuts(slots).mapIndexed { index, plan ->
                    val label =
                        if (plan.labelArg == null) {
                            context.getString(plan.labelRes)
                        } else {
                            context.getString(plan.labelRes, plan.labelArg)
                        }
                    val launch =
                        Intent(RUN_ACTION)
                            .setClassName(context.packageName, ShortcutTriggerActivity::class.java.name)
                            .putExtra(EXTRA_ACTION_ID, plan.actionId)
                    ShortcutInfoCompat
                        .Builder(context, plan.slot)
                        .setShortLabel(label)
                        .setLongLabel(label)
                        .setRank(index)
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_switchboard_tile))
                        .setIntent(launch)
                        .build()
                }
            runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts) }
                .onFailure { error -> Log.w(TRIGGER_LOG_TAG, "Shortcut publish failed", error) }
        }
    }
