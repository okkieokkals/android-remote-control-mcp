package com.danielealbano.androidremotecontrolmcp.privacy

import javax.inject.Inject
import javax.inject.Singleton

/** [text] after substitution, and any placeholder tokens a stricter gate refused. */
data class StrictSubstitution(
    val text: String,
    val refused: List<String>,
)

/**
 * Pass-through stand-in for pseudonym reversal. Phase 0 removed the privacy model, so tool arguments
 * are already clear text. Phase 1's SafetyGateManager replaces this seam.
 */
@Singleton
class PlaceholderSubstitutor
    @Inject
    constructor() {
        /** Accepts the old store argument so existing test call sites keep compiling. The store is ignored. */
        constructor(ignored: PseudonymStore) : this()

        fun substitute(text: String): String = text

        fun substituteStrict(text: String): StrictSubstitution = StrictSubstitution(text, emptyList())
    }
