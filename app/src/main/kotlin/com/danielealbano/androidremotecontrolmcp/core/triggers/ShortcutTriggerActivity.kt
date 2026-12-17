package com.danielealbano.androidremotecontrolmcp.core.triggers

import android.app.Activity
import android.os.Bundle
import android.util.Log
import com.danielealbano.androidremotecontrolmcp.di.SwitchboardTriggerEntryPoint
import dagger.hilt.android.EntryPointAccessors

/**
 * Transparent entry point for Automate flows, KeyMapper, floating shortcuts, or Quick Settings.
 * Example ADB / Flow launch:
 * `am start -a io.github.okkieokkals.switchboard.RUN_ACTION --es action_id push_screen_to_pc`
 * Debug a mapped Essential Key gesture without the hardware key:
 * `am start -a io.github.okkieokkals.switchboard.RUN_ACTION --es slot essential_double`
 * A `slot` extra wins over `action_id` and goes through [ActionDispatcher.dispatchMappedSlot].
 * Declare in AndroidManifest with android:theme="@android:style/Theme.Translucent.NoTitleBar".
 *
 * Exported with no permission so those apps can start it. Any local app can fire an action, including
 * `cycle_safety_mode`. [readActionId] strips control characters and caps the id before it is logged or toasted.
 * No extra exported component was added for the slot extra.
 *
 * Resolves [TriggerBridge] from Hilt when glue has not assigned it yet, so a cold start still dispatches.
 */
class ShortcutTriggerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prompt = intent?.getStringExtra(EXTRA_PROMPT)
        val target = intent?.getStringExtra(EXTRA_TARGET)
        when (val request = selectRunAction(intent?.getStringExtra(EXTRA_SLOT), readActionId(intent))) {
            is RunActionRequest.Slot -> resolveDispatcher()?.dispatchMappedSlot(request.slot, prompt, target)
            is RunActionRequest.Action -> resolveDispatcher()?.dispatch(request.actionId, prompt, target)
            null -> Unit
        }
        finish()
    }

    private fun resolveDispatcher(): ActionDispatcher? {
        TriggerBridge.dispatcher?.let { return it }
        val resolved =
            runCatching {
                EntryPointAccessors
                    .fromApplication(applicationContext, SwitchboardTriggerEntryPoint::class.java)
                    .actionDispatcher()
            }.onFailure { error ->
                Log.w(TRIGGER_LOG_TAG, "No action dispatcher for cold start", error)
            }.getOrNull()
        if (resolved != null) {
            TriggerBridge.dispatcher = resolved
        }
        return resolved
    }
}
