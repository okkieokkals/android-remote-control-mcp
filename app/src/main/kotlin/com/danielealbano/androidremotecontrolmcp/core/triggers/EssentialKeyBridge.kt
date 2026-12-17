package com.danielealbano.androidremotecontrolmcp.core.triggers

import android.content.Context
import android.view.KeyEvent
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Wires [EssentialKeyGestureDetector] to the same slot map shortcuts use.
 * The accessibility service owns one of these while it is connected.
 */
internal class EssentialKeyBridge private constructor(
    private val detector: EssentialKeyGestureDetector,
) {
    fun handle(event: KeyEvent): Boolean = detector.handleKeyEvent(event)

    companion object {
        fun attach(
            context: Context,
            scope: CoroutineScope,
            settings: SwitchboardSettingsRepository,
            dispatcher: ActionDispatcher,
            deviceLocked: () -> Boolean = { keyguardLocked(context) },
            log: (String) -> Unit = { line -> logEssentialKeyLine(line) },
        ): EssentialKeyBridge {
            val detector =
                EssentialKeyGestureDetector(
                    context = context,
                    scope = scope,
                    isEnabled = { settings.essentialKeyEnabled.value },
                    ignoreWhenLocked = { settings.ignoreWhenLocked.value },
                    onGesture = { gesture -> dispatchGesture(scope, settings, dispatcher, log, gesture) },
                    deviceLocked = deviceLocked,
                )
            return EssentialKeyBridge(detector)
        }
    }
}

private fun logEssentialKeyLine(line: String) {
    android.util.Log.i(KEY_LOG_TAG, line)
}

private fun dispatchGesture(
    scope: CoroutineScope,
    settings: SwitchboardSettingsRepository,
    dispatcher: ActionDispatcher,
    log: (String) -> Unit,
    gesture: KeyGesture,
) {
    val slot = gesture.essentialSlot()
    scope.launch {
        val actionId = settings.readSnapshot().triggerSlots[slot].orEmpty()
        log(essentialKeyLogLine(gesture, actionId))
        dispatcher.dispatchMappedSlot(slot)
    }
}
