# Phase 4 notes

fossDebug: `testFossDebugUnitTest` 3494 tests, 0 failures, 0 skipped (14 new: 12 `EssentialKeyGestureDetectorTest`, 2 `TriggerSystemTest`). `assembleFossDebug` APK `app/build/outputs/apk/foss/debug/app-foss-debug.apk` is 145360158 bytes. Foss ktlint (`ktlintFoss*`, `ktlintTestFoss*`) passes. `ktlintMainSourceSetCheck` and `ktlintTestSourceSetCheck` still fail only on files this phase did not touch (same set as Phase 3: `McpToolSafetyGate`, `ServerConfig`, `AppModule`, `OAuthHttpFetcher`, `RegisterFlow`, `MainViewModel`, and the listed tests). New and edited Phase 4 sources are clean. shellcheck is not installed; `bash -n` passed and `--dry-run` was checked. No device install. No push.

## Decisions

- The Phase 1 `EssentialKeyGestureDetector` is now attached from `McpAccessibilityService.onKeyEvent`. `essential_key_enabled` stays default false. New DataStore key `ignore_when_locked` defaults to true. The lock check is `KeyguardManager.isKeyguardLocked`.
- Single, double, triple, and long press map to `essential_single`, `essential_double`, `essential_triple`, and `essential_long`. `ActionRegistry.dispatchMappedSlot` calls the existing `dispatchSlot` path. Windows stay 320 ms and 550 ms.
- The event is consumed only when the feature is on, the event is keyCode 0 (`KEYCODE_UNKNOWN`) with scanCode 250, and the lock guard does not apply. Other keys return false. A disabled or locked-out Essential Key also resets a pending tap so it cannot fire later.
- Accessibility metadata sets `canRequestFilterKeyEvents` and adds `flagRequestFilterKeyEvents`. `configureServiceInfo` keeps `flagReportViewIds`, `flagRetrieveInteractiveWindows`, and `flagInputMethodEditor` and adds the key-filter flag, because that method replaces the XML flags at runtime.
- Log tag is `SwitchboardKey`. The line is `gesture=NAME action=ID` after `sanitizeActionId`. Prompts and tokens are not logged.
- Debug without the hardware key: the existing exported `ShortcutTriggerActivity` accepts `--es slot essential_double`. A slot wins over `action_id` and goes through `dispatchMappedSlot`. No new exported component.
- Mappings & Settings has toggles for both booleans and a hint that Nothing's Essential Key handlers may need disabling via `scripts/adb-setup.sh`.
- `scripts/adb-setup.sh` uses `adb -s` (serial from `-s` or `ADB_SERIAL`, otherwise the only attached device). It `install -r`s the foss debug APK, grants `WRITE_SECURE_SETTINGS` and `POST_NOTIFICATIONS`, appends `McpAccessibilityService` to `enabled_accessibility_services` without a duplicate, sets `accessibility_enabled` 1, optionally sends `SWITCHBOARD_BEARER_TOKEN` to `AdbConfigReceiver` (dry-run prints `<redacted>`), and starts `AdbServiceTrampolineActivity` with `action=start`. `pm disable-user --user 0` / `pm enable` for `com.nothing.ntessentialspace` and `com.nothing.ntessentialrecorder` stay commented out. Package default is `io.github.okkieokkals.switchboard`.

## Deviations and risks

- The gesture callback is `suspend` so the hook can `readSnapshot` before it logs and dispatches. The spec lambda is non-suspending. Tests inject `deviceLocked` instead of a real keyguard. Production calls `keyguardLocked`.
- The enable and lock gates read the eager settings `StateFlow`, which is unhydrated at process start (same Phase 2 risk). The action that runs is the `readSnapshot` value inside `dispatchSlot`.
- While locked and `ignore_when_locked` is true, the Essential Key is not consumed, matching the spec `return false`. The system can still deliver it.
- Requesting key filtering means this service sees every key. A future change that returns true for a non-Essential key would swallow it. The disabled path returns false.
- Nothing's own handlers still own the key until the commented `pm disable-user` lines are run. scanCode 250 is the Nothing Phone Essential Key. Other phones will not emit it.
- After an update, Android may not apply `canRequestFilterKeyEvents` until the accessibility service is toggled. The setup script writes the secure settings; a service that was already bound may need a toggle before key events arrive.
- A lost `ACTION_UP` leaves the detector thinking the key is still down, so later downs are treated as repeats until an up arrives.
- `RUN_ACTION` was already exported. The slot extra does not add a permission boundary. Any local app that could fire an action id can fire a mapped slot.
- `ignore_when_locked` is not an assistant `set_app_setting` key. The UI and DataStore are. ShellTools stays parked. No Tailscale change.
- UI and the hardware key were not exercised on a device (no adb, no emulator). Verification is unit tests plus `assembleFossDebug`.
- Phase 2 risks are unchanged, including the health URL with no path (`http://host:8787` becomes `http:/health`).

## Final review

Fixed (agy must-fix A1–A6, should-fix B1, B2, B3, B4, B6, UX, plus the later OAuth default):

- A1: manifest declares `WRITE_SECURE_SETTINGS` and `WRITE_SETTINGS`. `scripts/adb-setup.sh` runs `appops set <pkg> WRITE_SETTINGS allow`. System writes check `Settings.System.canWrite`. `low_power` and `animator_duration_scale` go through `Settings.Global`. Errors name the missing grant.
- A2: the bearer token is single-quote escaped for the device shell and is not echoed.
- A3: PC `/health` is built with `URLBuilder`, so a pathless URL stays on that host. `forceLane=pc` with a blank PC URL returns an error and does not call the cloud.
- A4: shortcuts, the Quick Settings tile, the Essential Key, and exported `RUN_ACTION` cycle only Read-Only and Ask First (`nextRestricted`). Full Auto stays on the in-app three-way toggle. External pushes are limited to one per 2 seconds. The log line stays `cycle_safety_mode OLD -> NEW`.
- A5: Ask First enqueues an in-app approval when notifications are off and the UI is in front, and still denies on timeout. The assistant sheet shows those cards. Escalating `safety_mode` away from Read-Only, and writes of `pc_endpoint_url`, `cloud_api_url`, and the tokens, use `WRITE_DEVICE_OR_UI` (Read-Only denies them).
- A6: `shell_exec`, `shell_start`, `shell_output`, `shell_kill`, and `shell_list` start in `OFF_BY_DEFAULT_TOOLS`. Approval summaries include a package, host, path, or truncated command, and leave secrets out.
- B1: the Essential Key detector ignores repeats, `FLAG_CANCELED`, and an up that had no down.
- B2: shortcuts pass `EXTRA_SLOT`. The tile runs the `qs_tile` mapping.
- B3: share intake catches `SecurityException` and skips the inbox when the foreground app is blocked.
- B4: the accessibility root node used for the foreground package is recycled in `finally`.
- B6: app-setting keys, values, and http(s) URLs are checked before the gate. A `safety_mode` write refreshes the tile.
- Unused `LOCAL_ASSISTANT` is removed. The assistant source label is `ASSISTANT`.
- UX: pending-approval count on the Switchboard nav item and the Approvals tab; Test PC and Test Cloud; a copyable adb grant snippet and a `WRITE_SETTINGS` row; Clear on the assistant chat.
- OAuth default is off (`ServerConfig.oauthEnabled` and the DataStore fallback). `mcp/oauth/` stays. `assets/geo/location-db.bin` stays.

Skipped (owner decisions): deleting the geo database, osmdroid, or OAuth code; release signing; pre-existing full-repo ktlint failures; Keystore encryption of tokens.

fossDebug: `testFossDebugUnitTest` 3499 tests, 0 failures, 0 skipped. Foss ktlint (`ktlintFoss*`, `ktlintTestFoss*`) passes. No device install. No push. APK size and `versionName` are from the assemble that follows this commit.
