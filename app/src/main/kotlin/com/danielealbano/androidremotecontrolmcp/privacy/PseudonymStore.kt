package com.danielealbano.androidremotecontrolmcp.privacy

import com.danielealbano.androidremotecontrolmcp.data.model.PlaceholderFormat

/**
 * Empty stand-in. Nothing is stored, so [placeholderFor] returns the clear value and [resolve] finds nothing.
 * Kept so tool tests that built placeholders still compile; the gate no longer produces tokens.
 */
class PseudonymStore {
    fun clear() = Unit

    fun resolve(token: String): String? = null

    fun placeholderFor(
        value: String,
        category: PiiCategory,
        format: PlaceholderFormat,
    ): String = value
}
