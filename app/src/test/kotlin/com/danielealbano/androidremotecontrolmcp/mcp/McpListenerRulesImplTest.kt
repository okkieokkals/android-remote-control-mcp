package com.danielealbano.androidremotecontrolmcp.mcp

import com.danielealbano.androidremotecontrolmcp.data.model.BindingAddress
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.SettingProblem
import com.danielealbano.androidremotecontrolmcp.data.model.toUiText
import com.danielealbano.androidremotecontrolmcp.testutil.EnglishStrings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.net.InetAddress

@DisplayName("McpListenerRulesImpl")
class McpListenerRulesImplTest {
    // Literals parsed from fixed bytes: the parser under test never resolves a name
    private val literals =
        mapOf(
            "127.0.0.1" to bytes(127, 0, 0, 1),
            "192.168.1.20" to bytes(192, 168, 1, 20),
            "10.0.0.9" to bytes(10, 0, 0, 9),
            "2001:db8::20" to bytes(0x20, 0x01, 0x0d, 0xb8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x20),
            "fe80::1" to bytes(0xfe, 0x80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1),
        ).mapValues { InetAddress.getByAddress(it.value) }
    private val deviceAddresses =
        listOf(literals.getValue("127.0.0.1"), literals.getValue("192.168.1.20"), literals.getValue("2001:db8::20"))
    private val rules = McpListenerRulesImpl({ literals[it] }, { deviceAddresses })

    private fun specific(ip: String) = ServerConfig(bindingAddress = BindingAddress.SPECIFIC, specificBindAddress = ip)

    @Nested
    @DisplayName("Specific IP")
    inner class SpecificIp {
        @Test
        fun `Localhost and All networks need no address`() {
            assertNull(rules.check(ServerConfig(bindingAddress = BindingAddress.LOCALHOST)).startProblem)
            assertNull(rules.check(ServerConfig(bindingAddress = BindingAddress.NETWORK)).startProblem)
        }

        @Test
        fun `an address of the device, IPv4 or IPv6, is accepted, surrounding spaces ignored`() {
            assertNull(rules.check(specific("192.168.1.20")).specificAddressError)
            assertNull(rules.check(specific("2001:db8::20")).specificAddressError)
            assertNull(rules.check(specific("  192.168.1.20 ")).specificAddressError)
        }

        @Test
        fun `an empty address is refused`() {
            assertEquals("Enter the IP address to bind to", rules.check(specific("  ")).startProblem?.message)
        }

        @Test
        fun `anything but an IP literal is refused`() {
            val error = rules.check(specific("phone.local")).startProblem?.message

            assertEquals("\"phone.local\" is not an IPv4 or IPv6 address", error)
        }

        @Test
        fun `an IPv6 link-local address is refused with the reason`() {
            assertEquals(
                "IPv6 link-local addresses (fe80::/10) cannot be used: binding to one needs an interface name",
                rules.check(specific("fe80::1")).startProblem?.message,
            )
        }

        @Test
        fun `a zone index is refused, numeric or named, on IPv6 or IPv4, even on an address of the device`() {
            // The parser only ever sees the address: it knows no zoned literal
            mapOf("2001:db8::20%3" to "%3", "2001:db8::20%wlan0" to "%wlan0", "192.168.1.20%3" to "%3").forEach {
                assertEquals(
                    "Remove the zone index (${it.value}): this address does not need one",
                    rules.check(specific(it.key)).specificAddressError?.message,
                    it.key,
                )
            }
        }

        @Test
        fun `a link-local address with a zone index is refused as link-local`() {
            listOf("fe80::1%3", "fe80::1%wlan0").forEach {
                assertEquals(
                    "IPv6 link-local addresses (fe80::/10) cannot be used: binding to one needs an interface name",
                    rules.check(specific(it)).specificAddressError?.message,
                    it,
                )
            }
        }

        @Test
        fun `a zone index with no address is not an IP literal`() {
            listOf("%3", "%").forEach {
                assertEquals(
                    "\"$it\" is not an IPv4 or IPv6 address",
                    rules.check(specific(it)).specificAddressError?.message,
                )
            }
        }

        @Test
        fun `an address the device does not have is refused`() {
            assertEquals(
                "10.0.0.9 is not an address of this device",
                rules.check(specific("10.0.0.9")).startProblem?.message,
            )
        }

        @Test
        fun `each problem names its reason and the values its translated text shows`() {
            val expected =
                mapOf(
                    "  " to SettingProblem.Reason.BIND_ADDRESS_EMPTY to emptyList<Any>(),
                    "phone.local" to SettingProblem.Reason.BIND_ADDRESS_NOT_IP to listOf("phone.local"),
                    "fe80::1" to SettingProblem.Reason.BIND_ADDRESS_LINK_LOCAL to emptyList(),
                    "192.168.1.20%3" to SettingProblem.Reason.BIND_ADDRESS_ZONE_INDEX to listOf("%3"),
                    "10.0.0.9" to SettingProblem.Reason.BIND_ADDRESS_NOT_ON_DEVICE to listOf("10.0.0.9"),
                )
            expected.forEach { (input, args) ->
                val problem = rules.check(specific(input.first)).specificAddressError

                assertEquals(input.second, problem?.reason, input.first)
                assertEquals(args, problem?.args, input.first)
                // The screens show the same English as the server
                assertEquals(problem?.message, EnglishStrings.format(problem!!.toUiText()), input.first)
            }
        }
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
