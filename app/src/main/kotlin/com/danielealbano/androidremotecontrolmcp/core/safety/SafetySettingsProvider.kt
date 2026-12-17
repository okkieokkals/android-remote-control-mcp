package com.danielealbano.androidremotecontrolmcp.core.safety

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Mode and blocked-app list the safety gate reads on every call.
 *
 * [safetyMode] and [blockedPackages] are hot flows for the tile and shortcuts. [SafetyGateManager] does not trust
 * [StateFlow.value] on a cold start: that value is the in-memory default until DataStore finishes its first read.
 * [readSafetyState] suspends until the persisted snapshot is available.
 */
interface SafetySettingsProvider {
    val safetyMode: StateFlow<SafetyMode>
    val blockedPackages: StateFlow<Set<String>>

    /**
     * Hydrated mode and block list.
     * The default reads the in-memory flows, which are never waiting on disk.
     */
    suspend fun readSafetyState(): Pair<SafetyMode, Set<String>> = safetyMode.value to blockedPackages.value
}

/**
 * Process-local settings so the app and the unit tests have a gate before the DataStore repository exists.
 *
 * Defaults are Ask First and [DEFAULT_BLOCKED_PACKAGES].
 */
class InMemorySafetySettings(
    initialMode: SafetyMode = SafetyMode.ASK_FIRST,
    initialBlockedPackages: Set<String> = DEFAULT_BLOCKED_PACKAGES,
) : SafetySettingsProvider {
    private val mode = MutableStateFlow(initialMode)
    private val blocked = MutableStateFlow(initialBlockedPackages.toSet())

    override val safetyMode: StateFlow<SafetyMode> = mode.asStateFlow()
    override val blockedPackages: StateFlow<Set<String>> = blocked.asStateFlow()

    fun setSafetyMode(mode: SafetyMode) {
        this.mode.value = mode
    }

    fun setBlockedPackages(packages: Set<String>) {
        blocked.value = packages.toSet()
    }
}
