package com.danielealbano.androidremotecontrolmcp.privacy

import com.danielealbano.androidremotecontrolmcp.services.accessibility.BoundsData
import com.danielealbano.androidremotecontrolmcp.services.accessibility.MultiWindowResult

/** A screen tree handed back by [PrivacyToolGate.tree], plus bounds a future gate may flag. */
data class ProcessedTree(
    val result: MultiWindowResult,
    val flaggedBounds: List<BoundsData>,
)
