package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ContactAccount
import com.danielealbano.androidremotecontrolmcp.data.model.ContactDetail
import com.danielealbano.androidremotecontrolmcp.data.model.ContactEntry
import com.danielealbano.androidremotecontrolmcp.data.model.ContactEntryKind
import com.danielealbano.androidremotecontrolmcp.data.model.ContactGroupRef
import com.danielealbano.androidremotecontrolmcp.data.model.ContactPart
import com.danielealbano.androidremotecontrolmcp.data.model.PrivacyModeConfig
import com.danielealbano.androidremotecontrolmcp.data.model.RedactionMode
import com.danielealbano.androidremotecontrolmcp.integration.McpIntegrationTestHelper
import com.danielealbano.androidremotecontrolmcp.integration.MockDependencies
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PiiCategory
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyModeStatus
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyToolGate
import io.mockk.coVerify
import io.mockk.spyk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.Locale

private const val PHONE = "+1 650-253-0000"
private const val EMAIL = "ann@example.com"

@DisplayName("ContactToolJson")
class ContactToolJsonTest {
    private lateinit var originalLocale: Locale
    private val deps: MockDependencies = McpIntegrationTestHelper.createMockDependencies()

    // Deterministic-only: the model-backed categories are off, so no model is needed
    private val deterministic =
        PrivacyModeConfig(
            enabled = true,
            disabledCategories = setOf(PiiCategory.NAMES, PiiCategory.ADDRESSES, PiiCategory.NATIONAL_IDS),
        )

    @BeforeEach
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        McpIntegrationTestHelper.mockAndroidLog()
    }

    @AfterEach
    fun tearDown() {
        Locale.setDefault(originalLocale)
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    private fun entry(
        kind: ContactEntryKind,
        id: Long,
        vararg fields: Pair<String, String?>,
    ) = ContactEntry(kind, id, mapOf(*fields))

    /** A contact with only structured values: a name, a phone, an address, a nickname and a relation. */
    private fun structuredOnly(
        source: Int = 40,
        displayName: String = "Ann Lee",
    ) = contact(source, displayName).let { full ->
        val part = full.parts.single()
        val structured =
            setOf(
                ContactEntryKind.NAME,
                ContactEntryKind.PHONE,
                ContactEntryKind.ADDRESS,
                ContactEntryKind.NICKNAME,
                ContactEntryKind.RELATION,
            )
        val entries = part.entries.filter { it.kind in structured }
        full.copy(parts = listOf(part.copy(entries = entries, groups = emptyList())))
    }

    private fun contact(
        source: Int = 40,
        displayName: String = "Ann Lee",
    ) = ContactDetail(
        contactId = 7,
        displayName = displayName,
        displayNameSource = source,
        starred = false,
        parts =
            listOf(
                ContactPart(
                    rawContactId = 1,
                    accountId = "a1b2c3d4",
                    writable = true,
                    entries =
                        listOf(
                            entry(ContactEntryKind.NAME, 1, "display" to "Ann Lee", "given" to "Ann"),
                            entry(
                                ContactEntryKind.PHONE,
                                2,
                                "number" to PHONE,
                                "normalized" to "+16502530000",
                                "type" to "mobile",
                            ),
                            entry(ContactEntryKind.EMAIL, 3, "address" to EMAIL, "type" to "custom", "label" to "work"),
                            entry(ContactEntryKind.ADDRESS, 4, "formatted" to "1 Main St", "city" to "Springfield"),
                            entry(ContactEntryKind.ORGANIZATION, 5, "company" to "Acme"),
                            entry(ContactEntryKind.EVENT, 6, "date" to "--05-17", "type" to "birthday"),
                            entry(ContactEntryKind.IM, 8, "handle" to EMAIL, "protocol" to "Signal"),
                            entry(ContactEntryKind.IM, 9, "handle" to "annlee", "protocol" to "Signal"),
                            entry(ContactEntryKind.NOTE, 10, "text" to "met at the conference"),
                            entry(ContactEntryKind.NICKNAME, 11, "name" to "Annie"),
                            entry(ContactEntryKind.RELATION, 12, "name" to "Bo Lee", "type" to "spouse"),
                        ),
                    groups = listOf(ContactGroupRef(5, "Friends")),
                ),
            ),
        photo = null,
    )

    private fun JsonObject.part() = getValue("parts").jsonArray[0].jsonObject

    private fun JsonObject.string(
        key: String,
        index: Int = 0,
        field: String,
    ) = getValue(key)
        .jsonArray[index]
        .jsonObject
        .getValue(field)
        .jsonPrimitive.content

    private fun JsonObject.text(field: String): String = getValue(field).jsonPrimitive.content

    /** Display names pass through: the gate no longer classifies them by source. */
    private suspend fun assertDisplayNameBySource(gate: PrivacyToolGate) {
        val byEmail = ContactToolJson.contact(contact(source = 10, displayName = EMAIL), gate, true)
        assertEquals(EMAIL, byEmail.text("display_name"))
        val byPhone = ContactToolJson.contact(contact(source = 20, displayName = PHONE), gate, true)
        assertEquals(PHONE, byPhone.text("display_name"))
        val byOrganization = ContactToolJson.contact(contact(source = 30, displayName = "Acme"), gate, true)
        assertEquals("Acme", byOrganization.text("display_name"))
    }

    /** Account names pass through. */
    private suspend fun assertAccountNameByDetector(gate: PrivacyToolGate) {
        val json =
            ContactToolJson.accounts(
                listOf(EMAIL, PHONE, "Work Profile").map { ContactAccount("id", "t", it, false, true) },
                gate,
                true,
            )
        val accounts = json.getValue("accounts").jsonArray.map { it.jsonObject.text("account_name") }
        assertEquals(listOf(EMAIL, PHONE, "Work Profile"), accounts)
    }

    @Test
    fun `privacy per the R7 table`() =
        runTest {
            val gate = spyk(deps.privacyToolGate)
            McpIntegrationTestHelper.setPrivacy(deps, deterministic, PrivacyModeStatus.ReadyDeterministicOnly)

            val json = ContactToolJson.contact(contact(), gate, true)
            val part = json.part()

            // One structured batch and one free-text batch for the whole result
            coVerify(exactly = 1) { gate.fields(any()) }
            coVerify(exactly = 1) { gate.texts(any()) }
            assertEquals(PHONE, part.string("phones", field = "number"))
            assertEquals("+16502530000", part.string("phones", field = "normalized"))
            assertEquals("mobile", part.string("phones", field = "type"))
            assertEquals(EMAIL, part.string("emails", field = "address"))
            assertEquals("work", part.string("emails", field = "label"))
            assertEquals("Ann", part.getValue("name").jsonObject.text("given"))
            assertEquals("Springfield", part.string("addresses", field = "city"))
            assertEquals("--05-17", part.string("events", field = "date"))
            assertEquals(EMAIL, part.string("ims", field = "handle"))
            assertEquals("annlee", part.string("ims", 1, "handle"))
            val note = part.getValue("note").jsonObject
            assertEquals("met at the conference", note.text("text"))
            assertEquals("Friends", part.string("groups", field = "title"))

            assertDisplayNameBySource(gate)
            assertAccountNameByDetector(gate)

            McpIntegrationTestHelper.setPrivacy(
                deps,
                deterministic.copy(disabledCategories = deterministic.disabledCategories + PiiCategory.PHONE_NUMBERS),
                PrivacyModeStatus.ReadyDeterministicOnly,
            )
            val unchanged = ContactToolJson.contact(contact(), gate, true).part()
            assertEquals(PHONE, unchanged.string("phones", field = "number"))
            McpIntegrationTestHelper.setPrivacy(
                deps,
                deterministic.copy(redactionMode = RedactionMode.REDACT),
                PrivacyModeStatus.ReadyDeterministicOnly,
            )
            val redacted = ContactToolJson.contact(contact(), gate, true).part()
            assertEquals(EMAIL, redacted.string("emails", field = "address"))

            assertWithoutModel(gate)
        }

    @Test
    fun `Privacy Mode off returns every value as read without the gate`() =
        runTest {
            val gate = spyk(deps.privacyToolGate)
            McpIntegrationTestHelper.setPrivacy(deps, PrivacyModeConfig(), PrivacyModeStatus.Unavailable("none"))

            val json = ContactToolJson.contact(contact(source = 30, displayName = "Acme"), gate, false)
            val part = json.part()
            assertEquals("Acme", json.text("display_name"))
            assertEquals(PHONE, part.string("phones", field = "number"))
            assertEquals(EMAIL, part.string("ims", field = "handle"))
            assertEquals("met at the conference", part.getValue("note").jsonObject.text("text"))
            assertEquals("Friends", part.string("groups", field = "title"))
            val accounts = ContactToolJson.accounts(listOf(ContactAccount("id", "t", EMAIL, false, true)), gate, false)
            val accountNames = accounts.getValue("accounts").jsonArray.map { it.jsonObject.text("account_name") }
            assertEquals(listOf(EMAIL), accountNames)

            coVerify(exactly = 0) { gate.fields(any()) }
            coVerify(exactly = 0) { gate.texts(any()) }
        }

    /** With the model gone, structured values and free text both pass through. */
    private suspend fun assertWithoutModel(gate: PrivacyToolGate) {
        McpIntegrationTestHelper.setPrivacy(
            deps,
            PrivacyModeConfig(enabled = true),
            PrivacyModeStatus.Unavailable("none"),
        )
        val json = ContactToolJson.contact(structuredOnly(), gate, true)
        val part = json.part()
        assertEquals("Ann Lee", json.text("display_name"))
        assertEquals("Ann", part.getValue("name").jsonObject.text("given"))
        assertEquals("Annie", part.string("nicknames", field = "name"))
        assertEquals("Bo Lee", part.string("relations", field = "name"))
        assertEquals(PHONE, part.string("phones", field = "number"))
        assertEquals("1 Main St", part.string("addresses", field = "formatted"))
        assertEquals("Springfield", part.string("addresses", field = "city"))
        val organization = ContactToolJson.contact(structuredOnly(source = 30, displayName = "Acme"), gate, true)
        assertEquals("Acme", organization.text("display_name"))
        val full = ContactToolJson.contact(contact(), gate, true)
        assertEquals("met at the conference", full.part().getValue("note").jsonObject.text("text"))
    }
}
