# Switchboard STEPS

- [x] Fork okkieokkals/android-remote-control-mcp, cloned here
- [x] 0a rebrand + Phase 0 plan + baseline build
- [x] 0b Phase 0: tunnels and privacy model removed; fossDebug assemble and unit tests pass (no adb install)
- [ ] BLOCKED: full spec text (4 Kotlin files) needed for Phase 1

- [x] 0a rebrand 99929797
- [x] 0b Phase 0 strip 261c264e (build+tests pass)
- [x] agy Phase 0 review; 0c review fixes 9452e332
- [x] Phase 0 install on phone; /mcp: no auth 401, bearer 200
- [ ] Phase 1 (unblocked: SPEC-FULL.md present). agy design done (agy-p1-design.log). Parallel Grok: p1a (gate) + p1b (triggers) in worktrees, then glue, agy review, device test.
- [x] Phase 1 merged + glue 8236f5fa (compose-test-app, e2e-tests removed; mcp/oauth kept, ~3.9 MB classes)
- [x] agy Phase 1 review; fixes 7eabb6fb (3449 tests, 0 failures)
- [ ] Phase 1 phone install + cycle_safety_mode test: phone not on adb at 01:0x
- [ ] Push to fork rejected: workflow scope missing (ci.yml changed in 8236f5fa)
- [x] Pushed main to fork (7eabb6fb) at 01:32
- [x] Phase 2: context bundler, dual-lane dispatcher, share sheet (3467 tests, 0 failures; fossDebug APK 144921838 bytes)
- [x] Phase 2 df54fbdd + notes c89002cd pushed; device smoke: actions run, no crash; delivery not tested (no PC URL/cloud key, accessibility off)
- [x] Phase 3: Switchboard UI tabs, settings, approvals feed, control assistant (3480 tests, 0 failures; fossDebug APK 145326454 bytes). Full ktlintCheck fails on pre-existing files; foss source-set ktlint passes. No device install. No push.
- [x] Phase 3 e87e08b6 + notes 8fa29fa7 pushed; smoke: assistant/cycle/push run, MainActivity opens, no crash; safety mode restored to READ_ONLY
- [x] Phase 4: Essential Key gestures, adb-setup script (3494 tests, 0 failures; fossDebug APK 145360158 bytes). Foss ktlint passes. Full ktlintCheck still fails on pre-existing files. shellcheck not installed. No device install. No push.
- [x] Final review fixes (agy); OAuth default off. fossDebug unit tests 3499, 0 failures. Foss ktlint passes. Geo db and mcp/oauth kept. No release signing, no full-repo ktlint, no Keystore. No device install. No push.
- [x] Phase 4 b2e20aea + notes fef43314
- [x] Final agy review (agy-final.log); fixes + OAuth default off 6380817a (3499 tests, 0 failures); geo db kept
- [ ] Final device install + smoke test: phone not on adb at 12:12
- [x] Final device install 6380817a (13:03) + smoke: slot essential_double -> assistant, cycle READ_ONLY<->ASK_FIRST only, ends READ_ONLY, /mcp 401/200, no crash
