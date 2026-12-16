package com.danielealbano.androidremotecontrolmcp.privacy

import com.danielealbano.androidremotecontrolmcp.data.model.PrivacyModeConfig
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pass-through stand-in. Privacy Mode is gone; tools that still ask whether it is enabled always
 * hear that it is off. Phase 1's SafetyGateManager replaces this seam.
 */
@Singleton
class PrivacyModeManager
    @Inject
    constructor() {
        suspend fun currentConfig(): PrivacyModeConfig = PrivacyModeConfig()

        fun shutdown() = Unit
    }
