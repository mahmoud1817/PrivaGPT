# PrivaGPT Final-Polish Execution Changelog (`CHANGELOG_FINAL.md`)

> Append each completed Work Order's 4-line entry below in strict dependency order (`WO-01` → `WO-02` → `WO-03` → `WO-04` → `WO-05`). Do not claim physical-device acceptance from host/JVM builds.

---


### WO-01 — Privacy Vault, Exported Surfaces & Cloud Destination Pinning
- **Fixed:** Removed destructive Vault plaintext fallback, added `FLAG_SECURE` + `ON_STOP` re-lock + `EXTRA_IS_SENSITIVE` clipboard & widget redaction, locked `SuperToolActivity` & `ProcessTextActivity` exported surfaces with per-install internal auth tokens, filtered/masked banking notifications, fixed `PrivaAccessibilityService` sensitive-field leaks & `dispatchSyncGesture` Main-thread deadlock, closed `ScreenTranslate` `CLOUD_IMAGE` null-bypass, added `FilesQa` `ONLINE` cloud disclosure/pinning + 48k preview & model-selection OOM guards, and disabled silent `OpenAiCompatibleClient` origin/Gemini-fallback rerouting with 8/12 MiB upload caps.
- **Tests:** Added/updated `PrivacyRedactorTest`, `VaultAndTrampolineSecurityTest`, `SmartNotificationEngineTest`, `OpenAiStreamTest`, `GeminiStudioEndpointTest`, and `FilesQaPrivacyAndBoundsTest` (all green).
- **Device-Pending:** Physical verification of Android Keystore lock/unlock recovery, Honor Launcher static shortcuts, and `FLAG_SECURE` recents masking on Honor Win RT & Infinix Smart 9.

### WO-02 — Shizuku Shell Safety, Preview Identity & Tool Governance
- **Fixed:** Eliminated `PrivaUserService.execSync()` >64 KiB pipe deadlock via concurrent bounded stdout draining, switched `OWN_PACKAGE` to `BuildConfig.APPLICATION_ID` for Preview `PROJECT_MEDIA` AppOps & sibling cleanup, hardened `ShellSanitizer` against quoted-placeholder breakout / `&<>` metacharacters / post-substitution commands / unsafe URI schemes, stopped Shizuku `blockedApp` banking `dumpUiXml()` fallthrough and `/data/local/tmp/privagpt_ui_dump.xml` persistence, redacted `tap_text` & `audit_logs` (capped to 500 rows), enforced mandatory `SHELL_TEMPLATE`/`INTENT_URI` approval in Chat & Orchestrator, paused all auto-exec tools on `PromptInjectionGuard` hits, blocked `run_shell` in Local-only mode, and stopped `AgentController.runSelfDiagnostics()` cloud traffic in `LOCAL_GGUF` mode.
- **Tests:** Updated `ShellSanitizerAndToolParserTest`, `HandoffAndRedirectPolicyTest`, `PromptInjectionAndSafetyTest`, and added `PrivaUserServiceAndApprovalGateTest` (all green).
- **Device-Pending:** Physical Shizuku `PROJECT_MEDIA` auto-grant and `uiautomator dump` cleanup verification on Honor Win RT running `com.privagpt.mobile.preview`.
