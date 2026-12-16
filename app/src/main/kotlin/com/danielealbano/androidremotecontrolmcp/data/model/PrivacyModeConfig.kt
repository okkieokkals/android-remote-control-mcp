package com.danielealbano.androidremotecontrolmcp.data.model

import com.danielealbano.androidremotecontrolmcp.privacy.PiiCategory

enum class RedactionMode { PSEUDONYMIZE, REDACT }

enum class PlaceholderFormat { HASHED, NUMBERED }

/**
 * Leftover shape so tool tests can still say "privacy on". The pass-through gate ignores it.
 * Phase 0 does not persist this.
 */
data class PrivacyModeConfig(
    val enabled: Boolean = false,
    val disabledCategories: Set<PiiCategory> = emptySet(),
    val redactionMode: RedactionMode = RedactionMode.PSEUDONYMIZE,
    val placeholderFormat: PlaceholderFormat = PlaceholderFormat.HASHED,
)
