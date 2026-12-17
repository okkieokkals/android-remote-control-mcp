package com.danielealbano.androidremotecontrolmcp.core.assistant

import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Level 1 writes. Canonical surface from the spec, backed by `switchboard_settings`. */
interface AppSettingsStore {
    suspend fun setSafetyMode(mode: SafetyMode)

    suspend fun setPcEndpoint(url: String)

    suspend fun setEssentialKeyEnabled(enabled: Boolean)

    suspend fun mapTrigger(
        slot: String,
        actionId: String,
    )
}

@Singleton
class RepositoryAppSettings
    @Inject
    constructor(
        private val repository: SwitchboardSettingsRepository,
    ) : AppSettingsStore {
        override suspend fun setSafetyMode(mode: SafetyMode) {
            repository.setSafetyMode(mode)
        }

        override suspend fun setPcEndpoint(url: String) {
            repository.setPcEndpointUrl(url)
        }

        override suspend fun setEssentialKeyEnabled(enabled: Boolean) {
            repository.setEssentialKeyEnabled(enabled)
        }

        override suspend fun mapTrigger(
            slot: String,
            actionId: String,
        ) {
            repository.mapTrigger(slot, actionId)
        }
    }
