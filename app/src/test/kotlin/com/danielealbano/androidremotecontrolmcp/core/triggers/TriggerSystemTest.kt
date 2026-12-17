package com.danielealbano.androidremotecontrolmcp.core.triggers

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.danielealbano.androidremotecontrolmcp.core.assistant.AssistantOpener
import com.danielealbano.androidremotecontrolmcp.core.routing.ScreenPush
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@DisplayName("TriggerSystem")
class TriggerSystemTest {
    @TempDir
    lateinit var tempDir: File

    @Test
    fun `built in ids and the run action match the shortcut contract`() {
        assertEquals("io.github.okkieokkals.switchboard.RUN_ACTION", RUN_ACTION)
        assertEquals("action_id", EXTRA_ACTION_ID)
        assertEquals("prompt", EXTRA_PROMPT)
        assertEquals("target", EXTRA_TARGET)
        assertEquals("slot", EXTRA_SLOT)
        assertEquals("SwitchboardTriggers", TRIGGER_LOG_TAG)
        assertEquals("SwitchboardKey", KEY_LOG_TAG)
        BuiltInAction.entries.forEach { action ->
            assertEquals(action, BuiltInAction.fromId(action.id))
        }
        assertNull(BuiltInAction.fromId("nope"))
        assertNull(BuiltInAction.fromId(null))
    }

    @Test
    fun `default slots cover shortcuts the tile and essential key gestures`() =
        runTest(UnconfinedTestDispatcher()) {
            val registry = registry("defaults")
            assertEquals(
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
                ),
                DEFAULT_TRIGGER_SLOTS,
            )
            val snapshot = registry.slots()
            assertEquals(DEFAULT_TRIGGER_SLOTS, snapshot)
            snapshot[TriggerSlot.SHORTCUT_1] = "other"
            assertEquals(BuiltInAction.PUSH_SCREEN_TO_PC.id, registry.slots()[TriggerSlot.SHORTCUT_1])
        }

    @Test
    fun `a slot extra wins over an action id and a blank slot falls through`() {
        assertEquals(
            RunActionRequest.Slot(TriggerSlot.ESSENTIAL_DOUBLE),
            selectRunAction(TriggerSlot.ESSENTIAL_DOUBLE, BuiltInAction.PUSH_SCREEN_TO_PC.id),
        )
        assertEquals(
            RunActionRequest.Action(BuiltInAction.CYCLE_SAFETY_MODE.id),
            selectRunAction("  ", BuiltInAction.CYCLE_SAFETY_MODE.id),
        )
        assertEquals(
            RunActionRequest.Slot("essential_double"),
            selectRunAction("essential_\ndouble", null),
        )
        assertNull(selectRunAction(null, null))
        assertNull(selectRunAction("", " "))
    }

    @Test
    fun `dispatchMappedSlot runs the action stored on the essential slot`() =
        runTest(UnconfinedTestDispatcher()) {
            val opener = RecordingOpener()
            val effects = RecordingEffects()
            val registry = registry("mapped-slot", effects, assistant = opener)
            registry.dispatchMappedSlot(
                TriggerSlot.ESSENTIAL_DOUBLE,
                extraPrompt = "hi",
                targetOverride = "cloud",
            )
            registry.dispatchMappedSlot("shortcut_9")
            advanceUntilIdle()
            assertEquals(listOf("hi"), opener.prompts)
            assertEquals(listOf("unknown slot: shortcut_9"), effects.warnings)
        }

    @Test
    fun `setSlot remaps a slot and an unknown slot does not throw`() =
        runTest(UnconfinedTestDispatcher()) {
            val effects = RecordingEffects()
            val push = RecordingPush()
            val registry = registry("remap", effects, push)
            registry.setSlot(TriggerSlot.SHORTCUT_1, BuiltInAction.PUSH_CLIPBOARD_TO_PC.id)
            assertEquals(BuiltInAction.PUSH_CLIPBOARD_TO_PC.id, registry.slots()[TriggerSlot.SHORTCUT_1])

            registry.dispatchSlot(TriggerSlot.SHORTCUT_1, extraPrompt = "look", targetOverride = "pc")
            assertEquals(
                listOf(Triple(BuiltInAction.PUSH_CLIPBOARD_TO_PC.id, "look", "pc")),
                push.calls,
            )
            assertEquals(emptyList<String>(), effects.infos)

            registry.dispatchSlot("shortcut_9")
            assertEquals(listOf("unknown slot: shortcut_9"), effects.warnings)
        }

    @Test
    fun `cycle safety mode persists the next mode and wraps`() =
        runTest(UnconfinedTestDispatcher()) {
            val effects = RecordingEffects()
            val (store, settings, registry) = storedRegistry("cycle", effects)
            val expected =
                listOf(
                    SafetyMode.READ_ONLY,
                    SafetyMode.ASK_FIRST,
                    SafetyMode.READ_ONLY,
                )
            expected.forEach { next ->
                registry.perform(BuiltInAction.CYCLE_SAFETY_MODE.id, null, null)
                assertEquals(next, settings.safetyMode.value)
            }
            assertEquals(
                listOf(
                    "cycle_safety_mode ASK_FIRST -> READ_ONLY",
                    "cycle_safety_mode READ_ONLY -> ASK_FIRST",
                    "cycle_safety_mode ASK_FIRST -> READ_ONLY",
                ),
                effects.infos,
            )
            assertEquals(
                listOf(
                    "Safety mode: Read-Only",
                    "Safety mode: Ask First",
                    "Safety mode: Read-Only",
                ),
                effects.toasts,
            )
            assertEquals(3, effects.refreshes)

            settings.setSafetyMode(SafetyMode.FULL_AUTO)
            settings.settings.first { it.safetyMode == SafetyMode.FULL_AUTO }
            registry.perform(BuiltInAction.CYCLE_SAFETY_MODE.id, null, null)
            assertEquals(SafetyMode.READ_ONLY, settings.safetyMode.value)
            assertEquals("cycle_safety_mode FULL_AUTO -> READ_ONLY", effects.infos.last())
            val reopened = SwitchboardSettingsRepository(store, backgroundScope)
            assertEquals(
                SafetyMode.READ_ONLY,
                reopened.settings.first { it.safetyMode == SafetyMode.READ_ONLY }.safetyMode,
            )
        }

    @Test
    fun `push actions delegate and the assistant opens`() =
        runTest(UnconfinedTestDispatcher()) {
            val effects = RecordingEffects()
            val push = RecordingPush()
            val opener = RecordingOpener()
            val registry = registry("phase3", effects, push, opener)
            val pushes =
                listOf(
                    BuiltInAction.PUSH_SCREEN_TO_PC.id,
                    BuiltInAction.PUSH_CLIPBOARD_TO_PC.id,
                    BuiltInAction.CUSTOM_PROMPT_PUSH.id,
                )
            pushes.forEach { id ->
                registry.perform(id, extraPrompt = "summarize", targetOverride = "cloud")
            }
            registry.perform(BuiltInAction.OPEN_CONTROL_ASSISTANT.id, "summarize", "cloud")
            assertEquals(
                pushes.map { Triple(it, "summarize", "cloud") },
                push.calls,
            )
            assertEquals(listOf(BuiltInAction.OPEN_CONTROL_ASSISTANT.id), effects.infos)
            assertEquals(listOf("Assistant"), effects.toasts)
            assertEquals(listOf("summarize"), opener.prompts)
            assertEquals(emptyList<String>(), effects.warnings)

            registry.perform("not_an_action", null, null)
            registry.perform("", null, null)
            registry.dispatch("also_unknown")
            registry.dispatch(BuiltInAction.PUSH_SCREEN_TO_PC.id)
            registry.dispatch(BuiltInAction.PUSH_SCREEN_TO_PC.id)
            assertEquals(
                listOf(
                    "unknown action: not_an_action",
                    "unknown action: ",
                    "unknown action: also_unknown",
                    "push rate limited",
                ),
                effects.warnings,
            )
            assertEquals(
                pushes.map { Triple(it, "summarize", "cloud") } +
                    Triple(BuiltInAction.PUSH_SCREEN_TO_PC.id, null, null),
                push.calls,
            )
        }

    @Test
    fun `launcher plans are the four shortcut slots`() {
        val plans = planShortcuts(DEFAULT_TRIGGER_SLOTS)
        assertEquals(LAUNCHER_SHORTCUT_SLOTS, plans.map { it.slot })
        assertEquals(
            listOf(
                BuiltInAction.PUSH_SCREEN_TO_PC.id,
                BuiltInAction.OPEN_CONTROL_ASSISTANT.id,
                BuiltInAction.CYCLE_SAFETY_MODE.id,
                BuiltInAction.PUSH_CLIPBOARD_TO_PC.id,
            ),
            plans.map { it.actionId },
        )
        BuiltInAction.entries.forEach { action -> labelRes(action) }
        val custom = planShortcuts(mapOf(TriggerSlot.SHORTCUT_2 to "my_action"))
        assertEquals(listOf("my_action"), custom.map { it.labelArg })
        BuiltInAction.entries.forEach { action -> shortLabelRes(action) }
    }

    @Test
    fun `action ids drop control characters and stop at 64 chars`() {
        assertEquals("cycle_safety_mode", sanitizeActionId("cycle_\nsafety\u0000_mode"))
        assertEquals("a".repeat(MAX_ACTION_ID_CHARS), sanitizeActionId("a".repeat(80)))
        assertEquals(12, clampShortLabel("Push clipboard to PC").length)
        assertEquals("Push clipboa", clampShortLabel("Push clipboard to PC"))
    }

    @Test
    fun `a custom prompt slot sends the saved template unless a prompt is passed`() =
        runTest(UnconfinedTestDispatcher()) {
            val push = RecordingPush()
            val store =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { File(tempDir, "template.preferences_pb") },
                )
            val settings = SwitchboardSettingsRepository(store, backgroundScope)
            val registry = ActionRegistry(settings, RecordingEffects(), push, backgroundScope, RecordingOpener())
            settings.setPromptTemplate(TriggerSlot.ESSENTIAL_LONG, "Extract tasks")
            settings.settings.first { it.promptTemplates[TriggerSlot.ESSENTIAL_LONG] == "Extract tasks" }
            registry.dispatchSlot(TriggerSlot.ESSENTIAL_LONG)
            registry.dispatchSlot(TriggerSlot.ESSENTIAL_LONG, extraPrompt = "now")
            registry.dispatchSlot(TriggerSlot.SHORTCUT_1)
            assertEquals(
                listOf(
                    Triple(BuiltInAction.CUSTOM_PROMPT_PUSH.id, "Extract tasks", null),
                    Triple(BuiltInAction.CUSTOM_PROMPT_PUSH.id, "now", null),
                    Triple(BuiltInAction.PUSH_SCREEN_TO_PC.id, null, null),
                ),
                push.calls,
            )
        }

    private fun TestScope.registry(
        name: String,
        effects: RecordingEffects = RecordingEffects(),
        push: ScreenPush = RecordingPush(),
        assistant: AssistantOpener = RecordingOpener(),
    ): ActionRegistry {
        val store =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { File(tempDir, "$name.preferences_pb") },
            )
        val settings = SwitchboardSettingsRepository(store, backgroundScope)
        return ActionRegistry(settings, effects, push, backgroundScope, assistant)
    }

    private fun TestScope.storedRegistry(
        name: String,
        effects: RecordingEffects,
    ): Triple<DataStore<Preferences>, SwitchboardSettingsRepository, ActionRegistry> {
        val store =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { File(tempDir, "$name.preferences_pb") },
            )
        val settings = SwitchboardSettingsRepository(store, backgroundScope)
        return Triple(store, settings, ActionRegistry(settings, effects, RecordingPush(), backgroundScope, RecordingOpener()))
    }
}

private class RecordingOpener : AssistantOpener {
    val prompts = mutableListOf<String?>()

    override fun open(prompt: String?) {
        prompts += prompt
    }
}

private class RecordingPush : ScreenPush {
    val calls = mutableListOf<Triple<String, String?, String?>>()

    override suspend fun pushBuiltIn(
        actionId: String,
        prompt: String?,
        target: String?,
    ) {
        calls += Triple(actionId, prompt, target)
    }
}

private class RecordingEffects : TriggerEffects {
    val infos = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    val toasts = mutableListOf<String>()
    var refreshes: Int = 0

    override fun report(
        message: String,
        warn: Boolean,
        toastMessage: String?,
    ) {
        if (warn) warnings += message else infos += message
        toasts += toastMessage ?: message
    }

    override fun refreshSafetyTile() {
        refreshes += 1
    }
}
