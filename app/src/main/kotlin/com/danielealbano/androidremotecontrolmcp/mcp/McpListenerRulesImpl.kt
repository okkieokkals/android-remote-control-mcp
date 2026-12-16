package com.danielealbano.androidremotecontrolmcp.mcp

import android.net.InetAddresses
import com.danielealbano.androidremotecontrolmcp.data.model.BindingAddress
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.SettingProblem
import com.danielealbano.androidremotecontrolmcp.utils.NetworkUtils
import java.net.Inet6Address
import java.net.InetAddress
import javax.inject.Inject

/**
 * [McpListenerRules] on the device's addresses. [parseNumericAddress] parses an IP literal and NEVER resolves a
 * host name (null for anything else); [deviceAddresses] lists the addresses assigned to the device right now.
 */
class McpListenerRulesImpl internal constructor(
    private val parseNumericAddress: (String) -> InetAddress?,
    private val deviceAddresses: () -> Collection<InetAddress>,
) : McpListenerRules {
    @Inject
    constructor() : this(::parseNumericAddressOrNull, NetworkUtils::deviceAddresses)

    override fun check(config: ServerConfig): ListenerSettingsCheck =
        ListenerSettingsCheck(
            specificAddressError =
                if (config.bindingAddress == BindingAddress.SPECIFIC) specificAddressError(config.bindHost) else null,
        )

    private fun specificAddressError(text: String): SettingProblem? {
        // Parsed without its zone index, so that a zone gets its own error whatever the parser makes of it
        val address = if (text.isEmpty()) null else parseNumericAddress(text.substringBefore('%'))
        return when {
            text.isEmpty() -> {
                SettingProblem(SettingProblem.Reason.BIND_ADDRESS_EMPTY, "Enter the IP address to bind to")
            }

            address == null -> {
                SettingProblem(
                    SettingProblem.Reason.BIND_ADDRESS_NOT_IP,
                    "\"$text\" is not an IPv4 or IPv6 address",
                    listOf(text),
                )
            }

            address is Inet6Address && address.isLinkLocalAddress -> {
                SettingProblem(
                    SettingProblem.Reason.BIND_ADDRESS_LINK_LOCAL,
                    "IPv6 link-local addresses (fe80::/10) cannot be used: binding to one needs an interface name",
                )
            }

            // A zone index means nothing off the device: the URLs shown and shared would carry it
            '%' in text -> {
                val zone = "%${text.substringAfter('%')}"
                SettingProblem(
                    SettingProblem.Reason.BIND_ADDRESS_ZONE_INDEX,
                    "Remove the zone index ($zone): this address does not need one",
                    listOf(zone),
                )
            }

            deviceAddresses().none { it.address.contentEquals(address.address) } -> {
                SettingProblem(
                    SettingProblem.Reason.BIND_ADDRESS_NOT_ON_DEVICE,
                    "$text is not an address of this device",
                    listOf(text),
                )
            }

            else -> {
                null
            }
        }
    }

    private companion object {
        fun parseNumericAddressOrNull(text: String): InetAddress? =
            if (InetAddresses.isNumericAddress(text)) InetAddresses.parseNumericAddress(text) else null
    }
}
