package com.danielealbano.androidremotecontrolmcp.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.danielealbano.androidremotecontrolmcp.core.safety.DEFAULT_BLOCKED_PACKAGES
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.triggers.DEFAULT_TRIGGER_SLOTS
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerSlot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalCoroutinesApi::class)
@DisplayName("SwitchboardSettingsRepository")
class SwitchboardSettingsRepositoryTest {
    @TempDir
    lateinit var tempDir: File

    @Test
    fun `safety mode cycles read only then ask first then full auto`() {
        assertEquals(SafetyMode.ASK_FIRST, SafetyMode.READ_ONLY.next())
        assertEquals(SafetyMode.FULL_AUTO, SafetyMode.ASK_FIRST.next())
        assertEquals(SafetyMode.READ_ONLY, SafetyMode.FULL_AUTO.next())
        assertEquals(SafetyMode.ASK_FIRST, SafetyMode.fromStored(null))
        assertEquals(SafetyMode.ASK_FIRST, SafetyMode.fromStored("NOPE"))
        assertEquals(SafetyMode.FULL_AUTO, SafetyMode.fromStored("FULL_AUTO"))
    }

    @Test
    fun `every key round trips and the safety flows match the snapshot`() =
        runTest(UnconfinedTestDispatcher()) {
            val store =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { File(tempDir, "round.preferences_pb") },
                )
            val repo = SwitchboardSettingsRepository(store, backgroundScope)

            assertEquals(SafetyMode.ASK_FIRST, repo.safetyMode.value)
            assertEquals(DEFAULT_BLOCKED_PACKAGES, repo.blockedPackages.value)
            assertEquals("", repo.pcEndpointUrl.value)
            assertEquals("", repo.pcBearerToken.value)
            assertEquals(DEFAULT_CLOUD_API_URL, repo.cloudApiUrl.value)
            assertEquals("", repo.cloudApiKey.value)
            assertEquals(DEFAULT_CLOUD_MODEL, repo.cloudModel.value)
            assertFalse(repo.essentialKeyEnabled.value)
            assertTrue(repo.ignoreWhenLocked.value)
            assertEquals(DEFAULT_TRIGGER_SLOTS, repo.triggerSlots.value)

            val blocked = setOf("com.example.bank")
            val slots = LinkedHashMap(DEFAULT_TRIGGER_SLOTS)
            slots[TriggerSlot.SHORTCUT_1] = "custom_action"
            repo.setSafetyMode(SafetyMode.READ_ONLY)
            repo.setBlockedPackages(blocked)
            repo.setPcEndpointUrl("http://127.0.0.1:8787/ingest")
            repo.setPcBearerToken("local-token")
            repo.setCloudApiUrl("https://example.test/v1/chat/completions")
            repo.setCloudApiKey("test-key")
            repo.setCloudModel("grok-test")
            repo.setEssentialKeyEnabled(true)
            repo.setIgnoreWhenLocked(false)
            repo.setTriggerSlots(slots)

            val stored =
                repo.settings.first {
                    it.safetyMode == SafetyMode.READ_ONLY && it.essentialKeyEnabled && !it.ignoreWhenLocked
                }
            assertEquals(stored.safetyMode, repo.safetyMode.value)
            assertEquals(blocked, repo.blockedPackages.value)
            assertEquals("http://127.0.0.1:8787/ingest", repo.pcEndpointUrl.value)
            assertEquals("local-token", repo.pcBearerToken.value)
            assertEquals("https://example.test/v1/chat/completions", repo.cloudApiUrl.value)
            assertEquals("test-key", repo.cloudApiKey.value)
            assertEquals("grok-test", repo.cloudModel.value)
            assertTrue(repo.essentialKeyEnabled.value)
            assertFalse(repo.ignoreWhenLocked.value)
            assertEquals("custom_action", repo.triggerSlots.value[TriggerSlot.SHORTCUT_1])
            assertEquals(stored, repo.settings.value)

            val reopened = SwitchboardSettingsRepository(store, backgroundScope)
            assertEquals(stored, reopened.settings.first { it.cloudModel == "grok-test" })
        }

    @Test
    fun `cold start cycle reads the persisted mode inside the edit`() =
        runTest(UnconfinedTestDispatcher()) {
            val store = DelayedReadDataStore(emptyPreferences())
            store.edit { prefs ->
                prefs[SwitchboardPreferenceKeys.safetyMode] = SafetyMode.FULL_AUTO.name
            }
            val repo = SwitchboardSettingsRepository(store, backgroundScope)
            assertEquals(SafetyMode.ASK_FIRST, repo.safetyMode.value)

            val (previous, next) = repo.cycleSafetyMode()
            assertEquals(SafetyMode.FULL_AUTO, previous)
            assertEquals(SafetyMode.READ_ONLY, next)
            assertEquals(SafetyMode.ASK_FIRST, repo.safetyMode.value)

            store.release()
            assertEquals(SafetyMode.READ_ONLY, repo.settings.first { it.safetyMode == SafetyMode.READ_ONLY }.safetyMode)
            val (mode, blocked) = repo.readSafetyState()
            assertEquals(SafetyMode.READ_ONLY, mode)
            assertEquals(DEFAULT_BLOCKED_PACKAGES, blocked)
        }

    @Test
    fun `one slot update keeps the other default slots`() =
        runTest(UnconfinedTestDispatcher()) {
            val repo = repository("slot")
            repo.mapTrigger(TriggerSlot.ESSENTIAL_LONG, "push_screen_to_pc")
            val slots =
                repo.settings
                    .first { it.triggerSlots[TriggerSlot.ESSENTIAL_LONG] == "push_screen_to_pc" }
                    .triggerSlots
            assertEquals("push_screen_to_pc", slots[TriggerSlot.ESSENTIAL_LONG])
            assertEquals(DEFAULT_TRIGGER_SLOTS[TriggerSlot.SHORTCUT_2], slots[TriggerSlot.SHORTCUT_2])
        }

    @Test
    fun `an unknown safety mode and unreadable slot json fall back without throwing`() =
        runTest(UnconfinedTestDispatcher()) {
            val store =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { File(tempDir, "fallback.preferences_pb") },
                )
            val repo = SwitchboardSettingsRepository(store, backgroundScope)
            repo.setSafetyMode(SafetyMode.FULL_AUTO)
            repo.mapTrigger(TriggerSlot.SHORTCUT_4, "custom_prompt_push")
            repo.settings.first { it.safetyMode == SafetyMode.FULL_AUTO }

            store.edit { prefs ->
                prefs[SwitchboardPreferenceKeys.safetyMode] = "NOPE"
                prefs[SwitchboardPreferenceKeys.triggerSlots] = "not-json"
            }

            val stored =
                repo.settings.first {
                    it.safetyMode == SafetyMode.ASK_FIRST && it.triggerSlots == DEFAULT_TRIGGER_SLOTS
                }
            assertEquals(SafetyMode.ASK_FIRST, stored.safetyMode)
            assertEquals(DEFAULT_TRIGGER_SLOTS, repo.triggerSlots.value)
        }

    @Test
    fun `default target prompt templates and slot mappings round trip`() =
        runTest(UnconfinedTestDispatcher()) {
            val store =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { File(tempDir, "phase3.preferences_pb") },
                )
            val repo = SwitchboardSettingsRepository(store, backgroundScope)
            assertEquals(DEFAULT_TARGET_AUTO, repo.defaultTarget.value)
            assertEquals(emptyMap<String, String>(), repo.promptTemplates.value)

            repo.setDefaultTarget(DEFAULT_TARGET_PC)
            repo.mapTrigger(TriggerSlot.SHORTCUT_2, "custom_prompt_push")
            repo.setPromptTemplate(TriggerSlot.SHORTCUT_2, "Summarize the screen")
            repo.setPromptTemplate(TriggerSlot.ESSENTIAL_LONG, "Extract tasks")
            val stored =
                repo.settings.first {
                    it.defaultTarget == DEFAULT_TARGET_PC &&
                        it.promptTemplates[TriggerSlot.ESSENTIAL_LONG] == "Extract tasks"
                }
            assertEquals("custom_prompt_push", stored.triggerSlots[TriggerSlot.SHORTCUT_2])
            assertEquals("Summarize the screen", stored.promptTemplates[TriggerSlot.SHORTCUT_2])
            assertEquals(DEFAULT_TRIGGER_SLOTS[TriggerSlot.SHORTCUT_1], stored.triggerSlots[TriggerSlot.SHORTCUT_1])

            val reopened = SwitchboardSettingsRepository(store, backgroundScope)
            assertEquals(stored, reopened.settings.first { it.defaultTarget == DEFAULT_TARGET_PC })

            repo.setDefaultTarget("sideways")
            repo.setPromptTemplate(TriggerSlot.ESSENTIAL_LONG, " ")
            val normalized =
                repo.settings.first {
                    it.defaultTarget == DEFAULT_TARGET_AUTO &&
                        TriggerSlot.ESSENTIAL_LONG !in it.promptTemplates
                }
            assertEquals(DEFAULT_TARGET_AUTO, normalized.defaultTarget)
            assertEquals("Summarize the screen", normalized.promptTemplates[TriggerSlot.SHORTCUT_2])

            store.edit { prefs ->
                prefs[SwitchboardPreferenceKeys.defaultTarget] = "nope"
                prefs[SwitchboardPreferenceKeys.promptTemplates] = "not-json"
            }
            val fallback =
                repo.settings.first {
                    it.defaultTarget == DEFAULT_TARGET_AUTO && it.promptTemplates.isEmpty()
                }
            assertTrue(fallback.promptTemplates.isEmpty())
        }

    @Test
    fun `an empty slot object is stored as an empty map and an empty block list sticks`() =
        runTest(UnconfinedTestDispatcher()) {
            val store =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { File(tempDir, "empty.preferences_pb") },
                )
            val repo = SwitchboardSettingsRepository(store, backgroundScope)
            repo.setBlockedPackages(emptySet())
            repo.setTriggerSlots(emptyMap())
            val stored = repo.settings.first { it.blockedPackages.isEmpty() && it.triggerSlots.isEmpty() }
            assertEquals(emptySet<String>(), stored.blockedPackages)
            assertEquals(emptyMap<String, String>(), stored.triggerSlots)

            store.edit { prefs -> prefs[SwitchboardPreferenceKeys.triggerSlots] = "{}" }
            val reread = repo.settings.first { it.triggerSlots.isEmpty() }
            assertTrue(reread.triggerSlots.isEmpty())
        }

    private fun TestScope.repository(name: String): SwitchboardSettingsRepository {
        val store =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { File(tempDir, "$name.preferences_pb") },
            )
        return SwitchboardSettingsRepository(store, backgroundScope)
    }
}

/**
 * [data] suspends until [release], so a repository built on it keeps the unhydrated default in its StateFlow.
 * [updateData] still sees the preferences already written.
 */
private class DelayedReadDataStore(
    initial: Preferences,
) : DataStore<Preferences> {
    private val current = AtomicReference(initial)
    private val released = CompletableDeferred<Unit>()

    override val data: Flow<Preferences> =
        flow {
            released.await()
            emit(current.get())
        }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        val next = transform(current.get())
        current.set(next)
        return next
    }

    fun release() {
        released.complete(Unit)
    }
}
