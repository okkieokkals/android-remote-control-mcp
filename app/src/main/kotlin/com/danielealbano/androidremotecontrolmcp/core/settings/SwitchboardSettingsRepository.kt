package com.danielealbano.androidremotecontrolmcp.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.danielealbano.androidremotecontrolmcp.core.safety.DEFAULT_BLOCKED_PACKAGES
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetySettingsProvider
import com.danielealbano.androidremotecontrolmcp.di.SwitchboardScope
import com.danielealbano.androidremotecontrolmcp.di.SwitchboardSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Dedicated `switchboard_settings` Preferences DataStore.
 *
 * Implements [SafetySettingsProvider] so the safety gate reads the persisted mode and blocked
 * packages. [safetyMode] is stored as the enum name. Cached with [SharingStarted.Eagerly] for the
 * tile and shortcuts. The gate uses [readSafetyState], which waits for the DataStore read, because
 * the eager flow's initial value is the unhydrated default.
 */
@Singleton
@Suppress("TooManyFunctions")
class SwitchboardSettingsRepository
    @Inject
    constructor(
        @SwitchboardSettingsDataStore private val dataStore: DataStore<Preferences>,
        @SwitchboardScope private val scope: CoroutineScope,
    ) : SafetySettingsProvider {
        val settings: StateFlow<SwitchboardSettings> =
            dataStore.data
                .map { prefs -> decode(prefs) }
                .stateIn(scope, SharingStarted.Eagerly, SwitchboardSettings())

        override val safetyMode: StateFlow<SafetyMode> = settings.mapState { it.safetyMode }
        override val blockedPackages: StateFlow<Set<String>> = settings.mapState { it.blockedPackages }
        val pcEndpointUrl: StateFlow<String> = settings.mapState { it.pcEndpointUrl }
        val pcBearerToken: StateFlow<String> = settings.mapState { it.pcBearerToken }
        val cloudApiUrl: StateFlow<String> = settings.mapState { it.cloudApiUrl }
        val cloudApiKey: StateFlow<String> = settings.mapState { it.cloudApiKey }
        val cloudModel: StateFlow<String> = settings.mapState { it.cloudModel }
        val essentialKeyEnabled: StateFlow<Boolean> = settings.mapState { it.essentialKeyEnabled }
        val ignoreWhenLocked: StateFlow<Boolean> = settings.mapState { it.ignoreWhenLocked }
        val triggerSlots: StateFlow<Map<String, String>> = settings.mapState { it.triggerSlots }
        val defaultTarget: StateFlow<String> = settings.mapState { it.defaultTarget }
        val promptTemplates: StateFlow<Map<String, String>> = settings.mapState { it.promptTemplates }

        suspend fun setSafetyMode(mode: SafetyMode) = editSettings { it.copy(safetyMode = mode) }

        /**
         * Advances the persisted mode inside one [DataStore.edit] transaction.
         * External triggers only: [SafetyMode.nextRestricted], so this never enters [SafetyMode.FULL_AUTO].
         * The in-app segmented toggle uses [setSafetyMode] and can still select all three modes.
         * Returns the mode that was stored and the mode that replaced it.
         * Does not read [safetyMode]'s in-memory value, which is still the default until hydration.
         */
        suspend fun cycleSafetyMode(): Pair<SafetyMode, SafetyMode> {
            var previous = SafetyMode.ASK_FIRST
            var next = SafetyMode.ASK_FIRST
            dataStore.edit { prefs ->
                val current = decode(prefs)
                previous = current.safetyMode
                next = current.safetyMode.nextRestricted()
                write(prefs, current.copy(safetyMode = next))
            }
            return previous to next
        }

        override suspend fun readSafetyState(): Pair<SafetyMode, Set<String>> {
            val snapshot = readSnapshot()
            return snapshot.safetyMode to snapshot.blockedPackages
        }

        /** Hydrated settings, including endpoint URLs. Does not log secrets. */
        suspend fun readSnapshot(): SwitchboardSettings = decode(dataStore.data.first())

        suspend fun setBlockedPackages(packages: Set<String>) = editSettings { it.copy(blockedPackages = packages) }

        suspend fun setPcEndpointUrl(url: String) = editSettings { it.copy(pcEndpointUrl = url) }

        suspend fun setPcBearerToken(token: String) = editSettings { it.copy(pcBearerToken = token) }

        suspend fun setCloudApiUrl(url: String) = editSettings { it.copy(cloudApiUrl = url) }

        suspend fun setCloudApiKey(key: String) = editSettings { it.copy(cloudApiKey = key) }

        suspend fun setCloudModel(model: String) = editSettings { it.copy(cloudModel = model) }

        suspend fun setEssentialKeyEnabled(enabled: Boolean) = editSettings { it.copy(essentialKeyEnabled = enabled) }

        suspend fun setIgnoreWhenLocked(ignore: Boolean) = editSettings { it.copy(ignoreWhenLocked = ignore) }

        suspend fun setTriggerSlots(slots: Map<String, String>) = editSettings { it.copy(triggerSlots = LinkedHashMap(slots)) }

        suspend fun mapTrigger(
            slot: String,
            actionId: String,
        ) = editSettings { current ->
            val updated = LinkedHashMap(current.triggerSlots)
            updated[slot] = actionId
            current.copy(triggerSlots = updated)
        }

        suspend fun setDefaultTarget(target: String) = editSettings { it.copy(defaultTarget = normalizeDefaultTarget(target)) }

        suspend fun setPromptTemplates(templates: Map<String, String>) =
            editSettings { it.copy(promptTemplates = LinkedHashMap(templates)) }

        /** Blank text removes the slot's template. */
        suspend fun setPromptTemplate(
            slot: String,
            template: String,
        ) = editSettings { current ->
            val updated = LinkedHashMap(current.promptTemplates)
            if (template.isBlank()) updated.remove(slot) else updated[slot] = template
            current.copy(promptTemplates = updated)
        }

        private suspend fun editSettings(transform: (SwitchboardSettings) -> SwitchboardSettings) {
            dataStore.edit { prefs -> write(prefs, transform(decode(prefs))) }
        }

        private fun decode(prefs: Preferences): SwitchboardSettings =
            SwitchboardSettings(
                safetyMode = SafetyMode.fromStored(prefs[SwitchboardPreferenceKeys.safetyMode]),
                blockedPackages = prefs[SwitchboardPreferenceKeys.blockedPackages] ?: DEFAULT_BLOCKED_PACKAGES,
                pcEndpointUrl = prefs[SwitchboardPreferenceKeys.pcEndpointUrl].orEmpty(),
                pcBearerToken = prefs[SwitchboardPreferenceKeys.pcBearerToken].orEmpty(),
                cloudApiUrl = prefs[SwitchboardPreferenceKeys.cloudApiUrl] ?: DEFAULT_CLOUD_API_URL,
                cloudApiKey = prefs[SwitchboardPreferenceKeys.cloudApiKey].orEmpty(),
                cloudModel = prefs[SwitchboardPreferenceKeys.cloudModel] ?: DEFAULT_CLOUD_MODEL,
                essentialKeyEnabled = prefs[SwitchboardPreferenceKeys.essentialKeyEnabled] ?: false,
                ignoreWhenLocked = prefs[SwitchboardPreferenceKeys.ignoreWhenLocked] ?: true,
                triggerSlots = decodeTriggerSlots(prefs[SwitchboardPreferenceKeys.triggerSlots]),
                defaultTarget = normalizeDefaultTarget(prefs[SwitchboardPreferenceKeys.defaultTarget]),
                promptTemplates = decodePromptTemplates(prefs[SwitchboardPreferenceKeys.promptTemplates]),
            )

        private fun write(
            prefs: MutablePreferences,
            value: SwitchboardSettings,
        ) {
            prefs[SwitchboardPreferenceKeys.safetyMode] = value.safetyMode.name
            prefs[SwitchboardPreferenceKeys.blockedPackages] = value.blockedPackages.toSet()
            prefs[SwitchboardPreferenceKeys.pcEndpointUrl] = value.pcEndpointUrl
            prefs[SwitchboardPreferenceKeys.pcBearerToken] = value.pcBearerToken
            prefs[SwitchboardPreferenceKeys.cloudApiUrl] = value.cloudApiUrl
            prefs[SwitchboardPreferenceKeys.cloudApiKey] = value.cloudApiKey
            prefs[SwitchboardPreferenceKeys.cloudModel] = value.cloudModel
            prefs[SwitchboardPreferenceKeys.essentialKeyEnabled] = value.essentialKeyEnabled
            prefs[SwitchboardPreferenceKeys.ignoreWhenLocked] = value.ignoreWhenLocked
            prefs[SwitchboardPreferenceKeys.triggerSlots] = encodeTriggerSlots(value.triggerSlots)
            prefs[SwitchboardPreferenceKeys.defaultTarget] = normalizeDefaultTarget(value.defaultTarget)
            prefs[SwitchboardPreferenceKeys.promptTemplates] = encodeStringMap(value.promptTemplates)
        }
    }

/** [StateFlow.value] stays in lockstep with the upstream flow; collectors follow the mapped values. */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private fun <T, R> StateFlow<T>.mapState(transform: (T) -> R): StateFlow<R> =
    object : StateFlow<R> {
        override val replayCache: List<R>
            get() = listOf(value)

        override val value: R
            get() = transform(this@mapState.value)

        override suspend fun collect(collector: FlowCollector<R>): Nothing {
            var seen = false
            var last: R? = null
            this@mapState.collect { upstream ->
                val mapped = transform(upstream)
                if (!seen || last != mapped) {
                    seen = true
                    last = mapped
                    collector.emit(mapped)
                }
            }
        }
    }
