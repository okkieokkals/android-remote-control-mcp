package com.danielealbano.androidremotecontrolmcp.core.safety

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Mode and blocked-app list the safety gate reads on every call.
 *
 * Session B's settings repository replaces [InMemorySafetySettings]. The flows are hot: [SafetyGateManager] reads
 * [StateFlow.value] when a call is decided and does not collect them.
 */
interface SafetySettingsProvider {
    val safetyMode: StateFlow<SafetyMode>
    val blockedPackages: StateFlow<Set<String>>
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
