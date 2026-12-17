# Phase 2 notes

Landed in `df54fbdd` (parent `7eabb6fb`). fossDebug: `testFossDebugUnitTest` 3467 tests, 0 failures, 0 skipped (18 new: 9 `DualLaneDispatcherTest`, 9 `ContextBundlerTest`). `assembleFossDebug` APK `app/build/outputs/apk/foss/debug/app-foss-debug.apk` is 144921838 bytes. No device install. No push.

## Decisions

- Namespace stays `com.danielealbano.androidremotecontrolmcp`. The run-action intent is already `io.github.okkieokkals.switchboard.RUN_ACTION`.
- No new Gradle deps. Ktor 3.6.0 client, OkHttp engine, content negotiation, and `ktor-client-mock` were already on the app. A dedicated `@PushHttpClient` is not the event-channel client. No Ktor Logging plugin (it would print bearer tokens).
- `push_screen_to_pc`, `push_clipboard_to_pc`, and `custom_prompt_push` call `SwitchboardPush.pushBuiltIn` on the existing `@SwitchboardScope` (IO). `open_control_assistant` stays a stub: "coming in Phase 3".
- Share sheet reuses exported `ShareReceiverActivity` (label already "Switchboard", filters already `*/*`, which cover `text/plain`, `image/*`, and `SEND_MULTIPLE`). Text and images are still stored in `SharedContentInbox` for MCP, then pushed. Non-image blobs stay inbox-only.
- Blocked-app check uses hydrated `readSafetyState()` and runs before screenshot, UI tree, or clipboard. MCP gate code is unchanged.
- Toasts are hardcoded English, same style as Phase 1. No new string resources.
- UI-tree read holds `AccessibilityTreeLock`, uses `parseTree` with a null node map, and recycles nodes. It does not call `getFreshWindows` and does not replace the MCP node cache.
- Share pushes use action id `share_sheet`. Shared text is `userPrompt`. Shared images (max 4, JPEG q70, max width 720) are `screenshotBase64Jpeg`. The device clipboard and a screen capture are not attached on the share path.
- `target=pc` with an unreachable probe returns an error and does not call cloud. A reachable PC that returns an HTTP error also does not fall back. Blank `forceLane` values are passed through.

## Deviations and risks

- Canonical `pushBundle`: if `forceLane != "cloud"` and `pcEndpointUrl` is blank, the probe block is skipped. `target=pc` with a blank PC URL therefore still falls through to cloud. The spec is not silent there, so no extra guard was added.
- Health URL is `endpoint.substringBeforeLast("/") + "/health"`. A URL with no path (`http://host:8787`) becomes `http:/health`.
- Probe uses both `withTimeoutOrNull(350)` and a per-request `HttpTimeout` of 350 ms so OkHttp aborts near the spec budget. Spec code only shows the coroutine timeout.
- `DispatchResult` adds `httpStatus` and `route` (defaults keep the spec constructors). Cloud error text on the result is truncated to 400 characters. Success bodies are not logged.
- Tree text is capped at 24000 chars, clipboard and prompt at 8000. `mergeTree` appends `\nnote:truncated` (15 chars). If `maxChars` is shorter than that marker, the result can be longer than `maxChars`. Production uses 24000.
- Compact tree can be slightly stale versus MCP tools, especially inside WebViews, because the push path does not refresh the framework cache. The lock couples a push read to in-flight MCP tree walks.
- A share while a blocked app is in front is not sent, but the shared bytes are still added to `SharedContentInbox`. `get_shared_content` stays behind the existing MCP gate.
- Clipboard from a background process often fails on Android 10+. The failure is null, and the log records the exception class name only.
- If accessibility is off, foreground is often null, so the blocked-app list cannot match. A partial bundle is still sent, with `note:accessibility service is not enabled`.
- `SwitchboardPush` also calls `TriggerEffects.report`, which logs a short line on `SwitchboardTriggers` in addition to `SwitchboardPush`.
- `AndroidPushLogger` redacts `Bearer …` and `xai-` / `sk-` tokens, then keeps 300 characters. Other secret shapes are not redacted.
- JPEG encode (`BitmapFactory` / `Bitmap.compress`) is not unit-tested; JVM stubs those Android APIs. `inSampleSizeForWidth` is tested.
- Dispatcher tests use `runBlocking`, not `runTest`. Virtual time under `runTest` expires the 350 ms probe before MockEngine answers, so a reachable PC looks down.
- Settings are read with `readSnapshot()` (`data.first()`). The eager `StateFlow` is unhydrated at process start.
- Image downscale for MCP `SharedContentClassifier` (800 px, q80) was left as-is. Push images use 720 px, q70.
