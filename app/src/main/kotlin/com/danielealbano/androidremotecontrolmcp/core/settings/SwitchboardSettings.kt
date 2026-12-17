package com.danielealbano.androidremotecontrolmcp.core.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.danielealbano.androidremotecontrolmcp.core.safety.DEFAULT_BLOCKED_PACKAGES
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.triggers.DEFAULT_TRIGGER_SLOTS
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

const val DEFAULT_CLOUD_API_URL: String = "https://api.x.ai/v1/chat/completions"
const val DEFAULT_CLOUD_MODEL: String = "grok-4-fast-non-reasoning"
const val DEFAULT_TARGET_AUTO: String = "auto"
const val DEFAULT_TARGET_PC: String = "pc"
const val DEFAULT_TARGET_CLOUD: String = "cloud"

/** Stored target lane. Anything other than pc or cloud is auto. */
fun normalizeDefaultTarget(raw: String?): String =
    when (raw) {
        DEFAULT_TARGET_PC, DEFAULT_TARGET_CLOUD -> raw
        else -> DEFAULT_TARGET_AUTO
    }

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
    val ignoreWhenLocked: Boolean = true,
    val triggerSlots: Map<String, String> = DEFAULT_TRIGGER_SLOTS,
    val defaultTarget: String = DEFAULT_TARGET_AUTO,
    val promptTemplates: Map<String, String> = emptyMap(),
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
    val ignoreWhenLocked = booleanPreferencesKey("ignore_when_locked")
    val triggerSlots = stringPreferencesKey("trigger_slots_json")
    val defaultTarget = stringPreferencesKey("default_target")
    val promptTemplates = stringPreferencesKey("prompt_templates_json")
}

private val triggerSlotJson = Json { ignoreUnknownKeys = true }
private val triggerSlotSerializer = MapSerializer(String.serializer(), String.serializer())

internal fun encodeTriggerSlots(slots: Map<String, String>): String = triggerSlotJson.encodeToString(triggerSlotSerializer, slots)

internal fun encodeStringMap(values: Map<String, String>): String = encodeTriggerSlots(values)

/**
 * Missing or unreadable JSON returns [fallback].
 * An empty object is a real empty map, including when [fallback] is not empty.
 */
internal fun decodeStringMap(
    raw: String?,
    fallback: Map<String, String>,
): Map<String, String> {
    if (raw.isNullOrBlank()) return fallback
    return runCatching {
        LinkedHashMap(triggerSlotJson.decodeFromString(triggerSlotSerializer, raw))
    }.getOrDefault(fallback)
}

/** Missing or unreadable JSON keeps [DEFAULT_TRIGGER_SLOTS]. An empty object is a real empty map. */
internal fun decodeTriggerSlots(raw: String?): Map<String, String> = decodeStringMap(raw, DEFAULT_TRIGGER_SLOTS)

/** Prompt templates have no defaults. Bad JSON becomes an empty map. */
internal fun decodePromptTemplates(raw: String?): Map<String, String> = decodeStringMap(raw, emptyMap())
