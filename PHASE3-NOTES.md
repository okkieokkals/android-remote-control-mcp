# Phase 3 notes

Landed in `e87e08b6` (parent `c89002cd`). fossDebug: `testFossDebugUnitTest` 3480 tests, 0 failures, 0 skipped (13 new: 6 `PhoneControlToolsTest`, 3 `ControlAssistantTest`, 1 `ApprovalCardStateTest`, 1 `ResolveForceLaneTest`, 1 settings round-trip, 1 trigger-template test). `assembleFossDebug` APK `app/build/outputs/apk/foss/debug/app-foss-debug.apk` is 145326454 bytes. No device install. No push.

`./gradlew testFossDebugUnitTest assembleFossDebug ktlintCheck --no-scan --max-workers=4` (with `--continue`) built and tested. `ktlintCheck` fails only on files this phase did not touch: debug `E2EContactPhotoReceiver` import order; main `McpToolSafetyGate`, `ServerConfig`, `AppModule`, `OAuthHttpFetcher`, `RegisterFlow`, `MainViewModel`; test `SafetyGateManagerTest`, `McpToolSafetyGateTest`, `SettingsRepositoryImplTest`, `ContactToolJsonTest`, `AdbConfigHandlerTest`, `OAuthLoggingIntegrationTest`. Foss source-set ktlint (`ktlintFoss*`, `ktlintTestFoss*`) passes. New UI strings are in `switchboard_ui_strings.xml` with `translatable="false"`.

## Decisions

- Fourth bottom-nav item "Switchboard" (Hub icon) sits between Server and Settings. Server, Settings, and About stay. Default tab is still Server. Back from any other tab returns to Server.
- Inner Switchboard tabs: Control, Approvals & Feed, Mappings & Settings. Material 3, same theme as the rest of the app (system/dynamic). Dark-first is the existing color scheme, not a forced dark theme.
- Safety mode segmented control and the mappings editor write `switchboard_settings` `safety_mode`. Quick actions call `ActionDispatcher`. The Ask Assistant FAB opens the sheet in-process. `open_control_assistant` starts `MainActivity` (`singleTop`) with `open_assistant`, which the activity turns into `AssistantSession`.
- Approvals use `SafetyGateManager.resolve`, the same path as the notification receiver. `PendingApproval` now carries `timeoutMs` (default 45s) so the card can count down.
- Activity feed is an in-memory ring of 40 lines. `AndroidPushLogger` and `PhoneControlTools` append to it. Lines go through `redactPushLog` (Bearer, `xai-`, `sk-`, 300 chars). Tool lines record name, table, and key, never the value.
- New DataStore keys: `default_target` (`auto` / `pc` / `cloud`; anything else becomes `auto`) and `prompt_templates_json`. Secrets stay in the existing store, masked in the UI, and are not written to the activity log. A text field saves only after the user edits it, so a cold unhydrated snapshot cannot blank a secret.
- `resolveForceLane`: an explicit lane wins; `pc` or `cloud` as the default target becomes `forceLane`; `auto` stays null so the dispatcher still probes. Applied to built-in pushes and the share sheet.
- `custom_prompt_push` with no extra prompt uses the saved template for that slot. An explicit prompt wins. Slot dispatch reads `readSnapshot()`.
- Assistant source label is `ASSISTANT`. The loop is OpenAI/xAI chat completions via `DualLaneDispatcher.completeChat`, max 4 rounds. Tool schemas pass `sanitizeSchemaForXai` (strips `pattern` and `format`) before the request, and again inside `completeChat`. A blank cloud key returns a visible missing-key reply and does not call the network. Chat is text only.
- Phone control: Level 1 is the Switchboard DataStore (`WRITE_APP_SETTING`). Level 2 is `Settings.System` / `Settings.Secure` through `AndroidSettingWriter` (`WRITE_DEVICE_OR_UI`), allowlists matching the spec. A thrown error or `put` returning false is reported as missing `WRITE_SECURE_SETTINGS`. Level 3 / Shizuku is out of scope. No new Gradle dependencies.

## Deviations and risks

- Spec snippet uses source `LOCAL_ASSISTANT`. This phase uses `ASSISTANT`. `LOCAL_ASSISTANT` remains defined and unused by the new tools.
- `Settings.*.putString` returning false is a permission error string, not `{"ok":false}`.
- Unknown `safety_mode` values return "Unsupported safety mode" instead of throwing `valueOf`.
- Ask First still denies immediately when notifications cannot be posted, and does not enqueue. The in-app card only appears when the gate queues an approval, which requires that notification path.
- Tool success JSON sent back to the model includes the setting value. The on-device feed does not.
- `WRITE_SECURE_SETTINGS` has no system grant screen. The button opens app info and the hint says to grant it with `adb shell pm grant`. Accessibility opens accessibility settings. Notifications open this app's notification settings.
- Prompt templates stay stored if the slot is later mapped away from `custom_prompt_push`. The editor shows the template only while that action is selected.
- The assistant does not attach a screenshot or clipboard. A settings chat does not push screen content.
- UI was not exercised on a device (no adb, no emulator). Verification is unit tests plus `assembleFossDebug`.
- Phase 2 risks are unchanged, including the health URL with no path (`http://host:8787` becomes `http:/health`) and the unhydrated eager settings `StateFlow` at process start. Assistant key checks and slot dispatch use `readSnapshot()`.
