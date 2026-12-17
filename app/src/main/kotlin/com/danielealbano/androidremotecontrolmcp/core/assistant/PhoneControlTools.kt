package com.danielealbano.androidremotecontrolmcp.core.assistant

import android.provider.Settings
import com.danielealbano.androidremotecontrolmcp.core.safety.ActionRisk
import com.danielealbano.androidremotecontrolmcp.core.safety.GateDecision
import com.danielealbano.androidremotecontrolmcp.core.safety.SOURCE_ASSISTANT
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyGateManager
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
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
    ) {
        private val allowedSystemKeys =
            setOf(
                Settings.System.SCREEN_BRIGHTNESS,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_OFF_TIMEOUT,
                Settings.System.ACCELEROMETER_ROTATION,
            )
        private val allowedSecureKeys =
            setOf(
                "low_power",
                "ui_night_mode",
                "animator_duration_scale",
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
            val decision =
                safetyGate.evaluate(
                    title = "Change App Setting",
                    summary = "Set $key = $value",
                    source = SOURCE_ASSISTANT,
                    risk = ActionRisk.WRITE_APP_SETTING,
                )
            if (decision is GateDecision.Denied) return error(decision.reason)
            when (key) {
                "safety_mode" -> {
                    val mode =
                        SafetyMode.entries.firstOrNull { it.name == value.trim().uppercase() }
                            ?: return error("Unsupported safety mode")
                    appSettings.setSafetyMode(mode)
                }

                "pc_endpoint" -> {
                    appSettings.setPcEndpoint(value)
                }

                "essential_key_enabled" -> {
                    appSettings.setEssentialKeyEnabled(value.toBoolean())
                }

                else -> {
                    if (key.startsWith("trigger_map:")) {
                        appSettings.mapTrigger(key.removePrefix("trigger_map:"), value)
                    } else {
                        return error("Unsupported app setting: $key")
                    }
                }
            }
            return buildJsonObject {
                put("ok", true)
                put("key", key)
                put("value", value)
            }.toString()
        }

        private suspend fun handleAndroidSetting(args: JsonObject): String {
            val table = args.string("table") ?: "system"
            val key = args.string("key") ?: return error("Missing key")
            val value = args.string("value") ?: return error("Missing value")
            val valid =
                (table == "system" && key in allowedSystemKeys) ||
                    (table == "secure" && key in allowedSecureKeys)
            if (!valid) return error("Setting $table/$key is not on the safe allowlist.")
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
                    error("Missing permission (grant WRITE_SECURE_SETTINGS via ADB)")
                } else {
                    buildJsonObject {
                        put("ok", true)
                        put("table", table)
                        put("key", key)
                        put("value", value)
                    }.toString()
                }
            }.getOrElse { failure ->
                error("Missing permission (grant WRITE_SECURE_SETTINGS via ADB): ${failure.message}")
            }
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
