package com.danielealbano.androidremotecontrolmcp.core.assistant

import android.provider.Settings
import com.danielealbano.androidremotecontrolmcp.core.safety.ActionRisk
import com.danielealbano.androidremotecontrolmcp.core.safety.GateDecision
import com.danielealbano.androidremotecontrolmcp.core.safety.SOURCE_ASSISTANT
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyGateManager
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerEffects
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

private const val MAX_LOG_TOKEN_CHARS: Int = 64

/**
 * Level 1 DataStore settings and Level 2 Settings.System / Settings.Secure.
 * Level 3 / Shizuku is out of scope. Every write is classified and passed through [SafetyGateManager].
 */
@Singleton
class PhoneControlTools
    @Inject
    constructor(
        private val appSettings: AppSettingsStore,
        private val safetyGate: SafetyGateManager,
        private val androidSettings: AndroidSettingWriter,
        private val activityLog: ActivityLog,
        private val effects: TriggerEffects,
    ) {
        private val allowedSystemKeys =
            setOf(
                Settings.System.SCREEN_BRIGHTNESS,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_OFF_TIMEOUT,
                Settings.System.ACCELEROMETER_ROTATION,
            )
        private val globalKeys =
            setOf(
                "low_power",
                "animator_duration_scale",
            )
        private val allowedSecureKeys =
            setOf(
                "ui_night_mode",
                "location_mode",
            )

        suspend fun executeTool(
            name: String,
            args: JsonObject,
        ): String {
            val result =
                when (name) {
                    "set_app_setting" -> handleAppSetting(args)
                    "set_android_setting" -> handleAndroidSetting(args)
                    else -> error("Unknown local control tool: $name")
                }
            logTool(name, args, result)
            return result
        }

        private suspend fun handleAppSetting(args: JsonObject): String {
            val key = args.string("key") ?: return error("Missing key")
            val value = args.string("value") ?: return error("Missing value")
            val prepared = prepareAppSetting(key, value) ?: return error(appSettingError(key, value))
            val decision =
                safetyGate.evaluate(
                    title = "Change App Setting",
                    summary = prepared.summary,
                    source = SOURCE_ASSISTANT,
                    risk = prepared.risk,
                )
            if (decision is GateDecision.Denied) return error(decision.reason)
            prepared.apply()
            if (key == "safety_mode") effects.refreshSafetyTile()
            return buildJsonObject {
                put("ok", true)
                put("key", key)
                put("value", value)
            }.toString()
        }

        private suspend fun prepareAppSetting(
            key: String,
            value: String,
        ): PreparedAppWrite? {
            if (value.length > MAX_SETTING_VALUE_CHARS || value.any { it.isISOControl() }) return null
            return when (key) {
                "safety_mode" -> {
                    val mode = parseSafetyMode(value) ?: return null
                    val risk =
                        if (mode.ordinal > appSettings.currentSafetyMode().ordinal) {
                            ActionRisk.WRITE_DEVICE_OR_UI
                        } else {
                            ActionRisk.WRITE_APP_SETTING
                        }
                    PreparedAppWrite(risk, "Set safety_mode = ${mode.name}") {
                        appSettings.setSafetyMode(mode)
                    }
                }

                "pc_endpoint", "pc_endpoint_url" -> {
                    val url = httpUrl(value) ?: return null
                    PreparedAppWrite(ActionRisk.WRITE_DEVICE_OR_UI, "Set pc_endpoint_url = ${publicUrl(url)}") {
                        appSettings.setPcEndpoint(url)
                    }
                }

                "cloud_api_url" -> {
                    val url = httpUrl(value) ?: return null
                    PreparedAppWrite(ActionRisk.WRITE_DEVICE_OR_UI, "Set cloud_api_url = ${publicUrl(url)}") {
                        appSettings.setCloudApiUrl(url)
                    }
                }

                "pc_bearer_token" ->
                    PreparedAppWrite(ActionRisk.WRITE_DEVICE_OR_UI, "Set pc_bearer_token") {
                        appSettings.setPcBearerToken(value)
                    }

                "cloud_api_key" ->
                    PreparedAppWrite(ActionRisk.WRITE_DEVICE_OR_UI, "Set cloud_api_key") {
                        appSettings.setCloudApiKey(value)
                    }

                "essential_key_enabled" -> {
                    val enabled = parseBoolean(value) ?: return null
                    PreparedAppWrite(ActionRisk.WRITE_APP_SETTING, "Set essential_key_enabled = $enabled") {
                        appSettings.setEssentialKeyEnabled(enabled)
                    }
                }

                else -> {
                    if (!key.startsWith("trigger_map:")) return null
                    val slot = key.removePrefix("trigger_map:")
                    if (!slot.matches(SLOT_NAME) || !value.matches(ACTION_ID)) return null
                    PreparedAppWrite(ActionRisk.WRITE_APP_SETTING, "Set trigger_map:$slot = $value") {
                        appSettings.mapTrigger(slot, value)
                    }
                }
            }
        }

        private suspend fun handleAndroidSetting(args: JsonObject): String {
            val requested = args.string("table") ?: "system"
            val key = args.string("key") ?: return error("Missing key")
            val value = args.string("value") ?: return error("Missing value")
            if (!key.matches(SETTING_KEY) || !value.matches(SETTING_VALUE)) return error("Invalid key or value")
            val table = writeTable(requested, key) ?: return error("Setting $requested/$key is not on the safe allowlist.")
            val decision =
                safetyGate.evaluate(
                    title = "Change Phone Setting",
                    summary = "Set Android $table.$key = $value",
                    source = SOURCE_ASSISTANT,
                    risk = ActionRisk.WRITE_DEVICE_OR_UI,
                )
            if (decision is GateDecision.Denied) return error(decision.reason)
            return runCatching {
                val ok = androidSettings.put(table, key, value)
                if (!ok) {
                    error(if (table == "system") WRITE_SETTINGS_DENIED else writeSecureSettingsError())
                } else {
                    buildJsonObject {
                        put("ok", true)
                        put("table", table)
                        put("key", key)
                        put("value", value)
                    }.toString()
                }
            }.getOrElse { failure ->
                val message = failure.message.orEmpty()
                if (message.contains("WRITE_SETTINGS") || message.contains("WRITE_SECURE_SETTINGS")) {
                    error(message)
                } else if (table == "system") {
                    error("$WRITE_SETTINGS_DENIED: $message")
                } else {
                    error(writeSecureSettingsError(message))
                }
            }
        }

        private fun writeTable(
            table: String,
            key: String,
        ): String? =
            when {
                table == "system" && key in allowedSystemKeys -> "system"
                key in globalKeys && table in GLOBAL_TABLES -> "global"
                key in allowedSecureKeys && table in GLOBAL_TABLES -> "secure"
                else -> null
            }

        private fun logTool(
            name: String,
            args: JsonObject,
            result: String,
        ) {
            val key = args.string("key")?.let(::safeLogToken).orEmpty()
            val table = args.string("table")?.let(::safeLogToken).orEmpty()
            val detail =
                listOfNotNull(
                    table.takeIf { it.isNotEmpty() }?.let { "table=$it" },
                    key.takeIf { it.isNotEmpty() }?.let { "key=$it" },
                ).joinToString(" ")
            val ok = result.contains("\"ok\":true")
            val suffix = if (detail.isEmpty()) "" else " $detail"
            activityLog.append(
                ActivityLog.KIND_TOOL,
                "tool=$name$suffix result=${if (ok) "ok" else "error"}",
            )
        }
    }

private const val MAX_SETTING_VALUE_CHARS: Int = 2_048

private val SETTING_KEY = Regex("[A-Za-z0-9_.:-]{1,64}")
private val SETTING_VALUE = Regex("[^\\p{Cntrl}]{1,64}")
private val SLOT_NAME = Regex("[A-Za-z0-9_:-]{1,64}")
private val ACTION_ID = Regex("[A-Za-z0-9_:-]{1,64}")
private val GLOBAL_TABLES = setOf("secure", "global")

private class PreparedAppWrite(
    val risk: ActionRisk,
    val summary: String,
    val apply: suspend () -> Unit,
)

private fun appSettingError(
    key: String,
    value: String,
): String =
    when (key) {
        "safety_mode" -> "Unsupported safety mode"
        "pc_endpoint", "pc_endpoint_url", "cloud_api_url" -> "URL must be http or https"
        "essential_key_enabled" -> "Value must be true or false"
        else ->
            if (key.startsWith("trigger_map:")) {
                "Invalid trigger slot or action"
            } else if (value.any { it.isISOControl() }) {
                "Invalid value"
            } else {
                "Unsupported app setting: $key"
            }
    }

private fun parseSafetyMode(value: String): SafetyMode? =
    SafetyMode.entries.firstOrNull { it.name == value.trim().uppercase() }

private fun parseBoolean(value: String): Boolean? =
    when (value.trim().lowercase()) {
        "true" -> true
        "false" -> false
        else -> null
    }

private fun httpUrl(value: String): String? {
    val trimmed = value.trim()
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (uri.scheme != "http" && uri.scheme != "https") return null
    if (uri.host.isNullOrBlank()) return null
    return trimmed
}

private fun publicUrl(value: String): String {
    val uri = runCatching { URI(value) }.getOrNull() ?: return value
    return runCatching {
        URI(uri.scheme, null, uri.host, uri.port, uri.path, null, null).toString()
    }.getOrDefault(value)
}

private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

private fun error(message: String): String =
    buildJsonObject {
        put("error", message)
    }.toString()

/** Drops characters that are not a setting name, then caps the length. Values are not logged. */
internal fun safeLogToken(raw: String): String =
    raw
        .take(MAX_LOG_TOKEN_CHARS)
        .replace(Regex("[^A-Za-z0-9_.:-]"), "_")
