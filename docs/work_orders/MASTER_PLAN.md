# PrivaGPT Final-Polish Master Execution Plan (`MASTER_PLAN.md`)

> **Baseline:** Post-Preview `1.0.10` (`versionCode = 11`, `minSdk = 29`, `targetSdk = 36`)
> **Audit Corpus:** `docs/audit_map/01_local_ai_and_providers.md` through `05_superhub_ui_i18n_docs.md`
> **Discipline:** Final-Polish (Last 10–20%) — Zero cosmetic refactors, zero screen architecture rewrites, zero silent cloud fallbacks, zero package/version/permission drift.

---

## 1. Executive Triage Summary

| Severity Tier | Raw Count (Passes 1–5) | Accepted into `WO-01`..`WO-05` | Deferred to Backlog | Notes |
| --- | ---: | ---: | ---: | --- |
| **P0 (Blockers)** | **21** (`3+4+4+6+4`) | **21 / 21** (20 distinct fixes) | **0** | `P2-P0-4c` merges into `P1-P0-3` cloud pinning; `P1-P0-2` is masked on orchestrator turns by `ChatMemoryPolicy` but fixed on direct engine/provider paths. |
| **P1 (High)** | **49** (`10+9+10+10+10`) | **32** (29 distinct net-new P1s) | **17** (+5 refactor slices) | `P4-P1-6` is an exact duplicate of `P5-P0-2`; `P1-P1-9` & `P3-P1-2` merge into `P1-P0-3`. Accepted P1s strictly address crashes, 3 GB OOMs, privacy/security leaks, Android 14–16 FGS/exported failures, or R8/16 KiB release blockers. |
| **P2 (Medium/Polish)** | **41** (`8+8+9+8+8`) | **1** (`P4-P2-8` R8 rules) | **40** | `P4-P2-8` elevated with `P5-P1-6` to guarantee Release R8 minification safety across AIDL, JNI, LiteRT, Room, and Kotlinx Serialization. |
| **Total** | **111** | **54 raw** (**50 distinct fixes**) | **57 full** (+5 partial slices) | Partitioned across 5 atomic Work Orders (`8–13` production files each). |

---

## 2. Cross-Pass Overlaps, Contradictions & Nuances Resolved

1. **Cloud Origin Rerouting & Destination/Model Pinning (`P1-P0-3` + `P1-P1-9` + `P2-P0-4c` + `P3-P0-1` + `P3-P1-2` + `P4-P1-2`):**
   - *Resolution:* Fixed at the root transport/provider layer in **WO-01** (`OpenAiCompatibleClient.resolveEffectiveEndpoint()` stops rewriting `openrouter.ai` to Google/Groq at request time; `CloudOpenAiProvider` enforces origin invariance unconditionally and blocks silent `GEMINI_FALLBACK_MODEL` substitution), then reinforced with explicit disclosure + `expectedCloudBaseUrl`/`expectedCloudModel` pins in `FilesQaController` (**WO-01**), `PrivaAgentOrchestrator` & `ChatController` (**WO-02**), and `CircleToSearchOverlayService` (**WO-04**).
2. **`SuperToolActivity` `android:exported="true"` vs. HONOR Launcher Static Shortcuts (`P4-P1-6` = `P5-P0-2`):**
   - *Resolution:* Setting `android:exported="false"` would break static `<shortcut>` entries in `res/xml/shortcuts.xml` on OEM launchers (Honor MagicOS). Instead, **WO-01** keeps `exported="true"` for static shortcut compatibility, authenticates `EXTRA_DISPATCH_SHORTCUT` and privileged tool launches via a per-install secret token (`noBackupFilesDir/internal_activity_token`) attached by `SuperToolActivity.launch()` and `WidgetDataHelper`, and restricts unauthenticated external `EXTRA_OPEN_TOOL_ID` launches to the 3 static-shortcut IDs (`CIRCLE_TO_SEARCH`, `ASSISTANT_SHORTCUTS`, `WIDGETS_GALLERY`).
3. **Preview Package `OWN_PACKAGE` Attribution (`P2-P0-2` vs. `P4-P1-5`):**
   - *Resolution:* Pass 4 prose informally referred to `ScreenContextExtractor.OWN_PACKAGE`; direct source verification confirms `OWN_PACKAGE = "com.privagpt.mobile"` lives in `shizuku/PrivaUserService.kt:L338` (`grantSelfAppOps`, `cleanupStaleSiblings`, `PROTECTED_PREFIXES`). Fixed in **WO-02** using `BuildConfig.APPLICATION_ID`, while Manifest implicit action namespacing (`${applicationId}.ACTION_*`) is fixed in **WO-04**.
4. **`LocalChatContext` Elvis Drop vs. Orchestrator Memory Gate (`P1-P0-2` vs. Pass 2 §2.1):**
   - *Resolution:* `PrivaAgentOrchestrator` currently prevents `localChatContext` from coexisting with RAG/tools/screen via `ChatMemoryPolicy.eligible()`, masking the bug on orchestrator turns while leaving direct `LocalGgufProvider` / `LocalLlmEngine` / `LiteRtPromptPolicy` callers broken. **WO-03** fixes `ggufInputContext()` and `liteRtInput()` to share budget cleanly without relaxing `ChatMemoryPolicy`'s strict vault-isolation boundary.
5. **Pass 4 vs. Pass 5 R8 Numbering Cross-Reference (`P4-P0-6` vs. `P4-P2-8` / `P5-P1-6`):**
   - *Resolution:* Pass 5 prose cited `"Pass 4 P0-6"` for ProGuard/R8 rules; in Pass 4, `P4-P0-6` is actually `PrivaAccessibilityService.dispatchSyncGesture()` Main-thread deadlock and R8 is `P4-P2-8`. Both are accepted: `dispatchSyncGesture()` is fixed in **WO-01** (`PrivaAccessibilityService.kt`), and R8/ProGuard + `@Keep DelayedOpenReminder` is fixed in **WO-04**.
6. **Android 14 3 GB Entry Phone vs. PDF OCR (`P3-P1-5`):**
   - *Resolution:* `LocalPdfTextReader.kt:L31` enforces `Build.VERSION.SDK_INT >= 35` (Android 15+), so the 3 GB Android 14 test target (Infinix Smart 9) already exits cleanly without loading Tesseract. Rewriting `LocalPdfTextReader` for pre-API-35 PDF rendering before defense is frozen; **WO-05** hides PDF MIME selection on API < 35 in `FilesQaScreen` and documents the Android 15+ gate explicitly in `START-HERE-AR.md`.

---

## 3. Deduplicated Triage Table (All 21 P0 + 32 Accepted P1 + 1 Elevated P2)

### 3A. All 21 P0 Blockers (100% Accepted)

| # | Audit ID | Primary File(s) | Defect Summary | Cross-Pass Overlap / Nuance | Assigned WO |
| ---: | --- | --- | --- | --- | --- |
| 1 | `P1-P0-1` | `ai/local/LocalLlmEngine.kt` | `streamGenerate` blocking `LlamaBridge` JNI runs before `awaitClose`, making coroutine/timeout cancellation unreachable (`inferenceMutex` deadlock). | Paired with `P1-P1-7` (`cancelGeneration` guard). | **WO-03** |
| 2 | `P1-P0-2` | `ai/local/LocalChatContext.kt`, `LiteRtPromptPolicy.kt` | `localChatContext?.render(budget) ?: ordinaryContext` drops `contextBlock` and `compactLocalToolsBlock` whenever `localChatContext != null`. | Masked on orchestrator turns by `ChatMemoryPolicy`; real bug on direct provider calls. | **WO-03** |
| 3 | `P1-P0-3` | `ai/cloud/OpenAiCompatibleClient.kt`, `ai/provider/ProviderAdapters.kt` | `resolveEffectiveEndpoint()` silently rewrites OpenRouter URLs to Google/Groq; Google paths silently substitute/retry `GEMINI_FALLBACK_MODEL`. | Root cause of `P2-P0-4c`, `P3-P0-1`, `P3-P1-2`, `P4-P1-2`; merged with `P1-P1-9`. | **WO-01** |
| 4 | `P2-P0-1` | `shizuku/PrivaUserService.kt`, `domain/tools/ShellSanitizer.kt` | `execSync()` `waitFor()` before stdout drain deadlocks >64 KiB output; `ShellSanitizer` allows `'{{arg}}'` quote breakout, `&`/`<`/`>`, and pre-substitution-only checks. | Paired with `P2-P1-5` (`renderSafeUri` scheme allowlist). | **WO-02** |
| 5 | `P2-P0-2` | `shizuku/PrivaUserService.kt` | Hardcoded `OWN_PACKAGE = "com.privagpt.mobile"` breaks `grantSelfAppOps` (`PROJECT_MEDIA`), sibling cleanup, and self-stop guard on Preview (`com.privagpt.mobile.preview`). | Confirmed by `P4-P1-5` & Pass 5 §6B. | **WO-02** |
| 6 | `P2-P0-3` | `shizuku/ShizukuExecutor.kt`, `PrivaUserService.kt` | `captureFreshUiSnapshot()` falls through on `blockedApp` banking screens to `dumpUiXml()`; `/data/local/tmp/privagpt_ui_dump.xml` left on disk; `tap_text` uses `redactSensitive = false`. | Shizuku counterpart to `P4-P0-1` (Accessibility). | **WO-02** |
| 7 | `P2-P0-4` | `core/privacy/ToolPrivacyBoundary.kt`, `PromptInjectionGuard.kt`, `PrivaAgentOrchestrator.kt` | Builtin `run_shell` escapes Local-only mode; `PromptInjectionGuard` allows auto-exec of `browser_search`/`tap_text`/`launch_app` & case-sensitive tag escape; `runPrompt` omits `expectedCloudModel`. | `expectedCloudModel` sub-item joins `P1-P0-3` cluster. | **WO-02** |
| 8 | `P3-P0-1` | `features/filesqa/FilesQaController.kt` | `FilesQaMode.ONLINE` sends private document excerpts to Cloud without Cloud Disclosure or `expectedCloudBaseUrl` / `expectedCloudModel` pins. | Intersects `P1-P0-3`. | **WO-01** |
| 9 | `P3-P0-2` | `data/db/PrivaEntities.kt`, `PrivaDatabase.kt`, `PrivaDao.kt`, `ai/rag/HybridRagStore.kt` | `rag_chunks_fts` uses SQLite FTS4 `simple` tokenizer, breaking Arabic punctuation (`«»`، `،`، `؟`), tashkeel, Alef/Hamza folding, and bare-vs-`ال` recall on real SQLite (masked by `InMemoryRagDao`). | Verified against `check_ranked_fts.py` & `5.json`. | **WO-03** |
| 10 | `P3-P0-3` | `features/chat/ChatController.kt` | `ChatController` auto-executes `ToolKind.SHELL_TEMPLATE` and `INTENT_URI` without approval when `autoExecuteSafeTools = true`. | Unified with `P2-P1-5` (`PrivaAgentOrchestrator` `INTENT_URI` gate). | **WO-02** |
| 11 | `P3-P0-4` | `ai/rag/HybridRagStore.kt` | `initOptionalEmbeddingModel` / `LlamaBridge.embed` runs unsynchronized outside `inferenceMutex`, lacks RAM/trim guard, and zeroes mixed-dimension similarity. | Prevents 3 GB dual-GGUF native OOM & JNI race. | **WO-03** |
| 12 | `P4-P0-1` | `service/accessibility/PrivaAccessibilityService.kt`, `FloatingAssistantOverlayService.kt` | `readActiveEditableText()` and `tapText()` miss dump bypass sensitive-app/password redaction; `launchUniversalWriting()` launches even on `blockedApp`. | Accessibility side in **WO-01**; `FloatingAssistantOverlayService` in **WO-04**. | **WO-01 / WO-04** |
| 13 | `P4-P0-2` | `features/screentranslate/ScreenTranslateOverlayService.kt` | `CLOUD_IMAGE` checks `instance?.captureSnapshot()?.blockedApp != true`, evaluating `null != true` (`true`) when Accessibility is off, uploading unpreviewed banking screenshots. | Also omits `redactedCount > 0` and `expectedCloudModel`. | **WO-01** |
| 14 | `P4-P0-3` | `features/assistanttrigger/LiveVoiceAssistantService.kt` | `onStartCommand()` calls `endSession()`/`stopSelf()` before `startForeground()` on permission/channel checks, crashing with `ForegroundServiceDidNotStartInTimeException`. | Android 14–16 (`targetSdk = 36`) fatal FGS crash. | **WO-04** |
| 15 | `P4-P0-4` | `features/livesub/SubtitleFileEngine.kt` | `SubtitleInference.transcribe()` (`SubtitleBackend.API`) passes chat LLM `keys.apiModel` to `/audio/transcriptions`, failing with HTTP 400/404 across Live Subtitles, Video-SRT, and Interpreter. | Omit chat model ID so STT endpoint uses audio model. | **WO-03** |
| 16 | `P4-P0-5` | `ai/speech/SpeechToTextEngine.kt`, `features/livesub/LiveSubtitleService.kt` | `SpeechToTextEngine.transcribe()` silently uploads WAVs to Cloud Whisper even in `LOCAL_GGUF` mode; `WhisperBridge` native heap (75–500 MB) never freed on `LiveSubtitleService.onDestroy()`. | Offline guard in **WO-03**; `onDestroy` release in **WO-04**. | **WO-03 / WO-04** |
| 17 | `P4-P0-6` | `service/accessibility/PrivaAccessibilityService.kt` | `dispatchSyncGesture()` schedules `GestureResultCallback` on Main Looper while blocking Main Looper on `latch.await(2500ms)` (guaranteed 2.5s freeze + false `false`). | Fixed via dedicated background callback `HandlerThread`. | **WO-01** |
| 18 | `P5-P0-1` | `features/vault/EncryptedVaultScreen.kt`, `SuperToolActivity.kt` | Keystore error deletes vault & falls back to plaintext XML while claiming `"Saved with AES-256 ✓"`; copy omits `EXTRA_IS_SENSITIVE` (leaking to widget); lacks `FLAG_SECURE` & `ON_STOP` lock. | Intersects `P5-P1-1` (`WidgetDataHelper`). | **WO-01** |
| 19 | `P5-P0-2` | `features/superhub/SuperToolActivity.kt`, `WidgetDataHelper.kt` | `exported="true"` `SuperToolActivity` executes arbitrary `EXTRA_DISPATCH_SHORTCUT` (bypassing pause) and opens any internal screen via `EXTRA_OPEN_TOOL_ID`. | Exact duplicate of `P4-P1-6`. | **WO-01** |
| 20 | `P5-P0-3` | `features/writing/ProcessTextActivity.kt` | `exported="true"` accepts spoofed extras, reads stale unverified `ScreenContextBus` snapshot, sends unredacted screen/draft to Cloud AI, and runs blind Shizuku `input_text`. | Intersects `P4-P0-1`. | **WO-01** |
| 21 | `P5-P0-4` | `features/smartnotif/PrivaNotificationListenerService.kt`, `SmartNotificationEngine.kt`, `SmartNotificationScreen.kt` | Captures all banking/OTP notifications with zero blocked-package filter, leaves `item.title` unmasked, and sends full digest to Cloud AI on `"✨ AI Summary"`. | Intersects `P5-P1-1` (`WidgetDataHelper`). | **WO-01** |

### 3B. Selected High-Impact P1s (+1 Elevated P2) Accepted Under Final-Polish Gate

| Audit ID | Gate Category | Target File(s) | Surgical Fix Scope | Assigned WO |
| --- | --- | --- | --- | --- |
| `P1-P1-3` + `P1-P1-9` | 3 GB OOM + Security | `OpenAiCompatibleClient.kt` | Enforce `<= 8 MiB` image / `<= 12 MiB` WAV byte cap before `.readBytes()`; use `GeminiStudioEndpoint.isGoogleOrigin`; omit empty `Bearer `; `trySendBlocking` on errors. | **WO-01** |
| `P2-P1-6` | Privacy Leak | `PrivacyRedactor.kt` | Add Groq `gsk_[A-Za-z0-9_-]{16,}` to `API_TOKEN_REGEX`. | **WO-01** |
| `P3-P1-3` + `P3-P1-4` | 3 GB OOM | `FilesQaController.kt` | Cap `openDocumentPreview` to `48_000` chars with truncation banner; delete silent `discoveredModels.firstOrNull` auto-pick (`L390-L392`). | **WO-01** |
| `P4-P1-4` (inject slice) | Privacy/Security | `PrivaAccessibilityService.kt` | Block `inputTextIntoFocusedOrFirstEditable()` on `isSensitivePackage` and password/`isAccessibilityDataSensitive` nodes (protects `"💉 اكتب الرد بالخانة"`). | **WO-01** |
| `P4-P1-6` | Exported Surface | `SuperToolActivity.kt` | Deduplicated into `P5-P0-2`. | **WO-01** |
| `P5-P1-1` | Privacy Leak | `WidgetDataHelper.kt` | Honour `isClipboardMarkedSensitive`, `PrivacyFirewall.isBlocked()`, `PrivacyRedactor.redactText()`, and sensitive-package filtering in widget previews. | **WO-01** |
| `P2-P1-2` | Privacy Leak | `AgentController.kt` | Block `runSelfDiagnostics()` cloud ping in `LOCAL_GGUF` / Local-only mode; add 15s timeout & `runLock` tracking. | **WO-02** |
| `P2-P1-3` (ANR slice) | Main-Thread ANR | `ShizukuExecutor.kt` | Move `onServiceConnected` Binder/shell calls (`uid`, `grantSelfAppOps`, `pingLatencyUs`) off Main thread to `Dispatchers.IO`. | **WO-02** |
| `P2-P1-5` | Security + Audit | `ShellSanitizer.kt`, `PrivaAgentOrchestrator.kt` | Allowlist safe schemes in `renderSafeUri`; require confirmation for `INTENT_URI`; wrap Emergency Stop `logAudit` in `withContext(NonCancellable)`. | **WO-02** |
| `P2-P1-8` | Security/Privacy | `PrivaUserService.kt`, `ShizukuExecutor.kt` | Confine `captureScreenToFile` to `/data/local/tmp/privagpt_` or app cache dir; mark `input_text` clipboard fallback `EXTRA_IS_SENSITIVE` + clear. | **WO-02** |
| `P3-P1-2` | Privacy Pinning | `ChatController.kt` | Pass `expectedCloudModel` on non-document Cloud Chat and `prepareRetry` turns (merges with `P2-P0-4c`). | **WO-02** |
| `P3-P1-8` | Privacy Leak | `PrivaDao.kt`, `PrivaAgentOrchestrator.kt` | Redact `AuditLogEntity.detail` via `PrivacyRedactor.redactText` and cap `audit_logs` at `500` rows in `@Transaction`. | **WO-02** |
| `P1-P1-1` + `P1-P1-6` (cleanup slice) | Android 14–16 3 GB OOM | `LocalModelManager.kt` | Trigger `availRamMb <= 850` eviction at `TRIM_MEMORY_BACKGROUND` (`40`) on API 34+; add `newLiteRtInitialized` failure rollback & delete `cacheDir/gguf-saf/saf-*.gguf` on unload. | **WO-03** |
| `P1-P1-2` | Local AI Brick | `LiteRtLocalRuntime.kt`, `LocalModelManager.kt` | Extend LiteRT cancel drain timeout `5s -> 15s` and scope `poisonCause` to LiteRT-only so GGUF remains usable without app restart. | **WO-03** |
| `P1-P1-7` (local slice) | Concurrency Bug | `LocalLlmEngine.kt` | Route `cancelGeneration()` through `NativeGenerationGuard` active token instead of unguarded `nativeCancelGenerate()`. | **WO-03** |
| `P3-P1-7` | Binder Crash | `ChatSessionState.kt` | Cap `MAX_CHAT_DRAFT_LENGTH = 2_000` & total saved draft chars `<= 24_000` to prevent `TransactionTooLargeException` on `onSaveInstanceState`. | **WO-04** |
| `P4-P1-1` | Resource Leak | `ScreenTranslateOverlayService.kt` | Call `cleanupProjection()` in `CLOUD_IMAGE` `finally` block so `MediaProjection`/`VirtualDisplay`/`ImageReader` stop immediately after capture. | **WO-04** |
| `P4-P1-2` (Vision slice) | Privacy Leak | `CircleToSearchOverlayService.kt` | Require explicit cloud destination/model confirmation before `HYBRID -> CLOUD` Vision crop upload, passing `expectedCloudBaseUrl` + `expectedCloudModel`. | **WO-04** |
| `P4-P1-3` + `P4-P1-10` | Crash / Leak / Firewall | `LiveSubtitleService.kt`, `FloatingAssistantOverlayService.kt` | Guard `wm.addView` + destroy `OverlayComposeLifecycleOwner` on failure; clamp subtitle pill; update `audioLevel` on Main; move SRT export off Main behind `PrivacyFirewall.deny`. | **WO-04** |
| `P4-P1-5` | 16 KiB Release Build | `app/build.gradle.kts`, `AndroidManifest.xml` | Set `useLegacyPackaging = false` unconditionally for 16 KiB `.so` alignment; namespace custom implicit actions with `${applicationId}`. | **WO-04** |
| `P4-P1-8` + `P4-P1-9` | Android 14–16 FGS | 4 Overlay Services + `ShortcutDispatcher.kt` | Replace `context.startService(...ACTION_STOP)` with `context.stopService(...)`; route background `LIVE_SUBTITLES` shortcut via `SuperToolActivity`. | **WO-04** |
| `P5-P1-6` + `P4-P2-8` | R8 Release Build | `DelayedAppOpenScheduler.kt`, `app/proguard-rules.pro` | Add `@Keep` to `DelayedOpenReminder`; harden R8 rules for Room, Kotlinx Serialization `Companion.serializer()`, Shizuku AIDL, and JNI bridges. | **WO-04** |
| `P5-P1-9` | Activity Leak + UX | `ScreenPortalActivity.kt` | Clear `AgentExecutionMonitor` stop handler on `finally`/`onDestroy`; format errors with `PreferredAiMode.LOCAL_GGUF` instead of `activeAiMode`. | **WO-04** |
| `P1-P1-8` (consent slice) | Privacy Consent | `EngineController.kt` | Do not persist `keyStore.activeAiMode = CLOUD_OPENAI` / `HYBRID` before `acknowledgeCloudDisclosure()` completes. | **WO-05** |
| `P5-P1-5` | 3 GB OOM + Privacy UI | `ChatScreen.kt`, `ModelStatusBar.kt`, `FilesQaScreen.kt` | Enforce `ModelFit.WONT_FIT` warning before load; reflect `PrivacyFirewall.isBlocked()` Local-only state on image send, web chip, status bar, and `ONLINE` Files Q&A. | **WO-05** |
| `P5-P1-7` | Secret Leak | `MagicPortalScreen.kt` | Block indexing detected secrets (API keys/PANs/OTPs) into plaintext `HybridRagStore`; redirect secret saving to `SuperToolId.ENCRYPTED_VAULT`. | **WO-05** |
| `P5-P1-8` | Core UI Broken Action | `DashboardScreen.kt`, `FeatureLabScreen.kt`, `SuperToolsHubScreen.kt` | Launch manual in-app assistant buttons via `ShortcutDispatcher.MANUAL_ENTRY_COMPONENT` + `runCatching` so they work when system shortcuts are paused. | **WO-05** |

---

## 4. Explicit Freeze List (DO NOT TOUCH)

Executors running `WO-01`..`WO-05` **MUST NOT** modify or violate any item below:

1. **Identity, Signing & Manifest Invariants (`AGENTS.md`, `PLAN.md`, `START-HERE-AR.md`):**
   - Do **NOT** change `applicationId` (`com.privagpt.mobile` / `com.privagpt.mobile.preview`), `versionCode` (`11` / `1`), `versionName` (`1.0.10` / `1.0.0`), `minSdk` (`29`), `targetSdk` (`36`), signing configs, IME service component name, or `AppTabPolicy.kt` tab IDs (`[4, 0, 1, 2, 7]`).
   - Do **NOT** add any new `<uses-permission>` entries to `AndroidManifest.xml`.
   - Do **NOT** introduce any silent cloud fallback when a local GGUF, LiteRT, Whisper, or OCR operation fails.
2. **Exact Arabic UI Labels & Trigger Phrases (`AGENTS.md` Rule 10):**
   - Preserve all verified Arabic tab titles, status banners, abstention strings (`"لم أقدر أوثّق إجابة من المقاطع المحددة. راجع المصادر أو جرّب البحث في النص."`), launch-only triggers (`"افتح شات جي بي تي"`, `"افتح جيميناي"`), and overlay chip labels verbatim.
3. **Frozen Core Subsystems (Stable & Well-Tested — Zero Refactors Allowed):**
   - `core/security/SecureKeyStore.kt`, `CredentialStoreRecovery.kt`, `EndpointOriginPolicy.kt`, `GeminiStudioEndpoint.kt`, `ManualCloudModel.kt` (credential slot-rotation and origin isolation pass all tests — do not rewrite).
   - `core/privacy/PrivacyFirewall.kt`, `PlatformSpeechGate.kt`, `ai/provider/HybridPrivacyBoundary.kt`, `features/memory/ChatMemoryContext.kt`, `features/chat/StoredChatAttachment.kt`, `LocalRollingHistory.kt`.
   - `ai/orchestrator/ActionIntentClassifier.kt` & `domain/tools/CommandTriggerRegistry.kt` & `InstalledAppRegistry.kt` (backed by 36-case `BilingualEvaluationSuiteTest` — do not alter trigger heuristics).
   - `core/hardware/RamBoostManager.kt` & `HardwareProfiler.kt`.
   - `PrivaGptApplication.kt`, `MainActivity.kt`, `PrivaViewModel.kt` (do not alter startup DI graph or tab host).
   - `features/incall/` (`InAppCallActivity.kt`, `VoiceCallPage.kt`, `assets/voice_call.html/.js/.css` — SHA-256 pinned in `release-validation.md`!).
   - `features/filesqa/LocalPdfTextReader.kt`, `FilesQaDocumentParser.kt`, `FilesQaEvidence.kt`, `FilesQaExcerptWindow.kt`, `PdfOcrModels.kt`.
   - `features/keyboardtranslate/` (`TranslationKeyboardService.kt` and helpers).
4. **Frozen Secondary & Utility Modules (34 Utility Modules + Secondary Integrations):**
   - All 34 secondary utility packages under `features/` (`apitester`, `netdiag`, `photostudio`, `soundmeter`, `smartnotes`, `clipboard`, `expenses`, `focus`, `gpacalc`, `habits`, `macros`, `studyhub`, `sensors`, `appinspector`, `audioreader`, `batterylab`, `clipsanitizer`, `colorstudio`, `converter`, `devkit`, `docdiff`, `finance`, `imgcompress`, `markdown`, `passaudit`, `pdfkit`, `prayerhijri`, `qrstudio`, `scamshield`, `scisolver`, `speedreader`, `textcypher`, `worldclock`, `zipkit`) plus `features/directchat/`, `features/autoreply/`, `features/voicememo/`, `features/websearch/`.

---

## 5. Strict Execution & Dependency Order (`WO-01` → `WO-05`)

```text
[WO-01: Privacy, Vault, Exported Surfaces & Cloud Pinning]  (13 files)
        │  Establishes: SuperToolActivity internal-auth token API + CloudOpenAiProvider/OpenAiCompatibleClient strict origin & model enforcement
        ▼
[WO-02: Shizuku, Shell Sanitizer & Tool Governance]         (9 files)
        │  Consumes WO-01 cloud pins in PrivaAgentOrchestrator/ChatController; updates AuditDao before WO-03 Room v6 schema bump
        ▼
[WO-03: Local AI Concurrency, Memory & Arabic SQLite FTS4]  (10 files + 2 check scripts)
        │  Bumps PrivaDatabase v5 -> v6 (unicode61 + normalized Arabic FTS4); hardens SpeechToTextEngine.release() & offline guard
        ▼
[WO-04: Android 14–16 FGS, Resource Leaks & R8/16 KiB]      (12 files)
        │  Consumes WO-01 SuperToolActivity.launch & ScreenTranslate guard + WO-03 SpeechToTextEngine.release(); verifies R8 across WO-01..03
        ▼
[WO-05: Core UI State Guards, Arabic Polish & Docs Parity]  (8 code files + 4 docs)
           Aligns core screens with hardened backend policies and records final verified truth in README, START-HERE-AR, release-validation & CHANGELOG_FINAL
```

- **Why this order prevents cross-WO breakage:**
  1. `WO-01` defines `SuperToolActivity.attachInternalAuth` / `hasValidInternalAuth` and strict `CloudOpenAiProvider` origin/model invariants first, so `WO-02` (`PrivaAgentOrchestrator`, `ChatController`) and `WO-04` (`CircleToSearchOverlayService`, `ShortcutDispatcher`) compile and test against final signatures immediately.
  2. `WO-02` finishes its `PrivaDao.kt` (`AuditDao`) edits before `WO-03` modifies `RAG_FTS_RANK` in `PrivaDao.kt` and upgrades `PrivaDatabase` from `v5` to `v6` (regenerating `6.json`).
  3. `WO-03` finalizes `SpeechToTextEngine` offline/release semantics before `WO-04` wires `LiveSubtitleService.onDestroy()` to release native `WhisperBridge`, and `WO-04` runs `:app:assembleRelease` R8 verification *after* all new methods/annotations in `WO-01`..`WO-03` exist.
  4. `WO-05` runs last so UI state indicators and documentation (`README.md`, `START-HERE-AR.md`, `docs/plan/release-validation.md`, `CHANGELOG_FINAL.md`) reflect the exact verified post-fix codebase.

---

## 6. Deferred Backlog (Out-of-Scope P1 / P2 Items with 1-Line Rationale)

### 6A. Deferred P1 Items (17 Full + 5 Partial Refactor Slices)
- **`P1-P1-4` (`RamBoostManager` shell `OP:$p` gate & `am kill-all` in `SAFE_BLOAT`):** Optional Shizuku root-like optimizer; rewriting multi-command shell loops carries high regression risk before defense.
- **`P1-P1-5` (`LocalModelManager` hardcoded `gpuLayers = 0`):** Bundled `llamatik` runtime is verified stable on CPU-only (`gpuLayers = 0`); enabling Vulkan offload unverified on Entry/Mid SoCs risks native driver crashes (documented in WO-05).
- **`P1-P1-6` (partial: SAF LiteRT URI mtime re-caching & `takePersistableUriPermission` refactor):** `gguf-saf` temp cleanup and `newLiteRtInitialized` rollback are fixed in WO-03; rewriting SAF URI cache invalidation is deferred to avoid breaking existing imported models.
- **`P1-P1-7` (partial: `CloudOpenAiProvider.cancel()` active-`Call` set):** Flow collector cancellation already cancels the underlying OkHttp `Call` via `awaitClose`; adding cross-request call registries is unnecessary churn.
- **`P1-P1-8` (partial: `EngineController` Main-thread Keystore migration & old Whisper `.bin` pruning):** Cloud disclosure consent persistence is fixed in WO-05; async Keystore initialization refactor across `EngineController.init` is deferred to avoid startup race conditions.
- **`P1-P1-10` (`LocalReplyFilter` buffering non-thinking Qwen3 tokens until completion):** Affects streaming TTFT cosmetics only on non-thinking Qwen3 models; final replies remain accurate.
- **`P2-P1-1` & `P3-P1-1` (`ActionIntentClassifier.looksLikeActionRequest` omitting `QUESTION_BLOCKERS`):** Fails closed (never leaks data), whereas altering action-keyword heuristics risks regressions in the 36-case `BilingualEvaluationSuiteTest`.
- **`P2-P1-3` (partial: `ShizukuExecutor.runPrivilegedShell` returning `Result.success("EXIT(...")`):** Main-thread bind ANR is fixed in WO-02; changing `Result` failure semantics could break callers (`RamBoostManager`) that parse stdout markers.
- **`P2-P1-4` (`installedHintLine = ""` & Entry-tier `take(2)` tool DB-order truncation):** Prompt-engineering/tool-ranking enhancement rather than a crash, leak, or build blocker.
- **`P2-P1-7` (`SecureKeyStore` `MODE_MULTI_PROCESS` & Keystore transient error masking):** Cross-process IPC redesign (`ContentProvider`/file mirror) for settings is too invasive for final polish.
- **`P2-P1-9` (`AssistStructureExtractor` `verifiedWindows = false` & clickable `isEditable`):** `:core` `PrivaVoiceInteractionSession` disables system `AssistStructure` payloads by design; keeping `verifiedWindows = false` preserves strict window trust.
- **`P3-P1-5` (`LocalPdfTextReader` Android 15+ hard gate & Tesseract coexistence/cancel):** 3 GB Android 14 target already exits cleanly at `SDK_INT < 35`; pre-API-35 PDF rasterization is a feature expansion, so WO-05 documents Android 15+ clearly instead.
- **`P3-P1-6` (`PrivaGptApplication.onCreate` eager `AppContainer` initialization):** Cold-start optimization; altering multi-process `Application.onCreate` boot order right before defense is high-risk.
- **`P3-P1-9` (`FilesQaDocumentParser` 400-leaf JSON cap & DOCX regex/entity edge cases):** Rewriting DOCX parsing to `XmlPullParser` risks breaking verified `FilesQaDocumentParserTest` fixtures.
- **`P3-P1-10` (Duplicate PDF re-import & `addNote` job cancellation tracking):** Minor library deduplication UX polish with no crash or privacy impact.
- **`P4-P1-4` (partial: `AssistantPopupActivity` `ConfirmationRequired` inline Approve/Reject UI):** Sensitive-field injection guard is fixed in WO-01; adding a full `ToolApprovalQueue` UI inside the 1,171-line popup sheet is deferred (users approve actions in Main Chat / Agent Console).
- **`P4-P1-7` (`InAppCallActivity` WebSocket/WebRTC `PrivacyFirewall` trace & `turn:` warning):** `voice_call.*` assets have SHA-256 pins in `release-validation.md` and already enforce `PrivacyFirewall.enabled` Local-only blocking + `FLAG_SECURE`; documented in WO-05 instead of mutating pinned call assets.
- **`P5-P1-2` (`DirectChatScreen` Contacts query threading, reboot alarm persistence & voice confirmation):** Secondary integration module (`1,326` lines); frozen to avoid destabilizing WhatsApp draft automation and BroadcastReceivers.
- **`P5-P1-3` (`AutoReplyScreen` custom AI reply redaction & plaintext rule templates):** Secondary utility/integration screen outside core graduation defense journeys; documented in WO-05 privacy scope notes.
- **`P5-P1-4` (`VoiceMemoScreen` cloud summary routing, `"ar"` STT hardcoding & `.wav` orphan cleanup):** Secondary utility screen; frozen under final-polish scope discipline.
- **`P5-P1-10` (`PrivaQuickNoteWidgetProvider` & `PrivaCommandDeckWidgetProvider` tab button targets):** Minor optional Home Screen widget navigation polish (`MainActivity` still opens safely without crash).

### 6B. Deferred P2 Polish Items (40 Items; `P4-P2-8` Elevated to WO-04)
- **Pass 1 (`8` P2s):** `P1-P2-1` (`GgufHeaderParser` >4 KB string KV skip), `P1-P2-2` (`idleUnloadJob` atomic ref & SAF arch re-read), `P1-P2-3` (unused `formatByArchitecture` cleanup), `P1-P2-4` (`loadSelectedLocalModel` double-tap & `RELEASED` badge reset), `P1-P2-5` (`ToolCallParser` non-tool prose & empty-arg `rawJson`), `P1-P2-6` (SAF `.litertlm` Privacy Center tag), `P1-P2-7` (`GS` TPU regex & 32-bit cap label), `P1-P2-8` (secondary English runtime status strings) — *Deferred: low-risk polish/hygiene items that do not block stability, privacy, or release builds.*
- **Pass 2 (`8` P2s):** `P2-P2-1` (`UiAutomatorXmlParser` `disallow-doctype-decl`), `P2-P2-2` (`ToolArgValidator` `"NaN"`/`"Infinity"` guard), `P2-P2-3` (dead WhatsApp helpers in `PrivaAgentOrchestrator`), `P2-P2-4` (`SecureKeyStore` `.toSet()` defensive copy), `P2-P2-5` (`validateRequestTransport` query/fragment rejection), `P2-P2-6` (`ShizukuExecutor` duplicate `if/else` & `"Mode 3"` copy), `P2-P2-7` (`executePendingTool` acting indicator & `CommandTriggerRegistry` lock), `P2-P2-8` (secondary orchestrator/Shizuku English strings) — *Deferred: non-critical defense-in-depth and dead-code cleanup.*
- **Pass 3 (`9` P2s):** `P3-P2-1` (orphaned `USER` turn before `TAINTED_REPLY_MODE` in local history), `P3-P2-2` (empty `chat_sessions` rows & `getMessagesOnce` lookup), `P3-P2-3` (non-active session delete approval cleanup), `P3-P2-4` (`FilesQaController` outer catch `apiModel` label), `P3-P2-5` (`PrivacyCenterScreen` timestamps/confirm & `PersonalMemoryVaultScreen` Clear All), `P3-P2-6` (`ToolDao` SQL `id ASC` seed order), `P3-P2-7` (`MainActivity` Dashboard `SaveableStateProvider` & tab constants), `P3-P2-8` (`PdfOcrModels` process-level SHA-256 cache), `P3-P2-9` (`MigrationTestHelper` instrumented test suite; host SQLite migration check covered in WO-03) — *Deferred: minor UX/DB hygiene.*
- **Pass 4 (`7` P2s; `P4-P2-8` accepted in WO-04):** `P4-P2-1` (`file_paths.xml` subdirectory narrowing), `P4-P2-2` (3 scenario widgets `exported="false"` alignment), `P4-P2-3` (`shortcuts.xml` `scam_shield` ID rename), `P4-P2-4` (`TranslationKeyboardService` IO profile refresh & `onConfigurationChanged`), `P4-P2-5` (`captureScreenshotFile` internal lockscreen check), `P4-P2-6` (`CircleToSearch` immediate bitmap recycle), `P4-P2-7` (duplicate notification `PendingIntent` codes `301`/`302` & layout listener detach) — *Deferred: low-severity Manifest/overlay hygiene.*
- **Pass 5 (`8` P2s):** `P5-P2-1` (full bilingual rewrite of 13 secondary single-language screens — *only core Arabic flow strings are polished in WO-05*), `P5-P2-2` (secondary `startActivity` `runCatching` wrappers outside core Dashboard), `P5-P2-3` (`ToolStudioScreen` UI-side `INTENT_URI` preview validation — *runtime sanitizer validation is enforced in WO-02*), `P5-P2-4` (`WebSearchEngine` DDG scheme/body cap), `P5-P2-5` (dead `ScreenPortalActivity` constants & minor UI hygiene), `P5-P2-6` (secondary utility `SharedPreferences` encryption/retention), `P5-P2-7` (*merged into WO-05 `ChatScreen` `chat_web` Local-only guard*), `P5-P2-8` (*resolved in WO-05 documentation parity pass*).
