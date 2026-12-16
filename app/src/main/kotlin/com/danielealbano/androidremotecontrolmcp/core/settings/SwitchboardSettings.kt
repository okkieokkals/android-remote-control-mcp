package com.danielealbano.androidremotecontrolmcp.core.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.danielealbano.androidremotecontrolmcp.core.triggers.DEFAULT_TRIGGER_SLOTS
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Operating mode for state-changing tool calls.
 *
 * Stored as the enum name (`READ_ONLY`, `ASK_FIRST`, `FULL_AUTO`). [next] is the order the
 * safety-mode shortcut and Quick Settings tile cycle through.
 */
enum class SafetyMode {
    READ_ONLY,
    ASK_FIRST,
    FULL_AUTO,
    ;

    fun next(): SafetyMode =
        when (this) {
            READ_ONLY -> ASK_FIRST
            ASK_FIRST -> FULL_AUTO
            FULL_AUTO -> READ_ONLY
        }

    companion object {
        fun fromStored(raw: String?): SafetyMode = entries.firstOrNull { it.name == raw } ?: ASK_FIRST
    }
}

/** Packages the gate blocks while they are in the foreground. Settings is intentionally absent. */
val DEFAULT_BLOCKED_PACKAGES: Set<String> =
    setOf(
        "com.google.android.apps.authenticator2",
        "com.x8bit.bitwarden",
        "com.ing.mobile",
        "nl.rabomobiel",
        "com.abnamro.nl.mobile.payments",
        "com.bunq.android",
        "com.paypal.android.p2pmobile",
    )

const val DEFAULT_CLOUD_API_URL: String = "https://api.x.ai/v1/chat/completions"
const val DEFAULT_CLOUD_MODEL: String = "grok-4-fast-non-reasoning"

/** Snapshot of every key in the `switchboard_settings` DataStore. */
data class SwitchboardSettings(
    val safetyMode: SafetyMode = SafetyMode.ASK_FIRST,
    val blockedPackages: Set<String> = DEFAULT_BLOCKED_PACKAGES,
    val pcEndpointUrl: String = "",
    val pcBearerToken: String = "",
    val cloudApiUrl: String = DEFAULT_CLOUD_API_URL,
    val cloudApiKey: String = "",
    val cloudModel: String = DEFAULT_CLOUD_MODEL,
    val essentialKeyEnabled: Boolean = false,
    val triggerSlots: Map<String, String> = DEFAULT_TRIGGER_SLOTS,
)

internal object SwitchboardPreferenceKeys {
    val safetyMode = stringPreferencesKey("safety_mode")
    val blockedPackages = stringSetPreferencesKey("blocked_packages")
    val pcEndpointUrl = stringPreferencesKey("pc_endpoint_url")
    val pcBearerToken = stringPreferencesKey("pc_bearer_token")
    val cloudApiUrl = stringPreferencesKey("cloud_api_url")
    val cloudApiKey = stringPreferencesKey("cloud_api_key")
    val cloudModel = stringPreferencesKey("cloud_model")
    val essentialKeyEnabled = booleanPreferencesKey("essential_key_enabled")
    val triggerSlots = stringPreferencesKey("trigger_slots_json")
}

private val triggerSlotJson = Json { ignoreUnknownKeys = true }
private val triggerSlotSerializer = MapSerializer(String.serializer(), String.serializer())

internal fun encodeTriggerSlots(slots: Map<String, String>): String =
    triggerSlotJson.encodeToString(triggerSlotSerializer, slots)

/** Missing or unreadable JSON keeps [DEFAULT_TRIGGER_SLOTS]. An empty object is a real empty map. */
internal fun decodeTriggerSlots(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return DEFAULT_TRIGGER_SLOTS
    return runCatching {
        LinkedHashMap(triggerSlotJson.decodeFromString(triggerSlotSerializer, raw))
    }.getOrDefault(DEFAULT_TRIGGER_SLOTS)
}
