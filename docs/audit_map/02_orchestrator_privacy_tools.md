# Pass 2 Technical Audit Map — Orchestrator, Privacy, Security, Safety, Perception, Tools & Shizuku

> **Audit Scope:** Read-only inspection of `ai/orchestrator/`, `core/privacy/`, `core/security/`, `core/safety/`, `core/perception/`, `domain/tools/`, `features/agent/`, `shizuku/`, `aidl/com/privagpt/mobile/shizuku/`, plus 20 matching JVM unit tests under `app/src/test/java/com/privagpt/mobile/`.
> **Baseline:** Post-Preview 1.0.10 source snapshot (no production code, Gradle files, `reviewPlan.md`, or tests modified).
> **Inventory Totals:** 30 production files (29 `.kt` + 1 `.aidl`, ~5,856 lines) + 20 JVM unit tests + 0 instrumented (`androidTest`) tests for Pass 2 packages.

---

## 1. Module Inventory & Line-Range Map

### 1.1 Package Inventory Table

| File (under `app/src/main/java/com/privagpt/mobile/` unless noted) | Lines | Size | Primary Responsibility | Key Public / Internal Entry Points |
| --- | ---: | ---: | --- | --- |
| `ai/orchestrator/ActionIntentClassifier.kt` | 257 | 16.4 KB | Bilingual (AR/EN/Egyptian) action detector & deterministic single-shot tool router | `isUnsupportedTelegramMessageRequest`, `looksLikeActionRequest`, `tryFastDeterministicRoute` |
| `ai/orchestrator/AgentScreenSafety.kt` | 17 | 0.8 KB | Freshness (<20s), verified-window, non-blocked-app gate for `ScreenSnapshot` | `AgentScreenSafety.fresh(snapshot, now, blocked)` |
| **`ai/orchestrator/PrivaAgentOrchestrator.kt`** | **1,067** | **56.7 KB** | Central prompt runner, autonomous multi-step agent loop, tool validator/dispatcher, intents, WhatsApp draft, delayed open, audit logging | `activeProvider`, `supportsRoleVision`, `runPrompt`, `scrollVerifiedAssistantWindow`, `executeValidatedToolCall`, `runAutonomousAgent`, `handleDelayedOpenPrompt` |
| `ai/orchestrator/PromptAssemblyService.kt` | 70 | 3.7 KB | Pure system-prompt, untrusted-screen `contextBlock`, and multi-step `stepPrompt` formatter | `contextBlock`, `stepPrompt`, `systemPrompt` |
| `ai/orchestrator/RequestRoutingEngine.kt` | 48 | 2.3 KB | Pure routing predicates (role mode, RAG eligibility, tool eligibility, compact local tool filter) | `resolve`, `wantsRagNotes`, `wantsTools`, `filterCompactToolsForLocal` |
| `core/privacy/PlatformSpeechGate.kt` | 66 | 2.0 KB | Generation-leased race guard for Android platform speech & ActivityResult callbacks | `PlatformSpeechGate` (`begin`, `allows`, `dispatch`, `invalidate`, `policyChange`), `PlatformSpeechResult` |
| `core/privacy/PrivacyFirewall.kt` | 153 | 6.3 KB | Process-wide Local-only marker file (`noBackupFilesDir/priva_local_only`), `FileObserver`, OkHttp `PrivacyTransportInterceptor`, active-call cancellation | `initialize`, `isBlocked`, `setEnabled`, `buildClient`, `local`, `guard`, `deny`, `PrivacyTransportBlockedException`, `PrivacyTransportInterceptor` |
| `core/privacy/ToolPrivacyBoundary.kt` | 13 | 0.5 KB | Classifies tools requiring external handoff (blocked in Local-only mode) | `toolRequiresExternalHandoff(tool, kind)` |
| `core/security/CredentialStoreRecovery.kt` | 37 | 1.5 KB | Non-destructive Keystore invalidation classifier and confirmed slot-rotation protocol | `CredentialStorageStatus`, `credentialFailureStatus`, `CredentialStoreRecovery.afterConfirmation` |
| `core/security/EndpointOriginPolicy.kt` | 122 | 4.8 KB | Origin normalization (`scheme://host[:port]`), loopback-only cleartext HTTP policy, per-origin `OriginCredentialStore` | `normalizeOrigin`, `sanitizeApiKey`, `storageKeyForOrigin`, `isCleartextRemote`, `validateRequestTransport`, `OriginCredentialStore` |
| `core/security/GeminiStudioEndpoint.kt` | 25 | 1.1 KB | Google AI Studio OpenAI-compat URL validator & Gemini key prefix detector | `isGoogleOrigin`, `isGeminiKey`, `compatibilityBase` |
| `core/security/ManualCloudModel.kt` | 27 | 0.9 KB | User-managed per-origin cloud model ID switcher and Google prefix normalizer | `forProviderSwitch`, `normalize` |
| **`core/security/SecureKeyStore.kt`** | **482** | **21.5 KB** | Lazy Keystore-backed `EncryptedSharedPreferences` for API keys (slot rotation) + plain private `SharedPreferences` for settings + `:core` cross-process readers | `apiKey`, `getApiKeyForUrl`, `setApiKeyForUrl`, `clearApiKeyForUrl`, `retryCredentialStorage`, `startFreshCredentialStorage`, `configuredPresetOrigins`, role/tuning/privacy props, `readPrivacySettings`, `readAutoVoiceOnAssist` |
| `core/safety/AgentExecutionMonitor.kt` | 94 | 2.9 KB | Process-wide acting indicator `StateFlow` and 1-tap Emergency Stop callback holder | `registerStopHandler`, `startRun`, `updateStep`, `finishRun`, `triggerEmergencyStop` |
| `core/safety/ToolApprovalQueue.kt` | 84 | 3.5 KB | Process-memory consent ledger enforcing single-claim `(messageId, actionId)` approval transitions | `enqueue`, `claim`, `deny`, `finish`, `interrupt`, `isRunning`, `cancelPending`, `removeMessage`, `clear` |
| `core/perception/AssistStructureExtractor.kt` | 129 | 5.0 KB | Extracts bounded (<=90 nodes) redacted `ScreenSnapshot` from Android `AssistStructure` | `AssistStructureExtractor.extract(structure, redactSensitive, customBlockedPackages)` |
| `core/perception/PrivacyRedactor.kt` | 147 | 5.2 KB | Redacts passwords, OTPs, PANs, API tokens, sensitive packages, and clipboard sensitivity flag | `isPasswordInputType`, `isSensitivePackage`, `isClipboardMarkedSensitive`, `redactSnapshot`, `redactText` |
| `core/perception/PromptInjectionGuard.kt` | 107 | 4.7 KB | Wraps untrusted screen text in delimiters, scans EN/AR prompt-injection signals, lists `SENSITIVE_TOOLS` | `UNTRUSTED_SCREEN_POLICY`, `wrapUntrustedScreen`, `scanSnapshot`, `scanText`, `isSensitiveTool` |
| `core/perception/ScreenContextBus.kt` | 32 | 1.2 KB | In-process `StateFlow` holding latest `ScreenSnapshot` + `unavailableSnapshot()` helper | `latestSnapshot`, `publish`, `unavailableSnapshot` |
| `core/perception/ScreenNode.kt` | 116 | 3.9 KB | Serializable `ScreenSource`, `ScreenNode`, `ScreenSnapshot` with compact prompt, readable text, and structural fingerprint | `toCompactJson`, `toCompactAgentPrompt`, `toPlainReadableText`, `structuralFingerprint`, `fromJson` |
| `core/perception/UiAutomatorXmlParser.kt` | 93 | 3.9 KB | DOM parser for `uiautomator dump` XML returning redacted `ScreenSnapshot` (`SHIZUKU_UI_DUMP`) | `UiAutomatorXmlParser.parse(xml, redactSensitive, customBlockedPackages)` |
| **`domain/tools/CommandTriggerRegistry.kt`** | **444** | **20.7 KB** | Editable bilingual command-trigger rules (apps + built-in tasks) persisted in `PUBLIC_PREFS`, conflict detector & exact matcher | `currentRules`, `loadRules`, `saveRules`, `addOrUpdateRule`, `toggleRuleEnabled`, `deleteRule`, `resetToDefaults`, `parseTriggersInput`, `conflictingTriggers`, `appAliasesMap`, `matchCommand` |
| `domain/tools/InstalledAppRegistry.kt` | 403 | 18.2 KB | 30s-cached `PackageManager` launchable-app registry with Arabic consonant-skeleton & Levenshtein fuzzy resolution | `getInstalledApps`, `getPrioritizedEnumForPrompt`, `buildCompactAppHintLine`, `resolvePackage`, `resolveLaunchTarget`, `rankAppCandidates`, `normalizeAppQuery`, `arabicConsonantSkeleton` |
| `domain/tools/ShellSanitizer.kt` | 81 | 3.1 KB | `{{arg}}` placeholder extractor, template validator, POSIX single-quote renderer, URL-encoded Intent URI renderer | `extractPlaceholders`, `validateTemplate`, `renderSafeCommand`, `renderSafeUri` |
| `domain/tools/ToolArgValidator.kt` | 47 | 2.0 KB | Built-in `launch_app` alias canonicalizer + required-arg & float-to-integer validator | `canonicalizeBuiltinArgs`, `normalize` |
| `domain/tools/ToolRegistryRepository.kt` | 368 | 15.9 KB | Room `ToolDao` facade: seeds 18 built-in tools, custom tool CRUD, OpenAI JSON schema & compact local prompt builder | `ensureBuiltInsSeeded`, `applyConservativeSafetyDefaultsIfNeeded`, `getEnabledTools`, `createCustomTool`, `buildCompactToolPromptBlock`, `buildOpenAiToolsArray`, `decodeParams` |
| `features/agent/AgentController.kt` | 367 | 16.6 KB | Controller for OS Agent & Tool Studio: autonomous runs, `ToolApprovalQueue` claims, custom tool CRUD, self-diagnostics | `stopAgentRun`, `clearChatHistory`, `createCustomTool`, `executePendingTool`, `rejectPendingTool`, `sendAgentPrompt`, `runSelfDiagnostics` |
| `shizuku/PrivaUserService.kt` | 367 | 15.3 KB | `@Keep` Shizuku `uid=2000` `IPrivaUserService.Stub`: hidden-API `InputManagerGlobal` injection, shell/clipboard input, `am`/`pm`/`settings`/`appops`/`uiautomator`/`screencap` | `getUid`, `pingLatencyUs`, `tapNode`, `swipe`, `pressKey`, `inputText`, `launchApp`, `forceStopApp`, `setSystemSetting`, `grantSelfAppOps`, `dumpUiXml`, `captureScreenToFile`, `runShellCommand`, `destroy` |
| **`shizuku/ShizukuExecutor.kt`** | **552** | **25.7 KB** | Shizuku binder/permission/UserService manager + hybrid Accessibility-first / Shizuku-fallback executor | `refreshStatusAndAutoBind`, `requestPermissionOrBind`, `bindUserService`, `benchmarkRoundtripMs`, `grantSelfAppOps`, `captureFreshUiSnapshot`, `executeBuiltInTool`, `executeCustomShellTemplate`, `captureScreenFile`, `runPrivilegedShell`, `dispose` |
| `app/src/main/aidl/com/privagpt/mobile/shizuku/IPrivaUserService.aidl` | 18 | 0.6 KB | Binder AIDL interface for `PrivaUserService` (14 methods) | `IPrivaUserService` |

---

### 1.2 Section-by-Section Line-Range Maps for Large Files (>20 KB) & Core Hubs

#### `PrivaAgentOrchestrator.kt` (1,067 lines, 56.7 KB)
| Line Range | Section / Logic |
| --- | --- |
| `L73–L108` | `AgentLoopEvent` sealed hierarchy, `PrivaAgentOrchestrator` constructor, `activeProvider()`, `supportsRoleVision()` |
| `L110–L158` | `runPrompt()` preamble: `RequestRoutingEngine.resolve()`, `ChatMemoryPolicy.eligible()` fail-closed gate for `chatMemory`/`rollingContext`, provider selection |
| `L159–L247` | RAG query (`topK = 2/3`), `wantsTools` + `filterCompactToolsForLocal`, `effectiveHistory` stateless reset, `PromptAssemblyService` calls, `installedEnum` + hardcoded empty `installedHintLine = ""` (`L205`), `ProviderRequest` dispatch (**omits `expectedCloudModel`**), `limitToolCalls` filter |
| `L249–L267` | `scrollVerifiedAssistantWindow()`: floating assistant safe-scroll via `PrivaAccessibilityService` + audit log |
| `L269–L335` | `executeValidatedToolCall()`: tool registry & enabled check, `requiresConfirmation` guard, `ToolArgValidator.normalize()`, `toolRequiresExternalHandoff()` Local-only gate, dispatch to builtin / Shizuku / `SHELL_TEMPLATE` / `INTENT_URI`, audit log |
| `L337–L420` | `runAutonomousAgent()` setup: `AiAppLaunchOnly` guard, `AgentExecutionMonitor.startRun()`, fast deterministic pre-router (`ActionIntentClassifier.tryFastDeterministicRoute`) |
| `L421–L581` | Multi-step agent loop (`1..stepCap`): live/initial `AgentScreenSafety.fresh()` check, `CLOUD_OPENAI` screen block, `PromptInjectionGuard.scanSnapshot()`, `withTimeout` `runPrompt()`, `read_screen` guard, `canAutoExecute` & `ConfirmationRequired`, `executeValidatedToolCall`, `CancellationException` audit attempt (missing `NonCancellable`), `finally { finishRun() }` |
| `L583–L606` | `captureLiveSnapshot()` (`PrivaAccessibilityService` verified windows + `PrivacyFirewall.guard`), `formatStepHistory()`, `settleDelayMs()` |
| `L607–L685` | `executeBuiltinIntentOrMacro()` (`browser_search`, `youtube_search`, `open_url`, `whatsapp_message`, `launch_app`, `wait`, `read_screen`) & `executeYouTubeSearch()` |
| `L686–L718` | `handleDelayedOpenPrompt()`: schedules delayed app-open notification via `DelayedAppOpenScheduler` |
| `L720–L879` | `executeSmartLaunchApp()`: `assistant:*` overlays/services, `tool:*` SuperTools, `settings:*`, generic browser, `InstalledAppRegistry` + `ShizukuExecutor` fallback |
| `L881–L965` | `executeWhatsAppMacro()` (draft-only via `WhatsAppAutomationManager` + `DirectChatEngine`) + **dead private helpers** `waitForForegroundPackage` (`L912`), `resolvePhoneNumber` (`L924`), `normalizePhoneForWhatsApp` (`L958`) |
| `L967–L1067` | Browser/package helpers, `blockedExternalHandoff()`, `launchUriWithBrowserPreference()`, `executeIntentTemplate()`, `logAudit()`, `companion object` (`MAX_AGENT_ACTIONS = 12`, `INSTANT_TERMINAL_TOOLS`) |

#### `ShizukuExecutor.kt` (552 lines, 25.7 KB)
| Line Range | Section / Logic |
| --- | --- |
| `L27–L61` | `ShizukuUiState`, `ToolExecutionResult`, `userServiceArgs` (`daemon=false`, `processNameSuffix="privagpt_user_service"`) |
| `L62–L124` | `serviceConnection` (Main-thread Binder IPC in `onServiceConnected`), Shizuku binder/permission listeners, `init` registration |
| `L125–L195` | `refreshStatusAndAutoBind()`, `requestPermissionOrBind()` (duplicate if/else), `bindUserService()`, `benchmarkRoundtripMs()`, `grantSelfAppOps()` |
| `L197–L224` | `captureFreshUiSnapshot()`: Accessibility fast path (misses `blockedApp` short-circuit) → Shizuku `dumpUiXml()` fallback |
| `L226–L329` | `executeBuiltInTool()` Accessibility-first fast path (`tap_text`, `tap_node`, `swipe`, `input_text`, `scroll`, `back`, `home`, `press_key`) & unbound `svc == null` failure |
| `L331–L474` | `executeBuiltInTool()` Shizuku fallback (`tap_text` with `redactSensitive = false` at `L339`, `tap_node`, `swipe`, `input_text` + clipboard paste, `scroll`, `back`, `home`, `press_key`, `launch_app`, `force_stop_app`, `set_system_setting`, `run_shell`) |
| `L476–L552` | `executeCustomShellTemplate()`, `captureScreenFile()`, `runPrivilegedShell()` (treats `EXIT(...)` as `Result.success`), `isShizukuAppInstalled()`, `dispose()` |

#### `SecureKeyStore.kt` (482 lines, 21.5 KB)
| Line Range | Section / Logic |
| --- | --- |
| `L24–L48` | `ApiPreset` enum (OpenRouter, Gemini AI Studio, OpenAI, Groq, Local Ollama) |
| `L57–L140` | Plain `PUBLIC_PREFS`, lazy encrypted slot selection (`noBackupFilesDir/api_credentials.active`), `buildEncrypted()`, `openStore()` (legacy migration), `discardHandle()`, `markCredentialError()`, `retryCredentialStorage()` |
| `L142–L181` | `startFreshCredentialStorage(confirmed)`: main-process check, `FileChannel.lock()`, `CredentialStoreRecovery`, atomic slot pointer move |
| `L183–L262` | `apiKey` (delegates to `getApiKeyForUrl(apiBaseUrl)`), `getApiKeyForUrl()` / `setApiKeyForUrl()` (in-memory `cachedKeysByOrigin`), `hasApiKeyForUrl`, `clearApiKeyForUrl`, `configuredPresetOrigins`, per-origin saved model IDs |
| `L264–L433` | Non-secret settings in `PUBLIC_PREFS`: AI mode, URL/model, role models, SAF models, tuning, subtitle/call languages, agent/privacy flags, cloud acknowledgments, speech prefs |
| `L434–L481` | Keys & `:core` cross-process readers (`readPrivacySettings`, `readAutoVoiceOnAssist` using deprecated `MODE_MULTI_PROCESS`) |

#### `CommandTriggerRegistry.kt` (444 lines, 20.7 KB)
| Line Range | Section / Logic |
| --- | --- |
| `L13–L61` | `TriggerTargetType`, `CommandTriggerRule`, `BuiltinTaskOption`, task target constants |
| `L62–L255` | `BUILTIN_TASK_OPTIONS` (12 editor options) & `DEFAULT_RULES` (13 default bilingual rules) |
| `L257–L333` | `PUBLIC_PREFS` persistence (`currentRules`, `loadRules`, `saveRules`, `addOrUpdateRule`, `toggleRuleEnabled`, `deleteRule`, `resetToDefaults`, `parseTriggersInput`) |
| `L334–L371` | `conflictingTriggers()`, `configuredAppAliasKeys()`, `appAliasesMap()` (disambiguates custom vs default) |
| `L373–L444` | Reference-cached `TriggerIndex`, Arabic/English lead-verb & politeness stripping, `matchCommand()` |

#### Key Mid-Sized Hubs (<20 KB)
- **`PrivaUserService.kt` (367 lines):** `L28–L55` constructors + `cleanupStaleSiblings()` (hardcoded package); `L60–L96` `InputManagerGlobal`/`InputManager` reflection; `L102–L216` `tapNode`, `swipe`, `pressKey`, `inputText`, `IClipboard` Binder reflection; `L218–L298` `launchApp`, `forceStopApp`, `setSystemSetting`, `grantSelfAppOps` (hardcoded `OWN_PACKAGE`), `dumpUiXml`, `captureScreenToFile`, `runShellCommand`; `L304–L366` guardrails & deadlocking `execSync()`.
- **`AgentController.kt` (367 lines):** `L64–L105` `ToolApprovalQueue` + `combine` flows, `stopAgentRun()`, `clearChatHistory()`; `L107–L176` tool CRUD & serialized `executePendingTool()`/`rejectPendingTool()`; `L178–L291` `sendAgentPrompt()` driving `orchestrator.runAutonomousAgent()`; `L293–L360` `runSelfDiagnostics()`.
- **`ToolRegistryRepository.kt` (368 lines):** `L31–L56` seeding, `applyConservativeSafetyDefaultsIfNeeded`, tier-capped `getEnabledTools()`; `L58–L103` custom tool CRUD; `L105–L159` compact prompt & OpenAI JSON schema builders; `L165–L366` 18 `BUILT_IN_TOOLS`.

---

## 2. Data, State & Lifecycle Flow

### 2.1 Execution Pipelines & Pass 1 Intersections

1. **Prompt & Context Assembly (`PrivaAgentOrchestrator` + `PromptAssemblyService` — Pass 1 Intersection #1):**
   ```text
   Caller (ChatController / AgentController / FilesQaController)
     └─► PrivaAgentOrchestrator.runPrompt(...)
           ├─ RequestRoutingEngine.resolve(requestedMode, modelRole, hasAssignedLocal)
           ├─ If (chatMemory != null || rollingContext != null):
           │    ├─ ChatMemoryPolicy.eligible(optedIn=true, mode, isAction, hasExternalContext)
           │    │    [BUG: looksLikeActionRequest() lacks QUESTION_BLOCKERS -> fails normal Q&A on phone/tech words!]
           │    └─ Pins direct LocalGgufProvider (never Hybrid/Cloud) + builds LocalChatContext
           ├─ RAG query (if wantsRagNotes) -> PromptAssemblyService.contextBlock(ragContext, screen?.toCompactAgentPrompt())
           ├─ Tools (if wantsTools) -> ToolRegistryRepository.getEnabledTools(enforceTierCap=isLocalPrimary)
           │    └─ [BUG: Entry tier cap=2 truncates 16 tools in DB order before filterCompactToolsForLocal!]
           │    └─ [BUG: installedHintLine = "" hardcoded at L205 while systemPrompt says "only launch listed apps"!]
           ├─ effectiveHistory = emptyList() if (isLocalPrimary && resetContextBeforeRun && !preserveExplicitHistory) else history
           └─ provider.streamGenerate(ProviderRequest(..., expectedCloudBaseUrl, expectedCloudModel = [OMITTED!]))
                └─ Event filter: event.limitToolCalls(allowedToolNames)
   ```
   *Pass 1 Cross-Check:* Because `PrivaAgentOrchestrator` enforces `ChatMemoryPolicy.eligible()` (`includeTools=false`, `includeRag=false`, `screenSnapshot=null`) before setting `localChatContext`, today's orchestrator prevents `localChatContext` and `contextBlock`/`compactLocalToolsBlock` from coexisting on that path; however, the Pass 1 bug in `LocalChatContext.kt:L39` / `LiteRtPromptPolicy.kt:L12` remains an unguarded latent trap for any direct provider call, AND `runPrompt()`'s omission of `expectedCloudModel` actively leaves orchestrator cloud turns exposed to Pass 1's `resolveEffectiveEndpoint()` silent origin switch.

2. **Autonomous Agent, Approval Queue & Tool Execution:**
   ```text
   AgentController.sendAgentPrompt() [runLock + activePromptJob]
     ├─ AgentExecutionMonitor.registerStopHandler { stopAgentRun() }
     └─► PrivaAgentOrchestrator.runAutonomousAgent() [Dispatchers.IO]
           ├─ AiAppLaunchOnly check -> fast return
           ├─ Optional fast deterministic route (ActionIntentClassifier) -> ConfirmationRequired OR executeValidatedToolCall
           └─ Step loop (1..stepCap):
                ├─ captureLiveSnapshot() (PrivaAccessibilityService verified windows) OR AgentScreenSafety.fresh(initialSnapshot)
                ├─ Rejects CLOUD_OPENAI if currentSnapshot != null
                ├─ PromptInjectionGuard.scanSnapshot(currentSnapshot)
                ├─ withTimeout(120s local / 45s cloud) { runPrompt(...) }
                ├─ canAutoExecute = autoExecuteSafeTools && !blockedByInjectionGuard && enabled && !requiresConfirmation && kind != SHELL_TEMPLATE
                │    └─ [GAP: SENSITIVE_TOOLS omits browser_search/youtube_search/tap_text/tap_node/launch_app/INTENT_URI]
                ├─ If !canAutoExecute -> ConfirmationRequired -> AgentController enqueues into ToolApprovalQueue
                │    └─ User tap -> AgentController.executePendingTool() -> approvals.claim() -> actionExecution Mutex -> executeValidatedToolCall(bypassConfirmation=true)
                └─ executeValidatedToolCall():
                     ├─ Registry lookup -> enabled -> confirmation -> ToolArgValidator.normalize()
                     ├─ toolRequiresExternalHandoff() && PrivacyFirewall.deny()  [GAP: misses builtin run_shell!]
                     ├─ BUILTIN -> executeBuiltinIntentOrMacro() ?: shizukuExecutor.executeBuiltInTool()
                     ├─ SHELL_TEMPLATE -> shizukuExecutor.executeCustomShellTemplate() -> ShellSanitizer -> PrivaUserService.runShellCommand()
                     └─ INTENT_URI -> executeIntentTemplate() -> ShellSanitizer.renderSafeUri() -> ACTION_VIEW Intent
   ```

3. **Privacy & Credential Boundary (`PrivacyFirewall` + `EndpointOriginPolicy` + `SecureKeyStore` — Pass 1 Intersection #2):**
   - `PrivacyFirewall` persists Local-only state via existence of `noBackupFilesDir/priva_local_only`, watched across processes by `FileObserver`, cancelling all registered `WeakHashMap<OkHttpClient, Unit>` dispatchers on enable.
   - `SecureKeyStore` stores non-secret settings in plain `privagpt_settings` and API keys in lazy `EncryptedSharedPreferences` keyed by `SHA-256(normalizeOrigin(url))[:24]`, with atomic slot-pointer rotation (`noBackupFilesDir/api_credentials.active`) on `KeyPermanentlyInvalidatedException`.

### 2.2 Concurrency Primitives & Lifecycle

| Component | Concurrency / IPC Primitives | Risk / Lifecycle Notes |
| --- | --- | --- |
| `PrivaAgentOrchestrator` | `flow { ... }.flowOn(Dispatchers.IO)`, `withTimeout(120s/45s)` | `catch (CancellationException)` calls `suspend fun logAudit()` without `NonCancellable` (drops abort audit). |
| `AgentController` | `runLock` (`Any`), `actionExecution` (`Mutex`), `activePromptJob`, `actionJobs: MutableMap`, `@Volatile agentRunSeq`, `AtomicLong(entryIdSeq)`, `ToolApprovalQueue` | `runSelfDiagnostics()` runs outside `runLock`/`activePromptJob` (unstoppable, no timeout). `executePendingTool()` runs outside `AgentExecutionMonitor`. |
| `ToolApprovalQueue` | `synchronized(mutex)` + `MutableStateFlow`, monotonic `nextActionId` (never reset on `clear()`) | Clean atomic single-claim state machine (`PENDING -> RUNNING -> COMPLETED/INTERRUPTED`). |
| `PrivacyFirewall` | `synchronized(lock)`, `@Volatile marker/sink`, `FileObserver`, `WeakHashMap<OkHttpClient, Unit>`, `PlatformSpeechGate` (`synchronized(lock)`) | `refreshLocked()` invokes `dispatcher.cancelAll()` while holding `lock`; fail-closed if `marker == null`. |
| `SecureKeyStore` | `synchronized(credentialLock)`, `FileChannel.lock()` (`api_credentials.recovery.lock`), `@Synchronized` on SAF helpers only | `MODE_MULTI_PROCESS` (`L472, L478`) is unreliable across `:core` and main processes; `customBlockedPackages`/`acknowledgedCloudProviders` unsynchronized. |
| `ShizukuExecutor` & `PrivaUserService` | `Shizuku` Binder listeners, `ServiceConnection`, `@Volatile userService`, `Dispatchers.IO`, `ProcessBuilder("sh", "-c", ...)` | `onServiceConnected()` executes blocking Binder + shell IPC on Main thread; `execSync()` deadlocks on >64 KiB stdout; `dispose()` unused. |
| `InstalledAppRegistry` & `CommandTriggerRegistry` | `@Volatile` caches (`cachedApps`, `lastScanMs`, `cachedRules`, `matchIndex`) | `CommandTriggerRegistry` read-modify-write on prefs is unsynchronized. |

### 2.3 Cross-Subsystem Dependencies

- **External callers into Pass 2:** `PrivaGptApplication`, `MainActivity`, `PrivaViewModel`, `ChatController`, `ChatScreen`, `FilesQaController`, `OpenAiCompatibleClient`, `LocalModelManager`, `ModelDownloadManager`, `ProviderAdapters`, `HybridPrivacyBoundary`, `RamBoostManager`, `EngineController`, `InAppSpeechController`, `SpeechToTextEngine`, `FastTranslationRouter`, `PrivacyCenterScreen`, `PrivaAccessibilityService`, `PrivaVoiceInteractionSession`, `FloatingAssistantOverlayService`, `CircleToSearchOverlayService`, `ScreenTranslateOverlayService`, `ScreenPortalActivity`, `MagicPortalScreen`, `ProcessTextActivity`, `InAppCallActivity`, `WebSearchEngine`, `ApiHttpTesterScreen`, `NetworkDiagScreen`, `AutoReplyScreen`, `SmartNotesScreen`, `AssistantShortcutsScreen`, `CommandTriggerEditor`, `FloatingScreenRequest`, `ShortcutDispatcher`, `WidgetDataHelper`.
- **External dependencies called by Pass 2:** `ai/common/` (`AiStreamEvent`, `ToolCallRequest`, `ModelRole`, `ReplyLanguageCleaner`), `ai/local/` (`LocalChatContext`, `LocalModelManager`), `ai/cloud/` (`OpenAiCompatibleClient`), `ai/provider/` (`AiProvider`, `CloudOpenAiProvider`, `LocalGgufProvider`, `HybridRouteExplanation`), `ai/rag/` (`HybridRagStore`), `core/hardware/` (`HardwareProfile`, `PreferredAiMode`), `data/db/` (`AuditDao`, `ToolDao`, `ToolEntity`, `ToolKind`), `features/chat/` (`AiAppLaunchOnly`, `AiAppLauncher`, `ChatErrorFormatter`), `features/directchat/` (`WhatsAppAutomationManager`, `DirectChatEngine`), `features/memory/` (`ChatMemoryContext`, `ChatMemoryPolicy`), `features/taskplanner/` (`DelayedOpenRequest`, `DelayedAppOpenScheduler`), `features/superhub/` (`SuperToolActivity`, `SuperToolId`), `service/` (`PrivaAccessibilityService`, `FloatingAssistantOverlayService`, `CircleToSearchOverlayService`, `ScreenTranslateOverlayService`, `LiveSubtitleService`), `rikka.shizuku.Shizuku`.

---

## 3. Deep Defect & Gap Findings (Categorized by Severity)

### P0 — Blockers

- **[P0-Blocker] `PrivaUserService.execSync` pipe-buffer deadlock & `ShellSanitizer` / `PrivaUserService` `uid=2000` command injection and guardrail bypasses**
  - **Location:** `app/src/main/java/com/privagpt/mobile/shizuku/PrivaUserService.kt:L290-L334, L357-L365`, `app/src/main/java/com/privagpt/mobile/domain/tools/ShellSanitizer.kt:L14-L61`
  - **What actually happens:**
    1. `PrivaUserService.execSync()` (`L324–L329`) calls `process.waitFor(timeoutMs)` **before** reading `process.inputStream`. On Android/Linux, any command writing >64 KiB to stdout/stderr (e.g., `dumpsys package`, `pm list packages`, `cat /data/local/tmp/privagpt_ui_dump.xml` on dense UIs) blocks on the full pipe until `timeoutMs` expires and `destroyForcibly()` kills it.
    2. `ShellSanitizer.renderSafeCommand()` (`L14, L49–L58`) does not block `&`, `<`, `>`, or NUL, and wraps `{{key}}` in `'...'` without checking whether the template already quotes `{{key}}` (e.g., `echo '{{msg}}'` with `msg = "a' & id #"` breaks out of single quotes and runs `& id #` as `uid=2000`).
    3. `ShellSanitizer.validateTemplate()` (`L35–L38`) validates only the pre-substitution template via naive substring checks and never validates the rendered command; `PrivaUserService.isDangerousCommand()` (`L309–L317`) uses the same brittle substring list (trivially bypassed by `pm  disable`, `cmd package uninstall`, `rm -r -f /data`, or `pm {{op}} {{pkg}}`).
  - **Failure scenario / Risk:** Silent timeouts on real-world Shizuku commands (`RamBoostManager` fallback, `dumpUiXml`, custom shell tools); arbitrary `uid=2000` shell command injection via custom `SHELL_TEMPLATE` tools or prompt-manipulated arguments.
  - **Minimal safe fix direction:** In `execSync()`, drain `process.inputStream` on a reader thread (with a bounded max buffer, e.g., 512 KiB) concurrently with `waitFor()`; in `ShellSanitizer`, forbid quotes around `{{key}}` in templates, block `&`/`<`/`>`/NUL in args, and run normalized-whitespace guardrail checks on the final rendered command as well as inside `PrivaUserService`.

- **[P0-Blocker] `PrivaUserService` hardcodes `OWN_PACKAGE = "com.privagpt.mobile"`, permanently breaking `grantSelfAppOps` (`PROJECT_MEDIA`) and sibling cleanup on Preview builds (`com.privagpt.mobile.preview`)**
  - **Location:** `app/src/main/java/com/privagpt/mobile/shizuku/PrivaUserService.kt:L45, L256-L265, L338, L346-L355`, `app/src/main/java/com/privagpt/mobile/shizuku/ShizukuExecutor.kt:L67, L192`
  - **What actually happens:** `ShizukuExecutor` passes `BuildConfig.APPLICATION_ID` (`"com.privagpt.mobile.preview"` on Preview builds) to `stub.grantSelfAppOps(...)`. `PrivaUserService.grantSelfAppOps()` (`L257`) compares `packageName != OWN_PACKAGE` (`"com.privagpt.mobile"`, `L338`) and unconditionally refuses it (`return false`). Likewise, `cleanupStaleSiblings()` (`L45`) hardcodes `pidof com.privagpt.mobile:privagpt_user_service`, and `PROTECTED_PREFIXES` (`L346–L355`) omits PrivaGPT's own package from `forceStopApp()`.
  - **Failure scenario / Risk:** On the graduation Preview APK (`com.privagpt.mobile.preview`), Shizuku `PROJECT_MEDIA` AppOps auto-grant always fails (`pending`), stale UserService sibling processes are never killed, and `forceStopApp` can kill PrivaGPT itself.
  - **Minimal safe fix direction:** Replace `OWN_PACKAGE` with `BuildConfig.APPLICATION_ID` in `PrivaUserService` (lines `L45`, `L257`, `L263`, and `PROTECTED_PREFIXES`).

- **[P0-Blocker] Unredacted screen leak & custom-blocklist bypass in Shizuku `tap_text` + persistent unredacted `/data/local/tmp/privagpt_ui_dump.xml` (triggered even on blocked banking apps)**
  - **Location:** `app/src/main/java/com/privagpt/mobile/shizuku/ShizukuExecutor.kt:L203-L224, L338-L366`, `app/src/main/java/com/privagpt/mobile/shizuku/PrivaUserService.kt:L267-L280`, `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt:L556, L1052`
  - **What actually happens:**
    1. `ShizukuExecutor.executeBuiltInTool("tap_text")` (`L339`) calls `UiAutomatorXmlParser.parse(xml, redactSensitive = false)` without passing `customBlockedPackages`. On miss (`L364–L365`), it concatenates up to 10 raw visible screen labels (`Visible: ...`) into `ToolExecutionResult.output`, which `PrivaAgentOrchestrator` persists to `AuditLogEntity` (`L1052`) and injects into `stepHistory` (`L556`) on the next LLM turn.
    2. `PrivaUserService.dumpUiXml()` (`L268–L279`) writes the full unredacted XML hierarchy to `/data/local/tmp/privagpt_ui_dump.xml` and never deletes it.
    3. `ShizukuExecutor.captureFreshUiSnapshot()` (`L208`) only returns `fastSnap` if `fastSnap.nodes.isNotEmpty()`. When a sensitive/blocked banking or authenticator app is open, `PrivacyRedactor` empties `fastSnap.nodes` and sets `blockedApp = true`, causing `L208` to fall through and execute `svc.dumpUiXml()`—writing the banking app's unredacted XML to `/data/local/tmp/privagpt_ui_dump.xml`!
  - **Failure scenario / Risk:** Passwords, OTPs, PANs, and user-blocked app contents leak into Room audit logs, agent `stepHistory` (and potentially cloud prompts), and world-accessible `/data/local/tmp/` on disk.
  - **Minimal safe fix direction:** Return immediately in `captureFreshUiSnapshot()` when `fastSnap != null && (fastSnap.blockedApp || fastSnap.nodes.isNotEmpty())`; pass `redactSensitive = true` and `keyStore.customBlockedPackages` in Shizuku `tap_text` (and never dump raw labels of blocked/sensitive nodes); delete `/data/local/tmp/privagpt_ui_dump.xml` in a `finally` block inside `dumpUiXml()`.

- **[P0-Blocker] Privacy & security gate bypasses: `run_shell` escapes Local-only mode, `PromptInjectionGuard` allows auto-execution of exfiltration/click tools, and `runPrompt` omits `expectedCloudModel`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/core/privacy/ToolPrivacyBoundary.kt:L7-L13`, `app/src/main/java/com/privagpt/mobile/core/perception/PromptInjectionGuard.kt:L52-L54, L95-L106`, `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt:L225-L246, L313-L320, L523-L532`
  - **What actually happens:**
    1. `toolRequiresExternalHandoff()` (`ToolPrivacyBoundary.kt:L9–L11`) blocks `SHELL_TEMPLATE` and `INTENT_URI`, but omits `ToolKind.BUILTIN` `"run_shell"`, permitting arbitrary shell network/intent commands under Local-only mode.
    2. When `PromptInjectionGuard.scanSnapshot()` flags suspicious on-screen injection (`PrivaAgentOrchestrator.kt:L523`), auto-execution is only paused if `PromptInjectionGuard.isSensitiveTool(nextCall.tool)` is true. `SENSITIVE_TOOLS` (`PromptInjectionGuard.kt:L99–L106`) omits `browser_search`, `youtube_search`, `tap_text`, `tap_node`, `launch_app`, and `INTENT_URI`—so injected webpage/chat text can auto-trigger `browser_search` (exfiltrating data in URL query) or `tap_text`/`tap_node` (clicking "Send"/"Confirm") without confirmation. Additionally, `wrapUntrustedScreen()` (`L52–L54`) escapes delimiters case-sensitively (`</untrusted_screen_content>` bypasses).
    3. `PrivaAgentOrchestrator.runPrompt()` (`L226–L245`) omits `expectedCloudModel` on `ProviderRequest`, so all orchestrator cloud turns skip `CloudOpenAiProvider`'s origin-mismatch guard (`ProviderAdapters.kt:L153–L162`, Pass 1 intersection) and remain exposed to `OpenAiCompatibleClient.resolveEffectiveEndpoint()` silent origin switching.
  - **Failure scenario / Risk:** Data exfiltration or unintended clicks via prompt injection on screen; arbitrary shell execution in Local-only mode; silent cloud origin switch during orchestrator turns.
  - **Minimal safe fix direction:** Add `"run_shell"` to `toolRequiresExternalHandoff()`; pause **all** tool auto-execution (not just `SENSITIVE_TOOLS`) whenever `injectionScan.suspicious` is true and use case-insensitive regex escaping in `wrapUntrustedScreen()`; forward `expectedCloudModel` (or enforce origin invariance unconditionally in `CloudOpenAiProvider`).

---

### P1 — High

- **[P1-High] `PrivaAgentOrchestrator.runPrompt()` aborts plain Local Q&A whenever `chatMemory`/`rollingContext` is active and the prompt contains any phone/tech keyword**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt:L133-L155`, `app/src/main/java/com/privagpt/mobile/ai/orchestrator/ActionIntentClassifier.kt:L17-L26, L92-L100`
  - **What actually happens:** `ActionIntentClassifier.looksLikeActionRequest()` (`L92–L100`) checks substring containment against `ACTION_KEYWORDS` (`"بطارية"`, `"البطارية"`, `"الشاشة"`, `"الصوت"`, `"واي فاي"`, `"بلوتوث"`, `"جوجل"`, `"settings"`, `"wifi"`, `"battery"`, etc.) **without** checking `QUESTION_BLOCKERS`. In `PrivaAgentOrchestrator.runPrompt()` (`L135–L141`), when `chatMemory != null || rollingContext != null`, `isAction = includeTools || ActionIntentClassifier.looksLikeActionRequest(userPrompt)`. Any normal local chat question like `"ما سبب استهلاك البطارية؟"` or `"What is Bluetooth?"` sets `isAction = true` → `ChatMemoryPolicy.eligible()` returns `false` → `runPrompt()` aborts the turn with `"Private chat context requires a local model and plain-text chat."`
  - **Failure scenario / Risk:** Users with Personal Memory Vault enabled or long local chats (rolling context) get false-positive privacy-block errors on completely ordinary offline Q&A turns.
  - **Minimal safe fix direction:** Exclude `QUESTION_BLOCKERS` in `looksLikeActionRequest()` (or require an action verb/trigger match rather than bare topic nouns like `"battery"`/`"wifi"`/`"جوجل"`).

- **[P1-High] `AgentController.runSelfDiagnostics()` fires live Cloud API requests even in `LOCAL_GGUF` mode, bypasses Cloud Disclosure & `CloudOpenAiProvider`, and cannot be stopped**
  - **Location:** `app/src/main/java/com/privagpt/mobile/features/agent/AgentController.kt:L293-L360`
  - **What actually happens:** `runSelfDiagnostics()` invokes `cloudClient.streamChat(...)` directly (`L318–L324`) regardless of `keyStore.activeAiMode`, using raw `.contains("127.0.0.1")` / `"192.168."` checks (`L308–L310`) instead of `EndpointOriginPolicy`, passing potentially blank `keyStore.apiModel` (triggering Pass 1's `GEMINI_FALLBACK_MODEL`), outside `activePromptJob`/`runLock`, and with no `withTimeout`.
  - **Failure scenario / Risk:** Unexpected cloud traffic in `LOCAL_GGUF` mode (if Local-only toggle is off and a saved key exists); diagnostic job hangs indefinitely on stalled sockets and survives `stopAgentRun()` / `clearChatHistory()`.
  - **Minimal safe fix direction:** Gate the cloud ping on `activeAiMode != LOCAL_GGUF` (or delegate to `cloudProvider.testConnection(profile)` with explicit user opt-in/timeout) and track the coroutine job under `runLock`.

- **[P1-High] `ShizukuExecutor.onServiceConnected()` blocks the Main thread with 3 synchronous Binder IPCs (including a 3s shell call) and `runPrivilegedShell()` treats `EXIT(...)` as `Result.success`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/shizuku/ShizukuExecutor.kt:L63-L81, L519-L530`
  - **What actually happens:** (1) `ServiceConnection.onServiceConnected()` runs on the Main thread and synchronously calls `stub.uid`, `stub.grantSelfAppOps(...)` (which spawns `sh -c appops set ...` with a 3,000ms timeout), and `stub.pingLatencyUs()`. (2) `runPrivilegedShell()` (`L525–L529`) only returns `Result.failure` for `"BLOCKED:"` or `"ERROR:"`, returning **`Result.success("EXIT(1): ...")`** for all non-zero shell exit codes.
  - **Failure scenario / Risk:** UI jank / ANR when Shizuku binds on slow devices; callers of `runPrivilegedShell()` (such as `RamBoostManager`) silently treat failed shell commands as successful.
  - **Minimal safe fix direction:** Dispatch the `onServiceConnected` probe (`uid`, `grantSelfAppOps`, `ping`) to `Dispatchers.IO`; return `Result.failure` in `runPrivilegedShell()` when output starts with `"EXIT("` (or check callers expecting raw exit text).

- **[P1-High] Local models never receive installed app hints (`installedHintLine = ""`) and Entry-tier devices blindly truncate 14 of 16 enabled tools before filtering**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt:L170-L179, L205-L216`, `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PromptAssemblyService.kt:L62`, `app/src/main/java/com/privagpt/mobile/domain/tools/ToolRegistryRepository.kt:L50-L54`, `app/src/main/java/com/privagpt/mobile/domain/tools/InstalledAppRegistry.kt:L118-L127`
  - **What actually happens:** (1) `PrivaAgentOrchestrator.kt:L205` hardcodes `val installedHintLine = ""` even though `InstalledAppRegistry.buildCompactAppHintLine()` exists (`L118`) and `PromptAssemblyService.kt:L62` explicitly tells the model `"Only launch apps that actually appear in the installed apps list."` (2) `ToolRegistryRepository.getEnabledTools(profile, enforceTierCap = true)` (`L53`) runs `enabled.take(profile.maxActiveTools)` **before** `filterCompactToolsForLocal()`. On 3 GB Entry devices (`maxActiveTools = 2`), only the first 2 DB rows (`tap_text` & `browser_search` by seed order) survive—dropping `launch_app`, `whatsapp_message`, `scroll`, `back`, `home`, and `read_screen` completely!
  - **Failure scenario / Risk:** Local models on Entry phones cannot plan `launch_app`/`scroll`/`whatsapp_message` at all, and local models on Mid/Flagship phones lack the installed-app list that their system prompt requires.
  - **Minimal safe fix direction:** Apply `filterCompactToolsForLocal` and prompt-relevance prioritization *before* applying `profile.maxActiveTools`, and pass `installedAppRegistry.buildCompactAppHintLine(userPrompt)` when `isLocalPrimary && activeTools.any { it.name == "launch_app" }`.

- **[P1-High] Emergency Stop abort is never written to `AuditDao` (missing `NonCancellable`) & custom `INTENT_URI` tools allow unconfirmed arbitrary URI schemes**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt:L530, L571-L577, L1021-L1058`, `app/src/main/java/com/privagpt/mobile/domain/tools/ShellSanitizer.kt:L63-L76`, `app/src/main/java/com/privagpt/mobile/domain/tools/ToolRegistryRepository.kt:L58-L91`
  - **What actually happens:** (1) In `runAutonomousAgent`'s `catch (ce: CancellationException)` (`L571–L577`), `logAudit(...)` suspends inside an already-cancelled coroutine without `withContext(NonCancellable)`, so `auditDao.insert(...)` immediately throws `CancellationException` and is swallowed by `runCatching` (`L1047`). (2) `ShellSanitizer.renderSafeUri()` (`L63–L76`) performs zero scheme validation (`file://`, `content://`, `intent://`, `tel:`, `sms:` are all accepted), and `PrivaAgentOrchestrator.kt:L530` forces confirmation only for `SHELL_TEMPLATE`, not `INTENT_URI`.
  - **Failure scenario / Risk:** Emergency Stop audit trail is missing from Room DB; custom `INTENT_URI` tools with `requiresConfirmation = false` can auto-launch sensitive URI schemes.
  - **Minimal safe fix direction:** Wrap `logAudit(...)` inside `withContext(NonCancellable)` at `L573`; restrict `renderSafeUri` to an allowlist of safe schemes (e.g. `https`, `http`, `geo`, `mailto`, `tel`) and require confirmation for `ToolKind.INTENT_URI` in `canAutoExecute` (`L530`).

- **[P1-High] `PrivacyRedactor.API_TOKEN_REGEX` misses Groq `gsk_` API keys**
  - **Location:** `app/src/main/java/com/privagpt/mobile/core/perception/PrivacyRedactor.kt:L49-L51, L125-L146`
  - **What actually happens:** `API_TOKEN_REGEX` matches `sk-`, `AIza`, `AQ.`, `ghp_`, and `Bearer `, but omits `gsk_[A-Za-z0-9]{20,}` even though Groq is a first-class `ApiPreset` (`SecureKeyStore.kt:L40`).
  - **Failure scenario / Risk:** Groq API keys visible on screen or pasted in Hybrid chat prompts are neither redacted by `PrivacyRedactor` nor detected as private secrets by `HybridPrivacyBoundary.containsPrivateMaterial()`.
  - **Minimal safe fix direction:** Add `gsk_[A-Za-z0-9_-]{16,}` to `API_TOKEN_REGEX`.

- **[P1-High] `SecureKeyStore` relies on broken `MODE_MULTI_PROCESS` for `:core` privacy reads, blocks Main thread on Tink init, and masks Keystore errors as missing API key**
  - **Location:** `app/src/main/java/com/privagpt/mobile/core/security/SecureKeyStore.kt:L100-L119, L189-L207, L230-L241, L470-L480`
  - **What actually happens:** (1) `readPrivacySettings()` (`L472`) and `readAutoVoiceOnAssist()` (`L478`) use `Context.MODE_MULTI_PROCESS`, which Android deprecated and does not synchronize reliably across processes (`:core` `VoiceInteractionSession` can read stale `redactSensitiveNodes` or `customBlockedPackages` after the user updates them in the main UI process). (2) First access to `getApiKeyForUrl()` / `configuredPresetOrigins()` creates `EncryptedSharedPreferences` synchronously on the caller's thread (Main thread from `EngineController.init`). (3) On transient Keystore failure, `getApiKeyForUrl()` catches the exception and returns `""` (`L204`), so callers display "Missing API key" instead of Keystore unavailable.
  - **Failure scenario / Risk:** `:core` assistant process misses newly added blocked apps or redaction toggles until process restart; Main-thread startup jank; confusing 401 errors when device is locked/Direct Boot.
  - **Minimal safe fix direction:** Mirror `:core`-needed privacy settings in a small atomic file under `noBackupFilesDir` (like `PrivacyFirewall`'s marker) or `ContentProvider`; check `keyStore.credentialStorageUnavailable` in callers before reporting "Missing API key".

- **[P1-High] `PrivaUserService.captureScreenToFile()` allows arbitrary `/` file overwrite & `ShizukuExecutor` clipboard paste leaks text into system clipboard**
  - **Location:** `app/src/main/java/com/privagpt/mobile/shizuku/PrivaUserService.kt:L282-L288`, `app/src/main/java/com/privagpt/mobile/shizuku/ShizukuExecutor.kt:L393-L407`
  - **What actually happens:** (1) `captureScreenToFile()` accepts any `outputPath` starting with `"/"` and runs `screencap -p '<target>'` under `uid=2000`. (2) `ShizukuExecutor` `input_text` fallback (`L398–L405`) overwrites the user's Android clipboard via `ClipData.newPlainText("privagpt", txt)` without `ClipDescription.EXTRA_IS_SENSITIVE` and never restores/clears it.
  - **Failure scenario / Risk:** Overwriting arbitrary shell-writable paths if an unvalidated path reaches `captureScreenToFile`; sensitive text typed by the agent remains in clipboard history (and Android 13+ clipboard overlay).
  - **Minimal safe fix direction:** Restrict `captureScreenToFile()` to an allowlisted directory (e.g., `/data/local/tmp/privagpt_*` or app external cache dir without `..`); mark clipboard fallback with `EXTRA_IS_SENSITIVE` on API 33+ and clear/restore after paste.

- **[P1-High] `AssistStructureExtractor.extract()` leaves `verifiedWindows = false` (rejected by `AgentScreenSafety.fresh()`) and `isEditable` misses clickable Compose/WebView inputs**
  - **Location:** `app/src/main/java/com/privagpt/mobile/core/perception/AssistStructureExtractor.kt:L56-L64, L86-L87`, `app/src/main/java/com/privagpt/mobile/ai/orchestrator/AgentScreenSafety.kt:L9-L16`
  - **What actually happens:** `AssistStructureExtractor.extract()` constructs `ScreenSnapshot(..., source = ScreenSource.ASSIST_STRUCTURE)` without setting `verifiedWindows = true` (default is `false` at `ScreenNode.kt:L42`). `AgentScreenSafety.fresh()` (`L11`) requires `it.verifiedWindows == true`, rejecting any `AssistStructure`-derived snapshot passed as `initialSnapshot` to `runAutonomousAgent()`. Also, `L87` computes `(node.inputType != 0 && !node.isClickable)`, marking clickable non-`EditText` input fields (Compose `BasicTextField`, WebView textboxes) as `editable = false`.
  - **Failure scenario / Risk:** Voice-assistant handoffs providing an `AssistStructure` `initialSnapshot` fail with `"Stopped because the current screen could not be verified"`; Compose text fields are omitted from editable node lists.
  - **Minimal safe fix direction:** Set `verifiedWindows = topPkg != "unknown" && collected.isNotEmpty()` in `AssistStructureExtractor.extract()` when `structure.activityComponent != null`, and drop `!node.isClickable` from `L87`.

---

### P2 — Polish

- **[P2-Polish] `UiAutomatorXmlParser` does not disable DOCTYPE / external entities on `DocumentBuilderFactory`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/core/perception/UiAutomatorXmlParser.kt:L39-L41`
  - **What actually happens:** Creates default `DocumentBuilderFactory.newInstance()` without `disallow-doctype-decl = true` (unlike `ManifestPrivacyPolicyTest.kt:L19`).
  - **Failure scenario / Risk:** Unhardened XML parsing in JVM tests or non-Expat DOM implementations if malicious XML is supplied.
  - **Minimal safe fix direction:** Add `runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }` before `newDocumentBuilder()`.

- **[P2-Polish] `ToolArgValidator.normalize()` throws uncaught `IllegalArgumentException` on `"NaN"` / `"Infinity"` integer args**
  - **Location:** `app/src/main/java/com/privagpt/mobile/domain/tools/ToolArgValidator.kt:L39-L43`
  - **What actually happens:** `value.toDoubleOrNull()` returns `Double.NaN` or `Double.POSITIVE_INFINITY` for `"NaN"`/`"Infinity"`; `number.roundToInt()` then throws an uncaught `IllegalArgumentException` instead of returning `Result.failure`.
  - **Failure scenario / Risk:** Crashes `executeValidatedToolCall()` if an LLM emits `"NaN"` for a numeric coordinate/keycode.
  - **Minimal safe fix direction:** Guard `val number = value.toDoubleOrNull()?.takeIf { it.isFinite() && it in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble() }`.

- **[P2-Polish] Dead WhatsApp automation helpers in `PrivaAgentOrchestrator` & identical dispatch for `TASK_CIRCLE_BUBBLE` vs `TASK_CIRCLE_LASSO`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt:L751-L761, L912-L965`
  - **What actually happens:** Private methods `waitForForegroundPackage` (`L912`), `resolvePhoneNumber` (`L924`), and `normalizePhoneForWhatsApp` (`L958`) have zero callers. Also `L751–L761` routes both `TASK_CIRCLE_BUBBLE` and `TASK_CIRCLE_LASSO` identically to `CircleToSearchOverlayService.start(context)`.
  - **Failure scenario / Risk:** Dead code confusion (`READ_CONTACTS` query code left behind) and `"ارسم دائرة"` / `"lasso screen"` doesn't jump directly into lasso mode if `start()` only spawns the bubble.
  - **Minimal safe fix direction:** Remove the 3 unused private methods; verify whether `TASK_CIRCLE_LASSO` should pass a start-lasso extra/action to `CircleToSearchOverlayService`.

- **[P2-Polish] `SecureKeyStore` uncopied `SharedPreferences` `StringSet`s, unsynchronized `acknowledgeCloudProvider`, and dead `KEY_API_KEY` constant**
  - **Location:** `app/src/main/java/com/privagpt/mobile/core/security/SecureKeyStore.kt:L374-L376, L394-L402, L441`
  - **What actually happens:** `customBlockedPackages` and `acknowledgedCloudProviders` return the raw `SharedPreferences` `Set` without `.toSet()`, `acknowledgeCloudProvider` lacks `@Synchronized`, and `KEY_API_KEY` (`L441`) is unused.
  - **Failure scenario / Risk:** Potential `SharedPreferences.getStringSet` corruption on concurrent read-modify-write.
  - **Minimal safe fix direction:** Append `.toSet()` to both getters, annotate `acknowledgeCloudProvider` with `@Synchronized`, and remove `KEY_API_KEY`.

- **[P2-Polish] `EndpointOriginPolicy.validateRequestTransport` permits query strings & fragments on non-Google URLs**
  - **Location:** `app/src/main/java/com/privagpt/mobile/core/security/EndpointOriginPolicy.kt:L13-L27, L62-L66`
  - **What actually happens:** `normalizeOrigin()` discards `rawQuery` and `rawFragment`, so `validateRequestTransport("https://api.example.com/v1?key=abc")` returns `null` (accepted), even though appending `/chat/completions` later breaks the URL and leaks query params.
  - **Failure scenario / Risk:** Misconfigured URLs with `?key=...` pass validation on non-Google origins.
  - **Minimal safe fix direction:** Reject non-null `uri.rawQuery` or `uri.rawFragment` in `validateRequestTransport()`.

- **[P2-Polish] `ShizukuExecutor` duplicate `if/else` in `requestPermissionOrBind()`, stale `"Mode 2 & 3"` text, and misleading `input_text` error**
  - **Location:** `app/src/main/java/com/privagpt/mobile/shizuku/ShizukuExecutor.kt:L140, L160-L164, L274-L277, L322-L329`
  - **What actually happens:** `L160–L164` calls `Shizuku.requestPermission(...)` identically in both branches; `L140` says `"Mode 2 & 3 still work"` (Mode 3 was removed); when Accessibility `input_text` fails to find an editable field and Shizuku is unbound, `L276` returns `null` and `L326` tells the user to enable Accessibility (even though it's already enabled).
  - **Failure scenario / Risk:** Confusing user messaging and stale Mode 3 reference.
  - **Minimal safe fix direction:** Collapse the duplicate branch, update `L140` copy, and preserve Accessibility's actual failure message when `a11y != null && svc == null`.

- **[P2-Polish] `AgentController.executePendingTool` runs outside `AgentExecutionMonitor` & `CommandTriggerRegistry` prefs writes are unsynchronized**
  - **Location:** `app/src/main/java/com/privagpt/mobile/features/agent/AgentController.kt:L139-L172, L197`, `app/src/main/java/com/privagpt/mobile/domain/tools/CommandTriggerRegistry.kt:L273-L323`
  - **What actually happens:** When the user approves a queued tool, `AgentExecutionMonitor.finishRun()` has already cleared the acting indicator and stop callback, so long-running approved tools (e.g., 8s shell commands) run without the visible Acting Indicator / Emergency Stop bar. Separately, `CommandTriggerRegistry` mutates `PUBLIC_PREFS` without a lock.
  - **Failure scenario / Risk:** No Emergency Stop indicator while an approved custom/shell tool executes; potential lost rule update on concurrent edits.
  - **Minimal safe fix direction:** Update `AgentExecutionMonitor` during `executePendingTool()` and synchronize `CommandTriggerRegistry` mutations.

- **[P2-Polish] Unlocalized English-only status/error strings across orchestrator, agent, Shizuku, and tool validation**
  - **Location:** `PrivaAgentOrchestrator.kt:L279-L310, L392, L491, L534-L537, L653, L888-L905`, `ShizukuExecutor.kt:L35, L78, L89, L105, L140-L145, L326`, `AgentController.kt:L158, L192, L298, L349-L357`
  - **What actually happens:** Numerous user-facing agent errors, confirmation prompts, WhatsApp failure messages, Shizuku status strings, and diagnostic reports are hardcoded in English.
  - **Failure scenario / Risk:** Mixed Arabic/English UI when the app is set to Arabic.
  - **Minimal safe fix direction:** Wrap user-facing messages in `AppLocale.pick(ar, en)`.

---

## 4. Test Coverage Gaps

### 4.1 Existing Test Coverage (20 JVM Unit Tests, 0 Instrumented Tests)

| Area | Covered by Existing JVM Tests |
| --- | --- |
| `ai/orchestrator/` (4 tests) | `ActionIntentClassifierTest` (`limitToolCalls`, AR/EN fast routes, Telegram block, polite Egyptian phrases), `AgentPromptRoutingTest` (`RequestRoutingEngine`, `PromptAssemblyService`), `AgentScreenSafetyTest` (`AgentScreenSafety.fresh` expiry/verified/blocked checks), `BilingualEvaluationSuiteTest` (36 deterministic bilingual commands) |
| `core/privacy/` (3 tests) | `HandoffAndRedirectPolicyTest` (`toolRequiresExternalHandoff` + 302 redirect multi-origin audit), `PlatformSpeechGateTest` (lease invalidation & ActivityResult races), `PrivacyTransportInterceptorTest` (Local-only block + safe metadata trace) |
| `core/security/` (5 tests) | `CredentialStoreRecoveryTest` (invalidation classification & slot rotation), `GeminiStudioEndpointTest` (Google compat paths & key routing), `ManifestPrivacyPolicyTest` (AndroidManifest cleartext/backup/permissions XML checks), `ManualCloudModelTest` (provider switch model persistence), `OriginCredentialIsolationTest` (`EndpointOriginPolicy`, `OriginCredentialStore`, 2-origin loopback isolation, 307 redirect block) |
| `core/safety/` (1 test) | `ToolApprovalQueueTest` (single-claim transitions, cancellation, concurrency) |
| `core/perception/` (3 tests) | `PrivacyRedactorTest` (passwords/OTPs/PANs/tokens, blocked packages, JSON roundtrip), `PromptInjectionAndSafetyTest` (delimiter wrap, EN/AR signals, built-in confirmation flags, `structuralFingerprint`), `UiAutomatorAndAudioTest` (basic XML parse + password redaction + WAV util) |
| `domain/tools/` (4 tests) | `CommandTriggerRegistryTest` (custom rules, disabled/question blocking, 500-alias limit, conflicts), `InstalledAppFuzzyMatchTest` (Arabic skeleton, W4B fallback, Gemini typos, tie suggestions), `ShellSanitizerAndToolParserTest` (basic placeholder quoting, `;` injection, Honor block, fenced JSON), `ToolArgValidatorAndSpeechTest` (float-to-int, missing required args, speech cleaners) |

### 4.2 High-Risk Untested Paths (Zero Coverage)

1. **`PrivaAgentOrchestrator` runtime & loop (0 tests):** `runPrompt()` (especially `chatMemory`/`rollingContext` + `looksLikeActionRequest` interaction & `expectedCloudModel`), `runAutonomousAgent()` (multi-step loop, timeout, injection-guard confirmation pause, `CancellationException` audit), `executeValidatedToolCall()`, `executeSmartLaunchApp()`, `executeWhatsAppMacro()`, `executeIntentTemplate()`.
2. **`PrivaUserService` & `ShizukuExecutor` (0 tests):** Entire `shizuku/` package has **0 unit or instrumented tests**—leaving `execSync()` pipe deadlock, `OWN_PACKAGE` Preview mismatch, `tap_text` unredacted leak, `captureFreshUiSnapshot()` blocked-app fallthrough, `runPrivilegedShell()` `EXIT(...)` handling, and `InputManagerGlobal` reflection completely untested.
3. **`ShellSanitizer` adversarial inputs (0 tests):** Single-quoted template injection (`echo '{{msg}}'`), `&`/`<`/`>` metacharacters, whitespace/arg-split bypasses (`pm {{op}}`), `renderSafeUri()` dangerous schemes (`file://`, `intent://`).
4. **`SecureKeyStore` Android integration (0 tests):** Actual `EncryptedSharedPreferences` creation/recovery, `slotFile` atomic move, `MODE_MULTI_PROCESS` `:core` reads, Keystore failure fallback behavior.
5. **`AgentController` & `AgentExecutionMonitor` (0 tests):** `sendAgentPrompt()`, `executePendingTool()` race/interruption, `stopAgentRun()`, `runSelfDiagnostics()`, `triggerEmergencyStop()`.
6. **`AssistStructureExtractor` (0 tests):** `verifiedWindows` flag, `isEditable` on Compose/WebView nodes, password input types, `isAssistBlocked` handling.
7. **`ToolRegistryRepository` (0 tests):** `getEnabledTools(enforceTierCap = true)` Entry-tier truncation, `createCustomTool()`, `applyConservativeSafetyDefaultsIfNeeded()`.
8. **`ToolArgValidator` edge cases (0 tests):** `canonicalizeBuiltinArgs` conflict handling, `"NaN"`/`"Infinity"` integer inputs.

---

## 5. Exact "Must-Read" Excerpt List for the Orchestrator (Carbon)

Before issuing Pass 2 fix Work Orders, Carbon MUST inspect these 7 exact code blocks:

1. **`app/src/main/java/com/privagpt/mobile/shizuku/PrivaUserService.kt:L42-L55, L256-L366`**
   Why: Hardcoded `OWN_PACKAGE = "com.privagpt.mobile"` breaks Preview `PROJECT_MEDIA` AppOps & sibling cleanup; `execSync()` deadlocks on >64 KiB output; `dumpUiXml()` leaves unredacted XML in `/data/local/tmp/`; `isDangerousCommand()` is trivially bypassed.
2. **`app/src/main/java/com/privagpt/mobile/domain/tools/ShellSanitizer.kt:L11-L81`**
   Why: Missing `&`/`<`/`>` checks, single-quoted template breakout injection, pre-substitution-only validation, and unvalidated URI schemes in `renderSafeUri()`.
3. **`app/src/main/java/com/privagpt/mobile/shizuku/ShizukuExecutor.kt:L62-L81, L197-L224, L331-L369, L519-L530`**
   Why: Main-thread blocking IPC in `onServiceConnected()`, blocked-app fallthrough to `dumpUiXml()`, `redactSensitive = false` raw label leak in `tap_text`, and `EXIT(...)` treated as `Result.success`.
4. **`app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt:L133-L247, L313-L335, L511-L581`**
   Why: `looksLikeActionRequest` breaking local memory/rolling Q&A; hardcoded `installedHintLine = ""`; omitted `expectedCloudModel`; `PromptInjectionGuard` auto-executing non-`SENSITIVE_TOOLS`; `logAudit` inside cancelled coroutine without `NonCancellable`.
5. **`app/src/main/java/com/privagpt/mobile/core/privacy/ToolPrivacyBoundary.kt:L1-L13` & `core/perception/PromptInjectionGuard.kt:L48-L60, L91-L107`**
   Why: `run_shell` missing from `toolRequiresExternalHandoff()`; `browser_search`/`tap_text`/`tap_node`/`launch_app` missing from `SENSITIVE_TOOLS`; case-sensitive delimiter escaping.
6. **`app/src/main/java/com/privagpt/mobile/features/agent/AgentController.kt:L293-L360`**
   Why: `runSelfDiagnostics()` fires live Cloud API requests even in `LOCAL_GGUF` mode, bypassing `CloudOpenAiProvider`, Cloud Disclosure, `runLock`, and timeouts.
7. **`app/src/main/java/com/privagpt/mobile/core/security/SecureKeyStore.kt:L183-L241, L467-L481` & `domain/tools/ToolRegistryRepository.kt:L50-L54`**
   Why: Deprecated `MODE_MULTI_PROCESS` for `:core` privacy settings, Main-thread Keystore init, Keystore-error masking as `""`, and Entry-tier `take(2)` tool truncation.

---

## 6. Documentation & Changelog Delta Notes

| Reference Doc / UI Label / Comment | Stated Claim | Actual Code Reality (Pass 2) | Required Action |
| --- | --- | --- | --- |
| `docs/plan/PLAN.md:L14, L24`, `README.md:L7, L21` | Preview package `com.privagpt.mobile.preview` has separate installation identity and works equivalently. | `PrivaUserService.kt:L45, L257, L338` hardcodes `"com.privagpt.mobile"`, so `grantSelfAppOps` (`PROJECT_MEDIA`) and sibling cleanup fail on every Preview build. | Fix `OWN_PACKAGE` to `BuildConfig.APPLICATION_ID` before the next Preview APK. |
| `docs/plan/PLAN.md:L22`, `README.md:L31` | Local-only switch covers implemented in-app paths; screen content is explicit, current, and redacted. | `run_shell` bypasses `toolRequiresExternalHandoff()`; Shizuku `tap_text` parses with `redactSensitive = false` and ignores `customBlockedPackages`; `captureFreshUiSnapshot()` dumps blocked banking apps to `/data/local/tmp/privagpt_ui_dump.xml`; `AgentController.runSelfDiagnostics()` calls `cloudClient` directly in `LOCAL_GGUF` mode. | Close all 4 leaks before conducting the Local-only network and privacy hardware verification listed in `PLAN.md:L23`. |
| `PromptInjectionGuard.kt:L13-L14` KDoc | Claims orchestrator forces confirmation before executing *"any tool"* while suspicious content is on screen. | `PrivaAgentOrchestrator.kt:L523` only pauses tools in `PromptInjectionGuard.SENSITIVE_TOOLS` (omitting `browser_search`, `youtube_search`, `tap_text`, `tap_node`, `launch_app`, `INTENT_URI`). | Enforce confirmation on all tools when `injectionScan.suspicious` is true so behavior matches KDoc and safety claims. |
| `docs/plan/PLAN.md:L81`, `README.md:L3` | Removed App-Bridge ("Mode 3") handoff mode. | `ShizukuExecutor.kt:L140` still displays `"Shizuku not installed (Mode 2 & 3 still work)"`. | Update status copy to remove the stale `"Mode 3"` reference. |
| `PromptAssemblyService.kt:L62` & `InstalledAppRegistry.kt:L21-L22` | Claims installed launchable apps are exposed to the LLM and instructs it to only launch listed apps. | `PrivaAgentOrchestrator.kt:L205` hardcodes `installedHintLine = ""` for local models (`buildCompactAppHintLine` has 0 callers). | Wire `buildCompactAppHintLine` for local tool turns or update prompt instructions. |
| `BilingualEvaluationSuiteTest.kt:L37` comment | Claims `whatsapp_message` *"enforces confirmation by default."* | `ToolRegistryRepository.kt:L40-L47, L219` sets `requiresConfirmation = false` (intentionally, since `executeWhatsAppMacro` only opens a WhatsApp draft without sending). | Align test comment with actual draft-only policy. |
| `START-HERE-AR.md:L3-L10` / Arabic UI | Consistent formal Arabic UI copy. | Many agent/Shizuku/orchestrator errors and confirmations remain English-only (`PrivaAgentOrchestrator`, `ShizukuExecutor`, `AgentController`). | Localize remaining user-facing strings before graduation defense. |
