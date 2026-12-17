package com.danielealbano.androidremotecontrolmcp.core.assistant

import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Level 1 writes. Canonical surface from the spec, backed by `switchboard_settings`. */
interface AppSettingsStore {
    suspend fun currentSafetyMode(): SafetyMode

    suspend fun setSafetyMode(mode: SafetyMode)

    suspend fun setPcEndpoint(url: String)

    suspend fun setCloudApiUrl(url: String)

    suspend fun setCloudApiKey(key: String)

    suspend fun setPcBearerToken(token: String)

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
        override suspend fun currentSafetyMode(): SafetyMode = repository.readSnapshot().safetyMode

        override suspend fun setSafetyMode(mode: SafetyMode) {
            repository.setSafetyMode(mode)
        }

        override suspend fun setPcEndpoint(url: String) {
            repository.setPcEndpointUrl(url)
        }

        override suspend fun setCloudApiUrl(url: String) {
            repository.setCloudApiUrl(url)
        }

        override suspend fun setCloudApiKey(key: String) {
            repository.setCloudApiKey(key)
        }

        override suspend fun setPcBearerToken(token: String) {
            repository.setPcBearerToken(token)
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
