# Switchboard — full spec (Wubbo, 16 Dec 2026, verbatim)

Start by forking **`danielealbano/android-remote-control-mcp`** (`foss` build flavor) and treating it like a **switchboard**: keep its proven background server and screen-reading engine, strip out the heavy cloud-tunnel and privacy-model baggage, and bolt on one clean **Action Registry** that *both* your current flow/key shortcuts and the Nothing Phone (3) Essential Key can fire later.

---

## 1. Architecture & Stack

### What to Use (No Extra Bloat)

| Layer | Technology / Component | Why This Choice |
| --- | --- | --- |
| **Base Codebase** | Fork of `android-remote-control-mcp` (`foss` flavor) | Already solves background foreground-service survival, Ktor Streamable HTTP `/mcp`, Accessibility screenshots (`takeScreenshot()`), and compact UI trees. |
| **HTTP Client (Outbound)** | **Ktor Client** (`ktor-client-okhttp` + `kotlinx.serialization`) | Already matches Ktor Server in the repo; lightweight, coroutine-native, handles both local PC pushes and direct xAI/OpenAI-compatible API calls. |
| **Settings Storage** | **Jetpack DataStore (Preferences)** | Reactive (`Flow`), safe for multi-service access (UI + Accessibility + Ktor server), and easy for your on-phone assistant to update live. |
| **Shortcuts / Flow Triggers** | **Exported `ShortcutTriggerActivity` + Android App Shortcuts (`ShortcutManager`)** | Lets Automate flows, KeyMapper, floating shortcut buttons, and Quick Settings tiles launch any mapped action by ID with zero extra permissions. |
| **Hardware Key (Phase 4)** | `McpAccessibilityService.onKeyEvent()` watching `scanCode=250` (`keyCode=0`) | Plugs into the exact same Action Registry as your flow shortcuts—turning it on later is just flipping a toggle. |
| **UI Layer** | **Jetpack Compose (Material 3, dark-first)** | Inspired by AgentsRoom: 3 clean tabs (**Control**, **Approvals / Feed**, **Mappings & Settings**) plus a compact floating Assistant sheet. |
| **Remote Expansion (Later)** | **Tailscale** or **Cloudflare Tunnel** on your PC/VM | Zero app changes needed—just swap or add a target URL in DataStore. |

### How Everything Connects (4 Clean Layers)

1. **Triggers (Inputs):** Every way you start something—a flow/key shortcut Intent, a Quick Settings tile, the in-app Assistant button, the Android Share Sheet, or later the Essential Key—resolves to a single **Action ID** (for example, `push_screen_to_pc` or `open_control_assistant`).
2. **Safety Gate (`SafetyGateManager`):** Every inbound MCP tool call *and* every local assistant tool call passes through one gate. It checks the blocked-app list first, then enforces your 3-state mode (**Read-Only / Ask First / Full Auto**). In **Ask First** mode, it pauses the call until you tap **Allow** or **Deny** on a notification or in-app card.
3. **Dual-Lane Dispatcher (`DualLaneDispatcher`):** When an outbound trigger fires, it pings your PC/gateway endpoint with a short 350 ms timeout. If your PC answers, the bundle (screenshot + compact screen text + active app + prompt) goes there; if not, it falls back directly to the xAI/Grok API (or any OpenAI-compatible endpoint).
4. **Executors (Outputs):**
* **Inbound MCP Tools:** Existing upstream tools (`NodeActionTools`, `TouchActionTools`, screen/notification/file tools), with optional packs (`ShellTools`, `CalendarTools`, `LocationTools`) parked disabled until you want them.
* **Local Phone Control Tools:** A small toolset the on-phone assistant can call to change your app's DataStore settings (Level 1), Android `Settings.System` / `Settings.Secure` via `WRITE_SECURE_SETTINGS` (Level 2), and Shizuku later (Level 3).

---

## 2. Phased Build Plan

Build in **five vertical slices**. Each phase leaves you with a working, installable APK over USB—so a smaller coding agent never gets lost in a giant refactor.

| Phase | Goal | Keep / Add / Strip | Done Check (ADB / Test) |
| --- | --- | --- | --- |
| **Phase 0: Lean Fork** | Fork repo, strip bloat, verify clean `foss` build | Delete `vendor/cloudflared`, `vendor/ngrok-java`, `privacy/`, `mcp/oauth/`, `services/tunnel/`, `compose-test-app/`, and `e2e-tests/`. Keep `McpAccessibilityService`, `McpServerService`, `EventChannelService`, `AdbServiceTrampolineActivity`, and `AdbConfigReceiver`. | `./gradlew assembleFossDebug` passes; `adb install` + `/mcp` responds with Bearer token on home Wi-Fi. |
| **Phase 1: Safety Gate + Action Registry** | Add the 3-state safety switch & mappable Flow/Shortcut triggers | Add `SafetyGateManager`, `ActionRegistry`, `ShortcutTriggerActivity`, and a Quick Settings tile for the safety mode. Wrap existing MCP tool dispatch in `SafetyGateManager`. | Triggering `adb shell am start -a com.yourpkg.RUN_ACTION --es action_id cycle_safety_mode` switches modes; mutating MCP calls pause in **Ask First** and resume when tapped. |
| **Phase 2: Push Bundler + Dual-Lane Router** | Make the app **push-first** over Wi-Fi with cloud fallback | Add `ContextBundler` (grabs screenshot + compact UI tree + foreground package + clipboard) and `DualLaneDispatcher` (PC probe → direct xAI/Grok fallback with schema sanitizer). Wire Android Share Sheet to it. | Firing `push_screen_to_pc` from a flow shortcut delivers JSON + base64 screenshot to a local test webhook on your PC, and falls back to cloud API when the webhook is stopped. |
| **Phase 3: AgentsRoom UI + Control Assistant** | Add the companion UI & on-phone assistant that edits settings | Build the 3-tab Compose UI (live status + **Allow/Deny** approval cards + trigger-mapping editor) and the floating Assistant overlay backed by `PhoneControlTools` (Level 1 + Level 2 `WRITE_SECURE_SETTINGS`). | Saying/typing *"Switch to Read-Only and lower brightness to 25%"* opens one approval card, applies both settings on tap, and persists across restarts. |
| **Phase 4: Essential Key + Expansion Slots** | Enable hardware key gestures & optional deep access | Flip on `EssentialKeyGestureDetector` (`scanCode=250`) inside `McpAccessibilityService`, disable Nothing's stock handlers over ADB, and optionally unpark `ShellTools` (Shizuku) or point URLs at Tailscale. | Single/double/triple/long presses fire distinct mapped actions; screen-lock guard works. |

NOTE (Kodie): in this fork `com.yourpkg` = `io.github.okkieokkals.switchboard`, so the intent action is `io.github.okkieokkals.switchboard.RUN_ACTION`.

---

## 3. Ready-Made Code for the 4 Hardest Parts

Smaller coding agents usually struggle with **coroutine suspension for approvals**, **multi-tap hardware key timing**, **fast LAN-to-cloud fallback with xAI schema quirks**, and **safe local settings execution**. Hand these four Kotlin files straight to your agent as canonical implementations.

### A. `SafetyGateManager.kt` — 3-State Toggle, Sensitive-App Shield & Suspending Approval Queue

This lets any incoming MCP request or local assistant tool call pause cleanly until you tap **Allow** or **Deny**—either from a notification button or an in-app AgentsRoom-style card—without blocking Android's UI thread.

```kotlin
package com.yourpkg.core.safety

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class SafetyMode { READ_ONLY, ASK_FIRST, FULL_AUTO }
enum class ActionRisk { READ, WRITE_APP_SETTING, WRITE_DEVICE_OR_UI, ELEVATED_SHELL }

data class PendingApproval(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val summary: String,
    val source: String, // "PC_MCP" or "LOCAL_ASSISTANT"
    val risk: ActionRisk,
    val createdAtMs: Long = System.currentTimeMillis()
)

sealed interface GateDecision {
    data object Allowed : GateDecision
    data class Denied(val reason: String) : GateDecision
}

class SafetyGateManager(
    private val getSafetyMode: () -> SafetyMode,
    private val getBlockedPackages: () -> Set<String>,
    private val getForegroundPackage: () -> String?,
    private val onNotifyApprovalNeeded: (PendingApproval) -> Unit
) {
    private val pendingDeferreds = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val _pendingQueue = MutableStateFlow<List<PendingApproval>>(emptyList())
    val pendingQueue: StateFlow<List<PendingApproval>> = _pendingQueue.asStateFlow()

    suspend fun evaluate(
        title: String,
        summary: String,
        source: String,
        risk: ActionRisk,
        timeoutMs: Long = 45_000L
    ): GateDecision {
        // 1. Hard block sensitive apps (banking, password managers) for UI/screen actions
        val currentApp = getForegroundPackage()
        if (currentApp != null && currentApp in getBlockedPackages() && risk != ActionRisk.WRITE_APP_SETTING) {
            return GateDecision.Denied("Blocked while sensitive app ($currentApp) is in foreground.")
        }

        // 2. Enforce 3-state mode
        return when (getSafetyMode()) {
            SafetyMode.READ_ONLY -> {
                if (risk == ActionRisk.READ || risk == ActionRisk.WRITE_APP_SETTING) {
                    GateDecision.Allowed
                } else {
                    GateDecision.Denied("Blocked by READ_ONLY safety mode.")
                }
            }
            SafetyMode.FULL_AUTO -> {
                // Even in FULL_AUTO, keep elevated shell gated unless explicitly bypassed later
                if (risk == ActionRisk.ELEVATED_SHELL) {
                    requestUserApproval(title, summary, source, risk, timeoutMs)
                } else {
                    GateDecision.Allowed
                }
            }
            SafetyMode.ASK_FIRST -> {
                if (risk == ActionRisk.READ) {
                    GateDecision.Allowed
                } else {
                    requestUserApproval(title, summary, source, risk, timeoutMs)
                }
            }
        }
    }

    private suspend fun requestUserApproval(
        title: String,
        summary: String,
        source: String,
        risk: ActionRisk,
        timeoutMs: Long
    ): GateDecision {
        val request = PendingApproval(title = title, summary = summary, source = source, risk = risk)
        val deferred = CompletableDeferred<Boolean>()
        pendingDeferreds[request.id] = deferred
        _pendingQueue.value = _pendingQueue.value + request
        onNotifyApprovalNeeded(request)

        val approved = try {
            withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
        } finally {
            pendingDeferreds.remove(request.id)
            _pendingQueue.value = _pendingQueue.value.filterNot { it.id == request.id }
        }

        return if (approved) GateDecision.Allowed else GateDecision.Denied("Denied or timed out by user.")
    }

    /** Called by the Compose Approval Card OR Notification Allow/Deny BroadcastReceiver */
    fun resolve(approvalId: String, allow: Boolean) {
        pendingDeferreds.remove(approvalId)?.complete(allow)
        _pendingQueue.value = _pendingQueue.value.filterNot { it.id == approvalId }
    }
}
```

---

### B. `TriggerSystem.kt` — Flow/Shortcut Action Router + Dormant Essential Key State Machine

This decouples **what triggered it** from **what runs**. On Day 1, your flow/key shortcuts launch `ShortcutTriggerActivity` with an `action_id` (and optional custom prompt). When you turn on the Essential Key later, `EssentialKeyGestureDetector` feeds the exact same `ActionDispatcher`.

```kotlin
package com.yourpkg.core.triggers

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import kotlinx.coroutines.*

enum class BuiltInAction(val id: String) {
    PUSH_SCREEN_TO_PC("push_screen_to_pc"),
    PUSH_CLIPBOARD_TO_PC("push_clipboard_to_pc"),
    OPEN_CONTROL_ASSISTANT("open_control_assistant"),
    CYCLE_SAFETY_MODE("cycle_safety_mode"),
    CUSTOM_PROMPT_PUSH("custom_prompt_push");

    companion object {
        fun fromId(id: String?): BuiltInAction? = entries.firstOrNull { it.id == id }
    }
}

enum class KeyGesture { SINGLE, DOUBLE, TRIPLE, LONG_PRESS }

interface ActionDispatcher {
    fun dispatch(actionId: String, extraPrompt: String? = null, targetOverride: String? = null)
}

/**
 * Transparent entry point for Automate flows, KeyMapper, floating shortcuts, or Quick Settings.
 * Example ADB / Flow launch:
 *   am start -a com.yourpkg.RUN_ACTION --es action_id push_screen_to_pc --es prompt "Summarize this"
 * Declare in AndroidManifest with android:theme="@android:style/Theme.Translucent.NoTitleBar"
 */
class ShortcutTriggerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val actionId = intent?.getStringExtra("action_id")
            ?: intent?.data?.getQueryParameter("action")
        val prompt = intent?.getStringExtra("prompt")
        val target = intent?.getStringExtra("target") // optional: "pc" or "cloud"

        if (!actionId.isNullOrBlank()) {
            // Wire to your singleton/Hilt ActionDispatcher implementation
            TriggerBridge.dispatcher?.dispatch(actionId, prompt, target)
        }
        finish()
    }
}

object TriggerBridge {
    @Volatile var dispatcher: ActionDispatcher? = null
}

/**
 * Drop inside McpAccessibilityService.onKeyEvent(event).
 * Stays completely dormant while isEnabled() == false.
 * Nothing Phone (3) Essential Key sends keyCode == 0 and scanCode == 250.
 */
class EssentialKeyGestureDetector(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isEnabled: () -> Boolean,
    private val ignoreWhenLocked: () -> Boolean,
    private val onGesture: (KeyGesture) -> Unit,
    private val targetScanCode: Int = 250,
    private val multiTapWindowMs: Long = 320L,
    private val longPressThresholdMs: Long = 550L
) {
    private var tapCount = 0
    private var isKeyDown = false
    private var longPressFired = false
    private var longPressJob: Job? = null
    private var multiTapJob: Job? = null

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (!isEnabled()) return false
        if (event.keyCode != KeyEvent.KEYCODE_UNKNOWN || event.scanCode != targetScanCode) {
            return false
        }
        if (ignoreWhenLocked() && isDeviceLocked()) return false

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (isKeyDown) return true // Ignore hardware key-repeat spam
                isKeyDown = true
                longPressFired = false
                multiTapJob?.cancel()

                longPressJob?.cancel()
                longPressJob = scope.launch {
                    delay(longPressThresholdMs)
                    if (isKeyDown) {
                        longPressFired = true
                        tapCount = 0
                        onGesture(KeyGesture.LONG_PRESS)
                    }
                }
                return true
            }
            KeyEvent.ACTION_UP -> {
                isKeyDown = false
                longPressJob?.cancel()
                if (longPressFired) return true

                tapCount++
                if (tapCount >= 3) {
                    multiTapJob?.cancel()
                    tapCount = 0
                    onGesture(KeyGesture.TRIPLE)
                } else {
                    multiTapJob?.cancel()
                    multiTapJob = scope.launch {
                        delay(multiTapWindowMs)
                        val resolved = when (tapCount) {
                            1 -> KeyGesture.SINGLE
                            2 -> KeyGesture.DOUBLE
                            else -> KeyGesture.TRIPLE
                        }
                        tapCount = 0
                        onGesture(resolved)
                    }
                }
                return true
            }
        }
        return false
    }

    private fun isDeviceLocked(): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return km?.isKeyguardLocked == true
    }
}
```

---

### C. `DualLaneDispatcher.kt` — PC-First Probe, Direct Grok/xAI Fallback & JSON Schema Sanitizer

Handles the fast Wi-Fi check to your PC/gateway, falls back smoothly to direct cloud inference when your PC is asleep or unreachable, and strips `pattern` / `format` fields that cause xAI tool calls to reject schemas with `HTTP 400`.

```kotlin
package com.yourpkg.core.routing

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class PushBundle(
    val actionId: String,
    val foregroundApp: String?,
    val screenTreeText: String?,
    val screenshotBase64Jpeg: String?,
    val clipboardText: String?,
    val userPrompt: String?
)

data class RoutingConfig(
    val pcEndpointUrl: String,       // e.g. "http://192.168.1.42:8787/ingest" or gateway URL
    val pcBearerToken: String,
    val cloudApiBaseUrl: String = "https://api.x.ai/v1/chat/completions",
    val cloudApiKey: String,         // xai-... or OpenAI-compatible key
    val cloudModel: String = "grok-4-fast-non-reasoning"
)

sealed interface DispatchResult {
    data class DeliveredToPc(val body: String) : DispatchResult
    data class CloudResponse(val rawJson: String) : DispatchResult
    data class Error(val message: String) : DispatchResult
}

class DualLaneDispatcher(
    private val http: HttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
) {
    /** Recursively strips "pattern" and "format" keys so xAI/Grok tool calling never throws HTTP 400. */
    fun sanitizeSchemaForXai(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(
            element
                .filterKeys { it != "pattern" && it != "format" }
                .mapValues { (_, value) -> sanitizeSchemaForXai(value) }
        )
        is JsonArray -> JsonArray(element.map { sanitizeSchemaForXai(it) })
        else -> element
    }

    suspend fun pushBundle(
        bundle: PushBundle,
        config: RoutingConfig,
        forceLane: String? = null // "pc", "cloud", or null (auto)
    ): DispatchResult {
        if (forceLane != "cloud" && config.pcEndpointUrl.isNotBlank()) {
            val pcReachable = isPcReachable(config.pcEndpointUrl, config.pcBearerToken)
            if (pcReachable) {
                return runCatching {
                    val response = http.post(config.pcEndpointUrl) {
                        header(HttpHeaders.Authorization, "Bearer ${config.pcBearerToken}")
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(PushBundle.serializer(), bundle))
                    }
                    if (response.status.isSuccess()) {
                        DispatchResult.DeliveredToPc(response.bodyAsText())
                    } else {
                        DispatchResult.Error("PC endpoint returned HTTP ${response.status.value}")
                    }
                }.getOrElse { DispatchResult.Error("PC push failed: ${it.message}") }
            } else if (forceLane == "pc") {
                return DispatchResult.Error("PC endpoint unreachable (probe timed out).")
            }
        }

        if (config.cloudApiKey.isBlank()) {
            return DispatchResult.Error("PC unreachable and no cloud API key configured.")
        }

        return callCloudChat(bundle, config, tools = null)
    }

    /** Sends an on-phone Assistant prompt with sanitized local control tools. */
    suspend fun callCloudChat(
        bundle: PushBundle,
        config: RoutingConfig,
        tools: JsonArray?
    ): DispatchResult = runCatching {
        val userContent = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", buildString {
                    appendLine("Action: ${bundle.actionId}")
                    bundle.foregroundApp?.let { appendLine("Active App: $it") }
                    bundle.userPrompt?.let { appendLine("User Request: $it") }
                    bundle.clipboardText?.let { appendLine("Clipboard: $it") }
                    bundle.screenTreeText?.let { appendLine("Screen Context:\n$it") }
                })
            })
            bundle.screenshotBase64Jpeg?.let { b64 ->
                add(buildJsonObject {
                    put("type", "image_url")
                    put("image_url", buildJsonObject {
                        put("url", "data:image/jpeg;base64,$b64")
                    })
                })
            }
        }

        val payload = buildJsonObject {
            put("model", config.cloudModel)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", "You are a concise Android phone control assistant. Use provided tools for settings changes.")
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userContent)
                })
            })
            if (tools != null) {
                put("tools", sanitizeSchemaForXai(tools))
                put("tool_choice", "auto")
            }
        }

        val response = http.post(config.cloudApiBaseUrl) {
            header(HttpHeaders.Authorization, "Bearer ${config.cloudApiKey}")
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        val body = response.bodyAsText()
        if (response.status.isSuccess()) DispatchResult.CloudResponse(body)
        else DispatchResult.Error("Cloud API HTTP ${response.status.value}: $body")
    }.getOrElse { DispatchResult.Error("Cloud call failed: ${it.message}") }

    private suspend fun isPcReachable(endpointUrl: String, token: String): Boolean {
        val healthUrl = endpointUrl.substringBeforeLast("/") + "/health"
        return withTimeoutOrNull(350L) {
            runCatching {
                val res = http.get(healthUrl) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
                res.status.value in 200..499 // Any valid HTTP answer means host is awake
            }.getOrDefault(false)
        } ?: false
    }
}
```

---

### D. `PhoneControlTools.kt` — Local Assistant Tool Executor (Levels 1 & 2, Safety-Gated)

Gives the on-phone assistant safe, structured control over your app's settings and Android `System` / `Secure` settings (unlocked once via `adb shell pm grant <pkg> android.permission.WRITE_SECURE_SETTINGS`).

```kotlin
package com.yourpkg.core.assistant

import android.content.Context
import android.provider.Settings
import com.yourpkg.core.safety.*
import kotlinx.serialization.json.*

interface AppSettingsStore {
    suspend fun setSafetyMode(mode: SafetyMode)
    suspend fun setPcEndpoint(url: String)
    suspend fun setEssentialKeyEnabled(enabled: Boolean)
    suspend fun mapTrigger(slot: String, actionId: String)
}

class PhoneControlTools(
    private val context: Context,
    private val appSettings: AppSettingsStore,
    private val safetyGate: SafetyGateManager
) {
    /** Allowlisted Android Settings keys to prevent accidental bricking of system flags. */
    private val allowedSystemKeys = setOf(
        Settings.System.SCREEN_BRIGHTNESS,
        Settings.System.SCREEN_BRIGHTNESS_MODE,
        Settings.System.SCREEN_OFF_TIMEOUT,
        Settings.System.ACCELEROMETER_ROTATION
    )
    private val allowedSecureKeys = setOf(
        "low_power",                 // Battery saver (0 or 1)
        "ui_night_mode",             // Dark mode
        "animator_duration_scale",   // Animation speed
        "location_mode"              // Location toggle
    )

    suspend fun executeTool(name: String, args: JsonObject): String = when (name) {
        "set_app_setting" -> handleAppSetting(args)
        "set_android_setting" -> handleAndroidSetting(args)
        else -> """{"error":"Unknown local control tool: $name"}"""
    }

    private suspend fun handleAppSetting(args: JsonObject): String {
        val key = args["key"]?.jsonPrimitive?.contentOrNull ?: return """{"error":"Missing key"}"""
        val value = args["value"]?.jsonPrimitive?.contentOrNull ?: return """{"error":"Missing value"}"""

        val decision = safetyGate.evaluate(
            title = "Change App Setting",
            summary = "Set $key = $value",
            source = "LOCAL_ASSISTANT",
            risk = ActionRisk.WRITE_APP_SETTING
        )
        if (decision is GateDecision.Denied) return """{"error":"${decision.reason}"}"""

        when (key) {
            "safety_mode" -> appSettings.setSafetyMode(SafetyMode.valueOf(value.uppercase()))
            "pc_endpoint" -> appSettings.setPcEndpoint(value)
            "essential_key_enabled" -> appSettings.setEssentialKeyEnabled(value.toBoolean())
            else -> {
                if (key.startsWith("trigger_map:")) {
                    appSettings.mapTrigger(key.removePrefix("trigger_map:"), value)
                } else {
                    return """{"error":"Unsupported app setting: $key"}"""
                }
            }
        }
        return """{"ok":true,"key":"$key","value":"$value"}"""
    }

    private suspend fun handleAndroidSetting(args: JsonObject): String {
        val table = args["table"]?.jsonPrimitive?.contentOrNull ?: "system" // "system" or "secure"
        val key = args["key"]?.jsonPrimitive?.contentOrNull ?: return """{"error":"Missing key"}"""
        val value = args["value"]?.jsonPrimitive?.contentOrNull ?: return """{"error":"Missing value"}"""

        val valid = (table == "system" && key in allowedSystemKeys) ||
            (table == "secure" && key in allowedSecureKeys)
        if (!valid) return """{"error":"Setting $table/$key is not on the safe allowlist."}"""

        val decision = safetyGate.evaluate(
            title = "Change Phone Setting",
            summary = "Set Android $table.$key = $value",
            source = "LOCAL_ASSISTANT",
            risk = ActionRisk.WRITE_DEVICE_OR_UI
        )
        if (decision is GateDecision.Denied) return """{"error":"${decision.reason}"}"""

        return runCatching {
            val resolver = context.contentResolver
            val ok = when (table) {
                "system" -> Settings.System.putString(resolver, key, value)
                "secure" -> Settings.Secure.putString(resolver, key, value)
                else -> false
            }
            """{"ok":$ok,"table":"$table","key":"$key","value":"$value"}"""
        }.getOrElse { e ->
            """{"error":"Missing permission (grant WRITE_SECURE_SETTINGS via ADB): ${e.message}"}"""
        }
    }
}
```

---

## 4. Agent Prompt (Strict Working Rules + Phase Plan)

### Core Product Goals
1. **Lean MCP Server Core:** Keep the foreground Ktor HTTP `/mcp` server (Bearer token auth), `McpAccessibilityService` (compact UI tree, annotated screenshots, UI actions), `EventChannelService`, and headless ADB helpers (`AdbServiceTrampolineActivity`, `AdbConfigReceiver`).
2. **Push-First Architecture:** Any trigger (external flow/key shortcuts, Android Share Sheet, Quick Settings, or later the Nothing Phone 3 Essential Key) maps to a reusable `ActionId` that bundles context (JPEG screenshot, compact UI tree, active package, clipboard, optional prompt) and routes it to a PC/gateway endpoint over Wi-Fi first (350ms probe), falling back to a direct OpenAI-compatible / xAI Grok API call.
3. **3-State Safety Toggle:** `READ_ONLY`, `ASK_FIRST`, `FULL_AUTO`, backed by a sensitive-app blocklist and a suspending AgentsRoom-style approval queue (Allow/Deny in-app card + heads-up notification action).
4. **On-Phone Control Assistant:** Dedicated trigger + compact bottom-sheet/overlay chat that talks to the configured gateway or xAI API and can invoke allowlisted local tools to change app settings (DataStore) and Android System/Secure settings (`WRITE_SECURE_SETTINGS`).
5. **Dormant Hardware Key Support:** Wire `EssentialKeyGestureDetector` (`keyCode == 0`, `scanCode == 250`) into `McpAccessibilityService.onKeyEvent`, disabled by default behind a DataStore boolean (`essential_key_enabled = false`) so it can be turned on later without code changes.

### Strict Working Rules
- Execute ONE phase per turn; run the verification command and report exact pass/fail output.
- Target the `foss` build flavor only. Do not introduce Google Play Services dependencies.
- Do not break existing Accessibility screenshot/UI-tree extraction or Ktor `/mcp` Bearer auth.
- Use the four canonical Kotlin files above verbatim as the core interfaces—adapt only package names and DI wiring.
- Keep optional upstream tool packs (`ShellTools`, `CalendarTools`, `LocationTools`, Camera/Calls) disabled by default, keeping their registration hooks clean so they can be re-enabled later.

### Phase Plan
- **Phase 0 (Strip & Baseline):** Remove bundled tunnel modules (`vendor/cloudflared`, `vendor/ngrok-java`, `services/tunnel/`), on-device privacy/NER modules (`privacy/`), OAuth 2.1 (`mcp/oauth/`), `compose-test-app/`, and `e2e-tests/`. Remove dead references in `settings.gradle.kts`, `build.gradle.kts`, DI modules, and UI navigation. Verify: `./gradlew assembleFossDebug testFossDebugUnitTest` passes with 0 errors.
- **Phase 1 (Safety Gate + Mappable Flow/Shortcut Triggers):** Add Jetpack DataStore preferences for: `safety_mode`, `blocked_packages`, `pc_endpoint_url`, `pc_bearer_token`, `cloud_api_url`, `cloud_api_key`, `cloud_model`, `essential_key_enabled`, and a `Map<String, String>` of trigger slot -> `action_id`. Integrate `SafetyGateManager` into the MCP tool dispatch path so all state-changing tools enforce `READ_ONLY` / `ASK_FIRST` / `FULL_AUTO` and sensitive-app blocking. Add `ShortcutTriggerActivity` (exported, translucent theme, intent-filter `com.yourpkg.RUN_ACTION`), dynamic Android App Shortcuts for mapped actions, and a `TileService` Quick Settings tile to cycle `SafetyMode`. Verify: unit tests for `SafetyGateManager` (all 3 modes + timeout + blocked app) pass, and `./gradlew assembleFossDebug` succeeds.
- **Phase 2 (Context Bundler + Dual-Lane Push Router):** Implement `ContextBundler` using `McpAccessibilityService` (`takeScreenshot` compressed to JPEG base64 + compact UI tree + foreground package + clipboard). Integrate `DualLaneDispatcher` (Ktor OkHttp client) with the 350ms PC probe, cloud fallback, and xAI JSON schema sanitizer (stripping `pattern` and `format`). Wire Android `ACTION_SEND` Share Sheet intent to push shared text/URLs/images through `DualLaneDispatcher`. Verify: unit test for `sanitizeSchemaForXai` and fallback routing passes; `./gradlew assembleFossDebug` succeeds.
- **Phase 3 (AgentsRoom-Style Compose UI + On-Phone Control Assistant):** Refactor Compose UI into 3 tabs: (1) **Control:** server status, 3-state Safety Mode segmented toggle, quick action buttons, and "Ask Assistant" FAB. (2) **Approvals & Feed:** live pending `SafetyGateManager` approval cards (Allow / Deny buttons + countdown) and recent push/tool logs. (3) **Mappings & Settings:** map custom shortcut IDs / Essential Key gestures to `BuiltInAction` or custom prompt templates, configure PC URL + Bearer token, Cloud API key/model, blocked apps list, and permission status indicators (`Accessibility`, `Notifications`, `WRITE_SECURE_SETTINGS`). Implement the Assistant overlay + tool-calling loop wired to `PhoneControlTools` (handling `tool_calls` responses from OpenAI/xAI format, executing through `SafetyGateManager`, and returning tool outputs to the model for final reply). Verify: `./gradlew assembleFossDebug testFossDebugUnitTest` passes.
- **Phase 4 (Essential Key Hook + ADB Setup Script):** Attach `EssentialKeyGestureDetector` inside `McpAccessibilityService.onKeyEvent()` gated by `essential_key_enabled` and `ignore_when_locked`. Add a `scripts/adb-setup.sh` script that installs the debug APK, grants `WRITE_SECURE_SETTINGS` and `POST_NOTIFICATIONS`, enables `McpAccessibilityService` (appending to existing enabled services without overwriting them), starts the server via `AdbServiceTrampolineActivity`, and includes commented-out lines for disabling/re-enabling `com.nothing.ntessentialspace` and `com.nothing.ntessentialrecorder`. Verify: unit tests for single/double/triple/long-press gesture detection pass; full APK builds cleanly.

---

## 5. Connecting Flow / Key Shortcuts

Once Phase 1 is installed, in any shortcut or automation app (Automate, KeyMapper, a floating shortcut tool):
* **Action:** `io.github.okkieokkals.switchboard.RUN_ACTION`
* **Extras:**
  * `action_id` → `push_screen_to_pc` | `open_control_assistant` | `cycle_safety_mode` | `push_clipboard_to_pc` | `custom_prompt_push`
  * `prompt` *(optional)* → any fixed instruction (e.g., "Extract tasks from this screen and save to my inbox")
  * `target` *(optional)* → `"pc"` or `"cloud"` to skip auto-routing

Later, when the Essential Key toggle is enabled in Phase 4, Single / Double / Triple / Long Press point at those exact same `action_id` slots—no duplicated logic.
