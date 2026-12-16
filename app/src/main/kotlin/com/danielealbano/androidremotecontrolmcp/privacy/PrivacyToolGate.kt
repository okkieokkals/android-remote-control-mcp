package com.danielealbano.androidremotecontrolmcp.privacy

import com.danielealbano.androidremotecontrolmcp.services.accessibility.MultiWindowResult
import com.danielealbano.androidremotecontrolmcp.services.accessibility.WindowData
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pass-through seam every MCP tool calls before it returns device text.
 *
 * Phase 0 removed on-device PII detection. Each method returns its input unchanged and flags nothing.
 * Phase 1's SafetyGateManager replaces this class on the same call sites.
 */
@Singleton
class PrivacyToolGate
    @Inject
    constructor() {
        suspend fun text(
            text: String?,
            fieldName: String,
        ): String? = text

        suspend fun texts(items: List<Pair<String?, String>>): List<String?> = items.map { it.first }

        suspend fun nodeTexts(
            windows: List<WindowData>,
            items: List<Pair<String?, String>>,
        ): List<String?> = items.map { it.first }

        suspend fun nodeText(
            windows: List<WindowData>,
            text: String?,
            nodeId: String,
            passwordInput: Boolean = false,
        ): String? = text

        suspend fun tree(result: MultiWindowResult): ProcessedTree = ProcessedTree(result, emptyList())

        suspend fun fields(items: List<Pair<String?, PiiCategory>>): List<String?> = items.map { it.first }
    }
