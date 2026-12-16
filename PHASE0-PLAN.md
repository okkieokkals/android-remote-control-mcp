# Phase 0 plan

Applied in job 0b. The list below is the plan from job 0a. The decisions that were open are recorded under [Applied](#applied). The rebrand (`io.github.okkieokkals.switchboard`, label Switchboard, namespace unchanged) is separate and was already applied before this deletion.

Goal: remove cloud-tunnel providers (ngrok, cloudflared, arc-tunnel) and the on-device privacy **model** (ONNX download, tokenizer, NER inference). Keep the core path: `McpServerService`, Ktor `/mcp`, bearer auth, `McpAccessibilityService`, screenshot capture, UI tree, `NodeActionTools` / `TouchActionTools`, and the ADB config receiver.

Core-path rule used below: a file is "on the core path" if deleting it without editing a core file would remove or break `/mcp`, bearer auth, accessibility, screenshot, UI tree, node/touch tools, or the ADB config receiver. Tunnel and privacy-model code is **not** the protocol itself, but several core files **call** it. Those core files are MODIFY, not DELETE.

Counts: tunnel main Kotlin 53; tunnel-named unit/integration tests 61; `:privacy` Kotlin 55; `:privacy-benchmark` Kotlin 24; app privacy wrappers 11; e2e tunnel files 20.

## 1. Delete — tunnel implementation (off the MCP route; on the server lifecycle)

Entire tree `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/` (53 files). Not imported by `McpAccessibilityService`, `TouchActionTools`, or `services/screencapture`. `McpServer` implements `TunnelListenerHost` and `McpServerService` starts `TunnelManager` — those two stay and are modified in section 4.

- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/AndroidCloudflareBinaryResolver.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/CloudflareTunnelProvider.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/CloudflaredBinaryResolver.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/NgrokTunnelProvider.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/TunnelClientAddresses.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/TunnelListenerHost.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/TunnelManager.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/TunnelProvider.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/TunnelTlsContext.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/AndroidArcTunnelKeyStore.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelBackoff.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCertSwap.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelControl.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelControlEvents.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCsr.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCtAlerts.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCtMonitor.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCtNotifier.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelDeviceProps.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelDialBack.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnrollRetry.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnrollService.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnroller.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnrollment.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnrollmentFlow.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnrollmentImpl.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnv.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelFrames.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelHosts.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelHttp.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelIdentity.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelIdentityStore.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelIssueRetry.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelKeepalive.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelKeyStore.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelLocalConnect.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelMoveTarget.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelNet.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelOpenHandler.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelPem.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelProblemText.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelProvider.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelRenewals.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelRenewalsImpl.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelServiceAlerts.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelServiceStatus.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelServiceStatusWatcher.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelSessions.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelSockets.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelSplice.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelStartTracker.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelWatchdog.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelWire.kt`

Vendor trees (not Gradle modules; jars and `libcloudflared.so` are produced from them):

- `vendor/ngrok-java/`
- `vendor/cloudflared/`
- `.gitmodules` entries for those two submodules

Native output already gitignored: `app/src/main/jniLibs/` (`libcloudflared.so` arm64-v8a and x86_64, plus ngrok `.so` extracted at preBuild).

Models and settings types that exist only for tunnels:

- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/data/model/CloudflareTunnelMode.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/data/model/TunnelProviderType.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/data/model/TunnelStatus.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/data/repository/ArcTunnelSettings.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/data/repository/ArcTunnelSettingsImpl.kt`

Debug-only tunnel helpers (not on the release core path; debug manifest wires them):

- `app/src/debug/kotlin/com/danielealbano/androidremotecontrolmcp/debug/E2EArcTunnelChainProbe.kt`
- `app/src/debug/kotlin/com/danielealbano/androidremotecontrolmcp/debug/E2EArcTunnelChainProbe.kt`
- `app/src/debug/kotlin/com/danielealbano/androidremotecontrolmcp/debug/E2EArcTunnelLabels.kt`
- `app/src/debug/kotlin/com/danielealbano/androidremotecontrolmcp/debug/E2EArcTunnelLabels.kt`
- `app/src/debug/kotlin/com/danielealbano/androidremotecontrolmcp/debug/E2EArcTunnelStatus.kt`
- `app/src/debug/kotlin/com/danielealbano/androidremotecontrolmcp/debug/E2EArcTunnelStatus.kt`

E2E (not compiled by `testFossDebugUnitTest`; still tunnel-only):

- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelHostRelay.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelHostRelay.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelOAuthFlow.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelOAuthFlow.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelPublicClient.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelPublicClient.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelS3.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelS3.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelSavedRecord.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelSavedRecord.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelStack.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelStack.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelTestCa.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/ArcTunnelTestCa.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/E2EArcTunnelDeviceTest.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/E2EArcTunnelDeviceTest.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/E2EArcTunnelStatus.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/E2EArcTunnelStatus.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/E2EArcTunnelTest.kt`
- `e2e-tests/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/e2e/E2EArcTunnelTest.kt`

## 2. Delete — tunnel tests

- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/data/model/TunnelProviderTypeTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/data/model/TunnelStatusTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/data/repository/ArcTunnelSettingsImplTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/integration/CloudflareOutage.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/integration/CloudflareOutageTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/integration/CloudflareTunnelIntegrationTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/integration/NgrokTunnelIntegrationTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/mcp/McpServerTunnelListenerTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/AndroidCloudflareBinaryResolverTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/CloudflareTunnelProviderTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/NgrokTunnelProviderTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/TunnelClientAddressesTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/TunnelManagerTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelBackoffTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCertSwapTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelControlMoveFixture.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelControlMoveTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelControlMovedAwayTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelControlTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCsrTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCtAlertsImplTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCtMonitorTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCtNotifierTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelCtTriggerTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelDevicePropsTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelDialBackTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnrollRetryTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnrollerTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelEnrollmentImplTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelFramesTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelHostsTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelHttpTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelIdentityStoreTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelIssueRetryTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelKeepaliveTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelLocalConnectTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelMoveTargetTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelNetTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelOpenHandlerTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelPemTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelProblemTextTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelProviderTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelReceivedCertificateTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelRenewalsImplTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelServiceAlertsImplTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelServiceStatusTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelServiceStatusWatcherTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelSessionsTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelStartTrackerTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelTestIdentity.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelTestPeers.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelTestServer.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelTestStream.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelWatchdogTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ArcTunnelWireTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/FakeArcTunnelKeyStore.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/services/tunnel/arctunnel/ZeroRandom.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/ui/screens/settings/ArcTunnelSettingsContentTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/ui/screens/settings/TunnelSettingsScreenTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/ui/viewmodels/ArcTunnelRenewalViewModelTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/ui/viewmodels/ArcTunnelViewModelTest.kt`

Also delete tunnel UI tests if present beside the screens (search at apply time): `*TunnelSettings*Test*`, `ArcTunnelSettingsContentTest.kt`, `ArcTunnelViewModelTest.kt`, `ArcTunnelRenewalViewModelTest.kt`. `AboutLegalNoticesTest` only **mentions** cloudflared/ngrok — MODIFY, do not delete the test class.

## 3. Delete — privacy model (ML / download), not the whole detector stack

These are the model, the Hugging Face download, and the ONNX runner. `PrivacyModelAssets` pins `ai4privacy` llama anonymiser commit `83ef30d5…`: `model_int8.onnx` (~150904485 bytes) and `tokenizer.json` (~3583228). Store directory name `privacy_model`. The weights are **not** in the APK.

- `privacy/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/ner/` (Ort runner, BIO decoder, window packer, NER engine/cache)
- `privacy/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/tokenizer/`
- `privacy/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/model/PrivacyModelStore.kt`
- `privacy/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/model/PrivacyModelAssets.kt` (and siblings in that package)
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/model/PrivacyModelDownloader.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/model/PrivacyModelDownloaderTest.kt`
- matching `privacy/src/test/.../ner/`, `tokenizer/`, `model/` tests, including `OrtPiiModelRunnerRealModelTest` / `OrtPiiModelRunnerPackingRealModelTest` (gated on `PRIVACY_MODEL_DIR`)
- whole module `:privacy-benchmark` (24 Kotlin files) and `settings.gradle.kts` `include(":privacy-benchmark")`
- Makefile target `privacy-benchmark`

`:privacy` detectors (`detectors/EmailDetector`, `PhoneDetector`, and the rest), `Redactor`, `PlaceholderSubstitutor`, `PseudonymStore` are **not** the downloaded model. See uncertain item U1 before deleting the module.

App wrappers that call the model but are also imported by tools — MODIFY or replace with a no-op, do not delete blindly:

- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/PrivacyModeManager.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/PrivacyModeStatus.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/PrivacyPipeline.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/PrivacyPipelineImpl.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/PrivacyToolGate.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/model/PrivacyModelDownloader.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/PrivacyModeManagerTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/PrivacyModeStatusTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/PrivacyPipelineImplTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/PrivacyToolGateTest.kt`
- `app/src/test/kotlin/com/danielealbano/androidremotecontrolmcp/privacy/model/PrivacyModelDownloaderTest.kt`

UI that exists to download/configure the model (delete the screen; strip links from settings index):

- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/screens/settings/PrivacySettingsScreen.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/viewmodels/PrivacyViewModel.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/components/PrivacyModeCard.kt`
- settings index row in `SettingsIndexScreen.kt` (`settings_privacy_title`) — MODIFY the index, do not delete the screen file's parent

Dedicated tunnel UI (delete these files; they are not the server screen):

- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/screens/settings/TunnelSettingsScreen.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/screens/settings/ArcTunnelSettingsSection.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/screens/settings/PrivacySettingsScreen.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/components/ArcTunnelRenewalBlock.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/components/PrivacyModeCard.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/viewmodels/ArcTunnelViewModel.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/viewmodels/ArcTunnelRenewalViewModel.kt`
- `app/src/main/kotlin/com/danielealbano/androidremotecontrolmcp/ui/viewmodels/PrivacyViewModel.kt`

## 4. Modify — core files that reference tunnel or privacy (do not delete)

Confirmed **not** safe to delete. Each still owns a core duty. Strip the tunnel/model calls only.

| File | Why it stays | What to change |
|---|---|---|
| `app/src/main/kotlin/.../mcp/McpServer.kt` | Ktor `/mcp` server and bearer auth | Drop `TunnelListenerHost` and the extra localhost tunnel listener. Keep `/mcp`. |
| `app/src/main/kotlin/.../services/mcp/McpServerService.kt` | Foreground MCP service | Stop injecting/starting `TunnelManager`. Drop `NerCache` if the model goes. Keep the service. |
| `app/src/main/kotlin/.../services/mcp/AdbConfigReceiver.kt` | ADB config receiver (core) | Remove tunnel extras (`tunnel_enabled`, `tunnel_provider`, `ngrok_*`, `cloudflare_*`, `arc_tunnel_*`). Keep configure/start/stop actions. |
| `app/src/main/kotlin/.../services/mcp/AdbConfigHandler.kt` | Same receiver's handler | Drop `ArcTunnelEnrollment` / `ArcTunnelEnv` / `ArcTunnelHosts`. |
| `app/src/main/kotlin/.../services/mcp/AdbServiceTrampolineActivity.kt` | ADB start trampoline (core) | Stop starting `ArcTunnelEnrollService`. |
| `app/src/main/kotlin/.../di/AppModule.kt` | DI for the server | Remove Cloudflare resolver, arc-tunnel keystore/enrollment/CT/renewal bindings. |
| `app/src/main/kotlin/.../McpApplication.kt` | Process start | Remove `ArcTunnelServiceAlertsImpl` wiring. |
| `app/src/main/kotlin/.../services/mcp/McpToolDependencies.kt` | Tool wiring for node/screen/etc. | Privacy gate parameter: no-op or deterministic-only (U1). |
| `app/src/main/kotlin/.../services/mcp/McpToolRegistration.kt` (if present) | Registers tools | Same. |
| `app/src/main/kotlin/.../mcp/tools/NodeActionTools.kt` | Node actions (core) | Uses `PrivacyToolGate`. Keep the tool; swap the gate. |
| `app/src/main/kotlin/.../mcp/tools/ScreenIntrospectionTools.kt` | UI tree (core) | Same. |
| `app/src/main/kotlin/.../mcp/tools/NodeScreenshotSession.kt` | Node screenshot path | Same. Screenshot **capture service** under `services/screencapture` does not import privacy or tunnel. |
| `app/src/main/kotlin/.../mcp/tools/NodeActionMatcher.kt`, `NodeTargetResolver.kt`, `McpToolUtils.kt` | Node targeting / redaction helper | Same gate. |
| `app/src/main/kotlin/.../mcp/tools/TextInputTools.kt`, `NotificationTools.kt`, `UtilityTools.kt`, `SharingTools.kt`, `AppManagementTools.kt`, `LocationTools.kt` | Other MCP tools | Gate only. Not tunnel. |
| `app/src/main/kotlin/.../mcp/tools/ContactToolJson.kt`, `CalendarToolJson.kt`, `ContactPrivacyBatch.kt` | Contact/calendar JSON | Gate only. |
| `app/src/main/kotlin/.../services/mcp/ContactsToolDeps.kt`, `CallsToolDeps.kt`, `CalendarToolDeps.kt` | Tool deps | `PrivacyModeManager`. |
| `app/src/main/kotlin/.../services/calls/CallPartyResolver.kt` | Calls | Privacy helper. |
| `app/src/main/kotlin/.../services/channel/EventChannelService.kt` | Event channel | `PrivacyToolGate`. Not the MCP server, but do not delete the service to remove privacy. |
| `app/src/main/kotlin/.../services/channel/listeners/NotificationEventListener.kt` | Notifications | Privacy helper. |
| `app/src/main/kotlin/.../data/repository/SettingsRepository.kt` and `SettingsRepositoryImpl.kt` | DataStore for port, bind, bearer | Remove tunnel and model keys listed below. Keep bearer, port, binding, oauth, https, storage, event channel. |
| `app/src/main/AndroidManifest.xml` | Component declarations | Remove `ArcTunnelEnrollService` (lines ~133–137, `android:name=".services.tunnel.arctunnel.ArcTunnelEnrollService"`, `foregroundServiceType=dataSync`). Keep `McpServerService` and `McpAccessibilityService`. |
| `app/src/debug/AndroidManifest.xml` | Debug receivers | Remove `E2E_ARC_TUNNEL_ENROLL`, `E2E_ARC_TUNNEL_QUERY`, `E2E_ARC_TUNNEL_CHAIN_PROBE` intent-filters if those actions move with the tunnel helpers. Keep E2E configure/start/stop. |
| `app/src/debug/.../E2EConfigReceiver.kt` | Debug receiver | Drop `TunnelManager` / `ArcTunnelEnrollment` imports and those actions. |
| `app/src/main/kotlin/.../ui/screens/ServerScreen.kt`, `ServerTabScreen.kt`, `MainScreen.kt`, `SettingsScreen.kt`, `ui/components/ConnectionInfoCard.kt`, `ui/viewmodels/MainViewModel.kt`, `RegisterViewModel.kt` | Server UI (core surface) | Remove tunnel status blocks. Do not delete these screens. |
| `Makefile` | Host build | Remove `compile-cloudflared`, `compile-ngrok-native`, and their prerequisites on `build` / `build-foss` / `build-release`. |
| `THIRD_PARTY_LICENSES.md`, `AboutLegalNoticesTest` | Notices | Drop cloudflared, ngrok-java, Ai4Privacy sections when binaries go. |
| `docs/agents/PROJECT.md`, `docs/guides/headless-setup.md` | Ops docs | Later: stop documenting Quick Tunnels / `libcloudflared.so`. Not a code delete. |

`TouchActionTools.kt` has no privacy or tunnel import. `McpAccessibilityService` has no tunnel or privacy import. Leave both files alone.

Bearer auth (`BearerTokenAuth` and the bearer DataStore keys) stays. Do not treat it as privacy-model baggage.

## 5. Gradle entries

`settings.gradle.kts`:

- `include(":privacy")` — remove only if U1 chooses whole-module deletion; otherwise keep and strip ONNX.
- `include(":privacy-benchmark")` — remove with the benchmark module.

`app/build.gradle.kts`:

- `implementation(files("../vendor/ngrok-java/ngrok-java/target/ngrok-java-1.2.0-SNAPSHOT.jar"))`
- `implementation(files("../vendor/ngrok-java/ngrok-java-native/target/ngrok-java-native-classes.jar"))`
- `testRuntimeOnly(files("../vendor/ngrok-java/ngrok-java-native/target/ngrok-java-native-host.jar"))`
- task input `ngrokAuthtokenSet` (skips `NgrokTunnelIntegrationTest` without `NGROK_AUTHTOKEN`)
- `implementation(libs.onnxruntime.android)`
- `implementation(project(":privacy"))` — same U1 choice as the include
- `jniLibs` / `useLegacyPackaging` block that packages `libcloudflared.so` — remove the cloudflared packaging, not unrelated jni

`privacy/build.gradle.kts`: `compileOnly(libs.onnxruntime.jvm)`, `testImplementation(libs.onnxruntime.jvm)`, `PRIVACY_MODEL_DIR` test input.

`privacy-benchmark/build.gradle.kts`: whole file goes with the module (`implementation(project(":privacy"))`, `implementation(libs.onnxruntime.jvm)`).

`gradle/libs.versions.toml`:

- `onnxruntime = "1.29.0"`, `onnxruntime-android`, `onnxruntime-jvm` — remove when no caller remains.
- **Keep** `okhttp`, `okhttp-mockwebserver3`, `okhttp-tls`, `ktor-client-okhttp`, `coil-network`. OkHttp is the Ktor client engine and is used by MCP integration tests and storage e2e, not only the tunnel HTTP/2 duplex. The comment in `app/build.gradle.kts` that OkHttp exists for the tunnel is incomplete. Do not drop the dependency as part of tunnel deletion.

## 6. Manifest entries

Delete:

- `app/src/main/AndroidManifest.xml`: service `ArcTunnelEnrollService` (`android:exported="false"`, `foregroundServiceType="dataSync"`).

Modify (filters only):

- `app/src/debug/AndroidManifest.xml`: E2E arc-tunnel actions `${applicationId}.E2E_ARC_TUNNEL_ENROLL`, `E2E_ARC_TUNNEL_QUERY`, `E2E_ARC_TUNNEL_CHAIN_PROBE` on `E2EConfigReceiver`.

No privacy-model `<service>` or `<provider>` was found. Model files live in app storage, not a manifest component.

Authorities `${applicationId}.shizuku` and `${applicationId}.androidx-startup` stay.

## 7. Settings keys

Remove from `SettingsRepositoryImpl` (and stop reading; old DataStore rows can remain harmlessly):

- `tunnel_local_port`
- `tunnel_enabled`
- `tunnel_provider`
- `ngrok_authtoken`
- `ngrok_domain`
- `cloudflare_tunnel_mode`
- `cloudflare_tunnel_token`
- `cloudflare_tunnel_extra_args`
- `tunnel_provider_migrated`
- `privacy_benchmark_estimate_seconds` (model benchmark only)
- `privacy_mode_card_home_dismissed` (home card for the model UI)

Arc-tunnel file `ArcTunnelSettingsImpl.kt` (delete the file with these keys):

- `arc_tunnel_base_address`
- `arc_tunnel_ct_check_enabled`
- `arc_tunnel_status_check_enabled`
- `arc_tunnel_edge_override`
- `arc_tunnel_trusted_ca_pem`

Keep (core): `port`, `binding_address`, `specific_bind_address`, `bearer_token`, `bearer_token_initialized`, `oauth_enabled`, `bearer_token_enabled`, `bearer_token_enabled_initialized`, `jwt_signing_secret`, `auto_start_on_boot`, `hide_from_recents`, `server_running`, `https_enabled`, `certificate_source`, `certificate_hostname`, `file_size_limit_mb`, `download_timeout_seconds`, `device_slug`, `authorized_storage_locations`, `builtin_location_permissions`, `event_channel_config`, `register_card_home_dismissed`, `auto_update_*`.

`privacy_mode_config`: only remove if the gate is deleted (U1). If tools keep a no-op gate, the key can go too. If deterministic detectors stay user-toggleable, keep the key.

`public_url_override`: see U3. Default recommendation is **keep**.

ADB extras on the core receiver, remove when handling is stripped: `tunnel_enabled`, `tunnel_provider`, `ngrok_authtoken`, `ngrok_domain`, `cloudflare_tunnel_mode`, `cloudflare_tunnel_token`, `cloudflare_tunnel_extra_args`, `arc_tunnel_*`.

## 8. UI pieces

Delete screens/blocks: `TunnelSettingsScreen`, `ArcTunnelSettingsSection`, `ArcTunnelRenewalBlock`, `ArcTunnelViewModel`, `ArcTunnelRenewalViewModel`, `PrivacySettingsScreen`, `PrivacyViewModel`, `PrivacyModeCard`.

Modify (strip rows, do not delete the file): `SettingsIndexScreen` (privacy + tunnel subtitles), `ServerScreen`, `ServerTabScreen`, `MainScreen`, `ConnectionInfoCard`, `MainViewModel`, `RegisterViewModel`, navigation routes that point at tunnel/privacy settings.

String keys to delete **together in every locale** once the UI is gone (translation checks require the key in all locales until then): `remote_access_*`, `settings_tunnel_subtitle`, `log_ngrok_*`, `log_tunnel_*`, `log_cloudflare_*`, `settings_privacy_*`, `log_privacy_*`. Locales that currently contain them include at least `values`, `values-ja`, `values-ru`, `values-it`, `values-zh-rTW`, `values-bn`, `values-zh-rCN`, `values-zh-rHK`, `values-pt`, `values-hi`, `values-es-419`, `values-te`, `values-fr`, `values-pt-rBR`, `values-ta`, `values-es`, `values-de`, `values-mr`, `values-ms`, `values-ko`. Do not delete a key from `values/` only.

## 9. Confirmed off the core path

- `vendor/ngrok-java`, `vendor/cloudflared`, `NgrokTunnelProvider`, `CloudflareTunnelProvider`, `ArcTunnel*` services, tunnel settings UI: no reference from `TouchActionTools` or `McpAccessibilityService`. The `/mcp` route does not depend on a tunnel being up. The extra loopback listener in `McpServer` is only for the tunnel process on localhost.
- ONNX weights and `PrivacyModelDownloader`: not in the APK and not called by accessibility or the touch tool. Screenshot capture does not import them.
- `:privacy-benchmark`: CLI module only. Not on the device server path.
- `privacy_benchmark_estimate_seconds`: UI/benchmark estimate only.

## 10. Uncertain — do not delete until checked at apply time

- **U1. Whole `:privacy` module vs model-only.** Node, screen, text, notification, contacts, calls, calendar, location, sharing, and app-management tools import `PrivacyToolGate` / `PrivacyModeManager`. Deleting `:privacy` without editing those files will not compile. Deterministic detectors and libphonenumber are separate from ONNX. Recommendation: delete ONNX/tokenizer/downloader/benchmark; replace the gate with a no-op (or keep detectors) so tool signatures stay.
- **U2. `PlaceholderSubstitutor` when privacy mode is off.** It is referenced from tool JSON even outside an obvious "model enabled" branch. Do not delete it until call sites are shown to be model-only.
- **U3. `public_url_override`.** May be a user-facing base URL for clients, not only a tunnel hostname. Keep unless every reader is tunnel UI.
- **U4. `OAuthHttpFetcher` → `ArcTunnelHttp`.** OAuth is core-adjacent (bearer/OAuth stays). The HTTP helper may be a general client that only lives under the tunnel package. Move it if OAuth still needs it; do not delete `OAuthHttpFetcher`.
- **U5. `ClientIpSource` → `TunnelClientAddresses`.** May classify client IPs for logs/auth when there is no tunnel. Modify `ClientIpSource` to drop the tunnel type; do not delete IP handling.
- **U6. Debug E2E enroll actions.** `E2EConfigReceiver` mixes core start/stop with tunnel enroll. Remove only the tunnel actions and helpers.
- **U7. Locale string deletion vs unused strings.** Translation tests fail if a key is removed from one locale and left in another. Remove keys from all `values*` in one change, or leave them unused.
- **U8. `AboutLegalNoticesTest` / `THIRD_PARTY_LICENSES.md`.** Notices name cloudflared, ngrok-java, Ai4Privacy. Update expectations in the same change that drops the binaries. Google Play services / ring / DB-IP entries are unrelated — keep those.
- **U9. `tunnel_local_port` vs MCP `port`.** Only `tunnel_local_port` is the extra localhost listener. `port` is the real MCP server port and stays.
- **U10. `NerCache` in `McpServerService`.** Cache is model-only, but the service is core. Remove the field; do not delete the service. Confirm no startup path requires a warm cache before the first tool call.

## 11. Explicitly out of scope for Phase 0

- Rebrand (already done this job): applicationId, label, intent actions.
- `RUN_ACTION`, `SafetyGateManager`, `TriggerSystem`, `DualLaneDispatcher`, `PhoneControlTools` — SPEC is truncated; do not invent them.
- Bearer token, OAuth enablement, Ktor server, accessibility service, screenshot service, touch tools.
- OkHttp / Ktor client artifacts.

## Applied

`:privacy` decision: pass-through seam. The whole `:privacy` and `:privacy-benchmark` modules are deleted (detectors were tied to the NER engine). `PrivacyToolGate` and `PlaceholderSubstitutor` stay in the app module as identity implementations: every method returns its input and `substituteStrict` does not refuse. `ProcessedTree` and `PiiCategory` moved with them so tool signatures still compile. Phase 1's `SafetyGateManager` replaces this seam. Compile stubs that are not persisted and not user-toggleable: `PrivacyModeConfig` (default `enabled = false`), `RedactionMode`, `PlaceholderFormat`, `PrivacyModeStatus`, `PrivacyModeManager`, `PseudonymStore`.

Kept because they are not tunnel-only:

- `public_url_override` — OAuth metadata, share links, the register card, and `AdbConfigHandler`.
- `Call.awaitCancellable` in `mcp/oauth/CancellableOkHttp.kt` — the OAuth HTTP fetcher. `ArcTunnelHttp` is deleted.
- `ClientIpSource` — socket peer only. Tunnel client types and header trust are gone. `of(config)` is always `SOCKET_PEER`.

`AccessibilityData` and `DispatcherQualifiers` lived only in `:privacy` and are restored under the app module. They are core types, not the model.

`ring` left `THIRD_PARTY_LICENSES.md` with the ngrok crate table. It is not bundled. Google Play services and DB-IP stay.
