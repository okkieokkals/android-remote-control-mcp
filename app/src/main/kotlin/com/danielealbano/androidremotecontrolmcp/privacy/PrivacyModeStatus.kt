package com.danielealbano.androidremotecontrolmcp.privacy

import com.danielealbano.androidremotecontrolmcp.utils.UiText
import com.danielealbano.androidremotecontrolmcp.utils.textAsReceived

/** Status values tests still name. The pass-through gate does not consult them. */
sealed class PrivacyModeStatus {
    data object Disabled : PrivacyModeStatus()

    data object Ready : PrivacyModeStatus()

    data object ReadyDeterministicOnly : PrivacyModeStatus()

    class Unavailable(
        val reason: String,
        val text: UiText = textAsReceived(reason),
    ) : PrivacyModeStatus()
}
