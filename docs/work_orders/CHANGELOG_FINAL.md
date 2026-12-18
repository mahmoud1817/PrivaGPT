# PrivaGPT Final-Polish Execution Changelog (`CHANGELOG_FINAL.md`)

> Append each completed Work Order's 4-line entry below in strict dependency order (`WO-01` → `WO-02` → `WO-03` → `WO-04` → `WO-05`). Do not claim physical-device acceptance from host/JVM builds.

---


### WO-01 — Privacy Vault, Exported Surfaces & Cloud Destination Pinning
- **Fixed:** Removed destructive Vault plaintext fallback, added `FLAG_SECURE` + `ON_STOP` re-lock + `EXTRA_IS_SENSITIVE` clipboard & widget redaction, locked `SuperToolActivity` & `ProcessTextActivity` exported surfaces with per-install internal auth tokens, filtered/masked banking notifications, fixed `PrivaAccessibilityService` sensitive-field leaks & `dispatchSyncGesture` Main-thread deadlock, closed `ScreenTranslate` `CLOUD_IMAGE` null-bypass, added `FilesQa` `ONLINE` cloud disclosure/pinning + 48k preview & model-selection OOM guards, and disabled silent `OpenAiCompatibleClient` origin/Gemini-fallback rerouting with 8/12 MiB upload caps.
- **Tests:** Added/updated `PrivacyRedactorTest`, `VaultAndTrampolineSecurityTest`, `SmartNotificationEngineTest`, `OpenAiStreamTest`, `GeminiStudioEndpointTest`, and `FilesQaPrivacyAndBoundsTest` (all green).
- **Device-Pending:** Physical verification of Android Keystore lock/unlock recovery, Honor Launcher static shortcuts, and `FLAG_SECURE` recents masking on Honor Win RT & Infinix Smart 9.
