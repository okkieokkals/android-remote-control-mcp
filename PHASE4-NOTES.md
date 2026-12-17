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
