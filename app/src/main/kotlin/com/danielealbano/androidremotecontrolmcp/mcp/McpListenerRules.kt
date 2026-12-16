package com.danielealbano.androidremotecontrolmcp.mcp

import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.SettingProblem

/**
 * What keeps the configured listeners from starting, setting by setting; both null when the server can start.
 *
 * @property specificAddressError The problem with the Specific IP address, or null.
 */
data class ListenerSettingsCheck(
    val specificAddressError: SettingProblem? = null,
) {
    /** The problem that keeps the server from starting, or null when it can start. */
    val startProblem: SettingProblem?
        get() = specificAddressError
}

/**
 * The rules of the server's listeners. The main listener always runs, on the binding address and port of the
 * settings, serving HTTP or HTTPS.
 */
interface McpListenerRules {
    /** Checks the listener settings of [config] against the addresses the device has right now. */
    fun check(config: ServerConfig): ListenerSettingsCheck
}
