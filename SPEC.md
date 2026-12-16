# Switchboard SPEC (from Wubbo's message t48u)

> NOTE (Kodie): this file is INCOMPLETE. The relay to Kodie truncated ~27k characters of Wubbo's message
> (the phased plan details, the four canonical Kotlin files SafetyGateManager.kt, TriggerSystem.kt,
> DualLaneDispatcher.kt, PhoneControlTools.kt, and the start of the agent prompt incl. Phase 0 specifics).
> Do NOT invent those files. Phase 1+ waits until the full text is pasted here.

Fork danielealbano/android-remote-control-mcp (foss flavor) and treat it as a switchboard: keep its proven
background server and screen-reading engine, strip out the heavy cloud-tunnel and privacy-model baggage, and
bolt on one clean Action Registry that both flow/key shortcuts and the Nothing Phone (3) Essential Key can fire.

App name: Switchboard. applicationId: io.github.okkieokkals.switchboard. RUN_ACTION intent: io.github.okkieokkals.switchboard.RUN_ACTION

## 1. Architecture & Stack
| Layer | Technology | Why |
|---|---|---|
| Base | Fork of android-remote-control-mcp (foss) | foreground-service survival, Ktor Streamable HTTP /mcp, Accessibility takeScreenshot(), compact UI trees |
| HTTP client | Ktor Client (ktor-client-okhttp + kotlinx.serialization) | matches Ktor server; local PC pushes and xAI/OpenAI-compatible calls |
| Settings | Jetpack DataStore (Preferences) | reactive Flow, safe across UI + Accessibility + Ktor server |
| Shortcuts | Exported ShortcutTriggerActivity + App Shortcuts (ShortcutManager) | Automate, KeyMapper, floating buttons, QS tiles launch actions by ID |
| Hardware key (Phase 4) | McpAccessibilityService.onKeyEvent() watching scanCode=250 (keyCode=0) | same Action Registry |
| UI | Jetpack Compose M3 dark-first | 3 tabs: Control, Approvals/Feed, Mappings & Settings + floating Assistant sheet |
| Remote (later) | Tailscale / Cloudflare Tunnel on PC/VM | no app changes, just a target URL in DataStore |

Layers: 1) Triggers -> single Action ID (push_screen_to_pc, open_control_assistant, ...). 2) SafetyGateManager:
every inbound MCP tool call and local assistant tool call; blocked-app list first, then mode READ_ONLY / ASK_FIRST /
FULL_AUTO; ASK_FIRST suspends until Allow/Deny on notification or in-app card. 3) DualLaneDispatcher: 350 ms PC
probe, else xAI/Grok (OpenAI-compatible) fallback; bundle = screenshot + compact screen text + active app + prompt.
4) Executors: upstream MCP tools (NodeActionTools, TouchActionTools, screen/notification/file), optional packs
(ShellTools, CalendarTools, LocationTools) parked disabled; PhoneControlTools Level 1 DataStore, Level 2
Settings.System/Secure via WRITE_SECURE_SETTINGS, Level 3 Shizuku later.

## Agent prompt (visible tail)
- Phase 1 (Action Registry + Safety Gate + Triggers): ... Map<String,String> trigger slot -> action_id. Integrate
  SafetyGateManager into the MCP tool dispatch path so all state-changing tools enforce READ_ONLY/ASK_FIRST/FULL_AUTO
  and sensitive-app blocking. Add ShortcutTriggerActivity (exported, translucent, intent-filter RUN_ACTION), dynamic
  App Shortcuts for mapped actions, and a TileService QS tile to cycle SafetyMode. Verify: unit tests for
  SafetyGateManager (3 modes + timeout + blocked app) pass and ./gradlew assembleFossDebug succeeds.
- Phase 2 (Context Bundler + Dual-Lane Push Router): ContextBundler (takeScreenshot JPEG base64 + compact UI tree +
  foreground package + clipboard); DualLaneDispatcher (Ktor OkHttp, 350ms probe, cloud fallback, xAI schema sanitizer
  stripping pattern and format); ACTION_SEND share sheet. Verify: sanitizeSchemaForXai + fallback tests; build.
- Phase 3 (Compose UI + on-phone assistant): Control / Approvals & Feed / Mappings & Settings tabs; assistant overlay
  with tool-calling loop over PhoneControlTools through SafetyGateManager. Verify assembleFossDebug testFossDebugUnitTest.
- Phase 4 (Essential Key + ADB script): EssentialKeyGestureDetector in onKeyEvent gated by essential_key_enabled and
  ignore_when_locked; scripts/adb-setup.sh (install, grant WRITE_SECURE_SETTINGS + POST_NOTIFICATIONS, append-enable
  accessibility service, start server via AdbServiceTrampolineActivity, commented lines for
  com.nothing.ntessentialspace / ntessentialrecorder). Verify gesture tests + build.
Start with Phase 0 only. First list the exact files and Gradle entries to delete or modify, confirm nothing in the
core MCP/Accessibility path breaks, then apply Phase 0 and run the build verification.

## 5. Flow / key shortcuts
Action io.github.okkieokkals.switchboard.RUN_ACTION; extras action_id = push_screen_to_pc | open_control_assistant |
cycle_safety_mode | push_clipboard_to_pc | custom_prompt_push; prompt (optional); target (optional) "pc"|"cloud".

