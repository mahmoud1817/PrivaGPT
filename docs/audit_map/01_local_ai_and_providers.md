# Pass 1 Technical Audit Map — Local AI, Cloud Client, Providers, Hardware & Engine

> **Audit Scope:** Read-only code inspection of `ai/local/`, `ai/cloud/`, `ai/provider/`, `ai/common/`, `core/hardware/`, `features/engine/`, plus 21 matching JVM unit tests under `app/src/test/java/com/privagpt/mobile/`.
> **Baseline:** Post-Preview 1.0.10 source snapshot (no production code, Gradle files, or tests modified).
> **Inventory Totals:** 34 production Kotlin files (~7,237 lines) + 21 JVM unit test files + 0 instrumented (`androidTest`) files for Pass 1 packages.

---

## 1. Module Inventory & Line-Range Map

### 1.1 Package Inventory Table

| File (under `app/src/main/java/com/privagpt/mobile/`) | Lines | Size | Primary Responsibility | Key Public / Internal Entry Points |
| --- | ---: | ---: | --- | --- |
| `ai/local/BenchmarkRuntimeIdentity.kt` | 23 | 0.9 KB | Pure generation-ID matching guards for warm/cold benchmarks | `matchesBenchmarkRuntime(...)`, `allowsRuntimeColdBenchmark(...)` |
| `ai/local/CuratedModelCatalog.kt` | 184 | 8.6 KB | 6 pinned GGUF catalog entries, RAM fit heuristic, HF/URL resolver | `MODELS`, `estimateRamMb(Int)`, `evaluateFit(Int, HardwareProfile)`, `resolveDownloadUrl(String)` |
| `ai/local/GgufHeaderParser.kt` | 137 | 4.7 KB | Streaming 16 KiB GGUF v1–v4 binary header parser | `parse(InputStream, Int)`, `parseBytes(ByteArray)` |
| `ai/local/LiteRtLmContainer.kt` | 154 | 7.1 KB | Custom FlatBuffer v1 preflight validator for `.litertlm` files | `hasMagic(ByteArray)`, `read(InputStream, Long?)` |
| `ai/local/LiteRtLocalRuntime.kt` | 262 | 11.7 KB | Resident LiteRT-LM CPU `Engine` + per-turn `Conversation` + experimental NPU handoff + poison quarantine | `checkCanSwitchRuntime()`, `load(...)`, `unload()`, `resetConversation()`, `streamGenerate(...)`, `npuAvailabilityReason()` |
| `ai/local/LiteRtNpuPolicy.kt` | 45 | 1.8 KB | SM8750 experimental NPU eligibility constants & CPU fallback wrapper | `LiteRtNpuPolicy.accepts(...)`, `trialWithLocalCpuFallback(...)` |
| `ai/local/LiteRtNpuService.kt` | 198 | 8.8 KB | Isolated `:litert_npu` single-shot `Service` + `Messenger` IPC client | `Context.canTryPrivaNpu(...)`, `Context.tryPrivaNpu(...)`, `LiteRtNpuService` |
| `ai/local/LiteRtPromptPolicy.kt` | 40 | 1.8 KB | Accelerator filename regex, LiteRT prompt assembly, paired history trimmer | `liteRtLooksAcceleratorOnly(String)`, `liteRtInput(...)`, `liteRtHistory(...)` |
| `ai/local/LiteRtRamPolicy.kt` | 21 | 0.7 KB | Tier-based available RAM headroom check for LiteRT models | `liteRtRamHeadroom(Long, Long, DeviceTier, Boolean)` |
| `ai/local/LocalChatContext.kt` | 48 | 2.2 KB | Local-only budgeted section renderer + GGUF context/history flattener | `LocalChatContext.render(Int)`, `ggufInputContext(...)` |
| `ai/local/LocalLlmEngine.kt` | 330 | 13.6 KB | Unified GGUF (`LlamaBridge`) & LiteRT streaming engine, metrics, Qwen3 think filter, dead prompt formatters | `NativeGenerationGuard`, `streamGenerate(...)`, `cancelGeneration()`, `formatByArchitecture(...)`, `LocalReplyFilter` |
| **`ai/local/LocalModelManager.kt`** | **747** | **36.6 KB** | Model discovery, SAF import/caching, GGUF/LiteRT load/unload/KV reset, idle timer, `ComponentCallbacks2` | `scanModels`, `importOrSelectSafModel`, `prepareLiteRtModelPath`, `ensureModelLoaded`, `benchmarkLoadUnloadedModel`, `withInferenceLock`, `clearContextCache`, `unloadModel`, `onTrimMemory` |
| `ai/local/LocalModelReleaseLocks.kt` | 11 | 0.4 KB | Canonical lock ordering (`inferenceMutex` → `modelMutex`) | `withLocalModelReleaseLocks(Mutex, Mutex, suspend () -> T)` |
| `ai/local/LocalWarmupPolicy.kt` | 56 | 1.6 KB | 1-token GGUF warmup with guaranteed param restore/KV reset & bounded file page-cache prefetch | `runLocalWarmup(...)`, `prewarmLocalFile(...)` |
| `ai/local/ModelDownloadIntegrity.kt` | 90 | 3.9 KB | SHA-256, strong ETag, HTTP `Content-Range` append guard, `.meta` receipt, atomic replace | `sha256`, `strongEtag`, `sourceId`, `canAppend`, `readReceipt`, `writeReceipt`, `digestFile`, `atomicReplace` |
| **`ai/local/ModelDownloadManager.kt`** | **436** | **20.3 KB** | Resumable HTTPS GGUF downloader with SHA-256 verification, metered network check, file/mutex locks | `startOrResumeDownload`, `pauseDownload`, `cancelAndCleanPartial`, `modelsDirectory`, `availableStorageMb`, `isOnWifiOrUnmetered`, `isNetworkConnected` |
| `ai/local/ModelIntegrityVerifier.kt` | 47 | 2.3 KB | Sniffs first 8 bytes to dispatch `.litertlm` vs `.gguf` container verification | `inspectLocalFile(File, HardwareProfile)`, `inspectModelStream(...)` |
| `ai/local/SafGgufPrivateCopy.kt` | 96 | 4.5 KB | Cross-process locked scratch copy of SAF GGUF into `cacheDir/gguf-saf` | `withFreshCopy(...)` |
| **`ai/cloud/OpenAiCompatibleClient.kt`** | **722** | **34.3 KB** | OkHttp SSE chat client (vision + tools + retries), `/audio/transcriptions`, Gemini `input_audio` STT/translate, health ping | `streamChat(...)`, `transcribeWavAudio(...)`, `transcribeAndTranslateAudio(...)`, `testConnection(...)`, `resolveEffectiveEndpoint(...)`, `resolveFastRealtimeAudioModel(...)` |
| `ai/provider/AiProvider.kt` | 153 | 6.9 KB | `AiProvider` contract, `ProviderRequest`/`Capabilities`/`HealthResult`, pure HTTP/network/LAN classifier | `AiProvider`, `ProviderErrorClassifier.isLocalOrLanUrl`, `extractHost`, `classifyHttpError`, `classifyThrowable`, `isRetryableHttpCode` |
| `ai/provider/HybridPrivacyBoundary.kt` | 84 | 3.9 KB | Pure privacy & local-only routing policy for Hybrid mode | `containsPrivateMaterial(...)`, `decide(...)`, `select(...)` |
| `ai/provider/HybridRouteExplanation.kt` | 18 | 0.5 KB | Non-sensitive enum explaining Hybrid routing outcome | `HybridRouteExplanation` (13 values) |
| `ai/provider/ProviderAdapters.kt` | 353 | 17.5 KB | Concrete `LocalGgufProvider`, `CloudOpenAiProvider`, `HybridRouterProvider` adapters | `LocalGgufProvider`, `CloudOpenAiProvider` (+ `supportsAssignedVision`), `HybridRouterProvider` |
| `ai/common/AiModels.kt` | 283 | 10.5 KB | Core DTOs (`AiStreamEvent`, `ToolCallRequest`, `ChatTurn`, `LocalModelInfo`, `AgentDecision`), JSON tool parser, streaming JSON reply extractor | `AiStreamEvent.limitToolCalls`, `ToolCallParser.*`, `StreamingReplyExtractor.extract` |
| `ai/common/ModelRole.kt` | 46 | 2.6 KB | Task-specific model roles (`TRANSLATION`, `FILES_QA`, `TOOL_PLANNING`, `VISION`) & non-generative model blocker | `ModelRole.resolveMode`, `ModelRole.acceptsLocalModel`, `generationBlock`, `isLikelyGenerative` |
| `ai/common/ReplyLanguageCleaner.kt` | 64 | 3.0 KB | AR/EN prompt language detector and trailing self-translation stripper | `userAskedForTranslation`, `detectPromptLanguage`, `stripUnrequestedTranslationNotes` |
| `core/hardware/HardwareProfiler.kt` | 323 | 13.2 KB | Device RAM/CPU/ABI/SoC/thermal/battery/accelerator profiler & tier classifier | `DeviceTier`, `PreferredAiMode`, `HardwareProfile`, `HardwareProfiler.profile`, `classifyHardware` |
| **`core/hardware/RamBoostManager.kt`** | **628** | **27.1 KB** | Shizuku-powered background app stopper/suspender/restorer & secondary-user helper | `freezeBackgroundApps`, `restoreFrozenApps`, `tryStopSecondaryUser`, `refreshState`, `selectFreezeTargets`, `parse*` |
| `features/engine/BenchmarkMemory.kt` | 27 | 1.0 KB | Process PSS/RSS sample accumulator and `/proc/self/status` VmRSS parser | `BenchmarkMemory.observe`, `benchmarkRssKiB` |
| `features/engine/BenchmarkMemorySampler.kt` | 34 | 1.1 KB | 500ms coroutine sampler wrapping benchmark activity | `sampleProcessMemory` |
| `features/engine/BenchmarkReport.kt` | 165 | 8.2 KB | Nearest-rank p50/p95 stats, CSV injection-neutralized export, schema v3 JSON export | `BenchmarkReport`, `benchmarkPercentiles`, `benchmarkQuantizationHint`, `benchmarkJson`, `benchmarkCsv` |
| `features/engine/BenchmarkSearchScenario.kt` | 54 | 2.5 KB | In-memory Room `HybridRagStore` 48-doc synthetic retrieval benchmark | `measureFixtureRetrieval` |
| **`features/engine/EngineController.kt`** | **813** | **36.0 KB** | Stateful controller for AI mode, cloud presets/Keystore, model downloads/imports/load/unload, Whisper import, Shizuku & RAM boost | `refreshAll`, `setAiMode`, `testCloudConnection`, `startCustomUrlDownload`, `applyApiPreset`, `saveApiConfig`, `selectLocalModel`, `importWhisperModel`, `importSafGgufModel`, `loadSelectedLocalModel`, `unloadLocalModel`, `freezeBackgroundForAi`, `restoreFrozenApps`, `benchmarkLoadedLocalModel` |
| `features/engine/LocalBenchmarkRunner.kt` | 218 | 10.8 KB | Orchestrates warm inference, runtime-cold load, and fixture retrieval benchmarks | `start`, `startColdLoad`, `startSearch`, `cancel` |

---

### 1.2 Section-by-Section Line-Range Maps for Large Files (>20 KB) & Core Hubs

#### `LocalModelManager.kt` (747 lines, 36.6 KB)
| Line Range | Section / Logic |
| --- | --- |
| `L50–L63` | `LocalRuntimeState` snapshot data class (`discoveredModels`, `loadedModelPath`, `loadedFormat`, `loadGeneration`, `isLoading`, etc.) |
| `L70–L102` | Fields, `CoroutineScope(SupervisorJob() + IO)`, `modelMutex`/`liteRtImportMutex`/`inferenceMutex`, lazy `LiteRtLocalRuntime` with backend callback, `ComponentCallbacks2` registration |
| `L104–L135` | `scanModels()`: scans 4 filesystem folders + persisted SAF/role paths, deduplicates into `_state` |
| `L137–L162` | `importOrSelectSafModel()`: SAF header inspection, LiteRT private snapshot copy OR GGUF `takePersistableUriPermission`, Keystore persistence |
| `L164–L255` | `inspectModel()`, `prepareLiteRtModelPath()` (mutex + `FileChannel.lock()` atomic copy into `filesDir/litertlm-models/<sha256>/model.litertlm`), `liteRtPrivateFile()` |
| `L257–L289` | `ensureModelLoaded()` & `benchmarkLoadUnloadedModel()` (runtime-cold repeat loader with RAM fit check) |
| `L291–L352` | `loadModelUnderInferenceLock()` preamble (process check, poison check, metadata re-validation, unload previous) + **LiteRT-LM CPU load branch** |
| `L354–L500` | **GGUF load branch**: `ctxLen`/`threads`/`maxTokens`/`batchSize`, hardcoded `gpuLayers = 0`, page-cache prewarm, `LlamaBridge.initGenerateModel`, SAF fallback via `SafGgufPrivateCopy`, 1-token `runLocalWarmup`, `.onFailure` rollback |
| `L502–L546` | `withInferenceLock()` (ensures loaded or checks `expectedLoadGeneration`, sets `activeGenerating`, cancels/reschedules idle timer) + `reportSpeed()` |
| `L548–L608` | `prewarmFilePageCache()`, `touchActivity()`, `resetSessionSynchronously()`, `clearContextCache()` |
| `L610–L670` | `unloadModel()`, `unloadInternal()` (LiteRT/GGUF teardown + SAF fd close), `scheduleIdleUnload()` |
| `L672–L721` | `resolveCandidatePaths()` (`/proc/self/fd/<fd>`), `closeActiveSafFd()`, `inspectSafUri()`, `resolveDisplayName()` |
| `L723–L746` | `onTrimMemory()` (gated by `TRIM_MEMORY_COMPLETE`) & deprecated `onLowMemory()` |

#### `EngineController.kt` (813 lines, 36.0 KB)
| Line Range | Section / Logic |
| --- | --- |
| `L39–L73` | UI state models: `EngineConfigUiState`, `ModelUnloadState`, `CloudDisclosureRequest`, `MeteredDownloadRequest` |
| `L78–L128` | StateFlows, `localBenchmark` runner, `auditLogs` Room `stateIn`, `init { refreshAll() }` |
| `L129–L176` | `postFeedback()`, `refreshAll()` (hardware refresh, Shizuku auto-bind, model scan, invalid-model clearing, RAM boost & app count), `loadEngineConfig()` |
| `L178–L241` | `setAiMode()`, `maybeTriggerCloudDisclosure()`, `acknowledgeCloudDisclosure()`, `cancelCloudDisclosureAndStayLocal()`, onboarding toggles |
| `L243–L267` | `testCloudConnection()`, `clearAuditLog()` |
| `L269–L378` | Custom SHA-256 GGUF download lifecycle (`startCustomUrlDownload`, `startDownloadInternal`, metered confirmation, pause/resume/cancel, storage query) |
| `L380–L461` | `applyApiPreset()`, credential storage recovery (`retryCredentialStorage`, `startFreshCredentialStorage`), `clearCurrentOriginApiKey()` |
| `L463–L533` | `saveApiConfig()` (Google URL normalization, `AIza`/`gsk_` auto-switch, Keystore write, model persistence) |
| `L535–L623` | Privacy/chat flags (`redactSensitive`, `autoExecuteSafeTools`, `statelessFreshContext`), `clearLocalContextCache()`, `setSubtitleLanguage()`, `selectLocalModel()`, `setLocalRoleModel()`, `setCloudRoleModel()` |
| `L625–L674` | `importWhisperModel()` (SAF GGML magic check `0x6c6d6767`, <=650 MiB copy to `filesDir/whisper-models/`), `setWhisperModelPath()` |
| `L676–L749` | `updateLocalTuning()`, `importSafGgufModel()`, `loadSelectedLocalModel()`, `unloadLocalModel()`, `testRagQuery()` |
| `L751–L813` | Shizuku RTT benchmark, RAM Boost delegates (`freezeBackgroundForAi`, `restoreFrozenApps`, `stopSecondaryUserOrOpenSettings`), `benchmarkLoadedLocalModel()` |

#### `OpenAiCompatibleClient.kt` (722 lines, 34.3 KB)
| Line Range | Section / Logic |
| --- | --- |
| `L57–L67` | Constructors (`PrivacyFirewall.buildClient("cloud_ai", ...)` with `followRedirects(false)`, `followSslRedirects(false)`) |
| `L69–L151` | `streamChat()` validation, `resolveEffectiveEndpoint()`, image origin check, transport validation, messages JSON + Base64 image assembly |
| `L152–L205` | `launchAttempt()` HTTP request build, OkHttp async `enqueue`, `onFailure` (terminal `PrivacyTransportBlockedException`, retry backoff up to `MAX_RETRIES = 2`) |
| `L206–L347` | `onResponse` → `consumeResponse()`: HTTP error/Gemini-fallback/retry handling, SSE `BufferedReader` parsing, `finish_reason` truncation checks, streaming tool-call accumulator, `ToolCallParser` fallback, `awaitClose` cancel |
| `L349–L462` | `transcribeWavAudio()` (Multipart `/audio/transcriptions` with 404 fallback) & `transcribeViaChatInputAudio()` (`chat/completions` `input_audio` base64 WAV) |
| `L464–L582` | `transcribeAndTranslateAudio()`, `transcribeAndTranslateAttempt()`, JSON fence parser, `supportsChatInputAudio()`, `shouldRetryGeminiFallback()` |
| `L584–L692` | `testConnection()` (non-streaming `max_tokens = 8` ping with `ManualCloudModel.normalize` and 12s/20s timeouts) |
| `L694–L721` | `companion object`: `GEMINI_FALLBACK_MODEL`, retry constants, `resolveEffectiveEndpoint()`, `resolveFastRealtimeAudioModel()` |

#### `RamBoostManager.kt` (628 lines, 27.1 KB)
| Line Range | Section / Logic |
| --- | --- |
| `L30–L68` | `FreezePreset` (`SAFE_BLOAT`, `EXTREME_AI`), `@Keep @Serializable FrozenAppRecord`, `SecondaryUserInfo`, `RamBoostUiState` |
| `L74–L110` | `Mutex`, initial state from `keyStore.frozenAppStatesJson`, `setPreset`, `setDeepSuspendIcons`, `refreshState()` |
| `L112–L265` | `freezeBackgroundApps()`: Shizuku bound check, target selection, chunked `pm suspend`, chunked `cmd appops` + `am set-standby-bucket restricted`, chunked `am force-stop`, `EXTREME_AI` Google bg stops, `am kill-all; pm trim-caches 2048M`, record merge & Keystore save |
| `L267–L357` | `restoreFrozenApps()`: reads saved + live suspended packages, chunked `pm unsuspend` (+ single retry), chunked `cmd appops ... allow` + `active` standby bucket, remaining state save |
| `L359–L378` | `tryStopSecondaryUser()` (`am stop-user -w -f <id>`) |
| `L380–L468` | Package queries (`pm list packages -3 -e` + `PackageManager` fallback), `pm list users`, `dumpsys package` suspended fallback, `resolveDynamicProtectedPackages()` (IME/A11y/Home/Dialer/SMS), `readAvailRamMb()` |
| `L470–L627` | Regexes, `CORE_PROTECTED_EXACT`, `CORE_PROTECTED_PREFIXES`, `SAFE_ESSENTIAL_MARKERS`, pure selection/parsing helpers, JSON codec |

#### `ModelDownloadManager.kt` (436 lines, 20.3 KB)
| Line Range | Section / Logic |
| --- | --- |
| `L34–L57` | `DownloadPhase`, `ModelDownloadState` (`progressFraction`) |
| `L64–L109` | Constructors (`PrivacyFirewall.buildClient("model_download", followRedirects=true, followSslRedirects=false, auditEachNetworkExchange=true)`), `commandLock`/`writerGate`/`runId`, storage & network queries |
| `L110–L174` | `startOrResumeDownload()`: filename regex, HTTPS/no-creds check, curated pin validation, network/metered guards, cancels & joins prior writer/cleanup jobs, acquires `writerGate` + `FileChannel.lock()` |
| `L176–L306` | `transferModel()` (existing verified file reuse, receipt check, resume + single 0-offset retry) & `downloadResponse()` (`Accept-Encoding: identity`, `Range`/`If-Range`, 200/206/412/416 handling, storage reserve check, 128 KiB streaming copy + `fd.sync()`) |
| `L308–L356` | `verifyAndCommit()` (GGUF header + full SHA-256 check, atomic replace under `commandLock`), `verify()`, `complete()`, `publish()`, `discard()` |
| `L358–L436` | `pauseDownload()`, `cancelAndCleanPartial()`, `formatProgress()`, `MeteredNetworkException`, `AndroidModelDownloadEnvironment` |

#### Key Mid-Sized Hubs (<20 KB)
- **`LocalLlmEngine.kt` (330 lines):** `L25–L49` `NativeGenerationGuard`; `L63–L231` `streamGenerate()` (`emitCompleted`, `GenStream`, `withInferenceLock` dispatching LiteRT vs `LlamaBridge.generateJsonStreamWithContext` vs `generateStreamWithContext`, broken `awaitClose`); `L233–L238` `cancelGeneration()`; `L240–L296` unused `buildMessageList`/`formatByArchitecture`; `L314–L330` `LocalReplyFilter`.
- **`ProviderAdapters.kt` (353 lines):** `L18–L99` `LocalGgufProvider`; `L101–L205` `CloudOpenAiProvider` (with `cancel() = Unit` at `L204`); `L212–L353` `HybridRouterProvider`.
- **`HardwareProfiler.kt` (323 lines):** `L14–L67` enums & `HardwareProfile`; `L74–L109` `profile()`; `L114–L236` pure `classifyHardware()`; `L238–L311` `/proc/cpuinfo`, `SOC_MODEL`, thermal, battery, Vulkan/NPU heuristics.

---

## 2. Data, State & Lifecycle Flow

### 2.1 Execution Pipelines

1. **Inference Dispatch (Chat / Orchestrator / Files Q&A / Agent):**
   ```text
   PrivaAgentOrchestrator / ChatController / FilesQaController / AgentController
     └─► AiProvider.streamGenerate(ProviderRequest)
           ├─► HybridRouterProvider.streamGenerate()
           │     ├─ Rejects non-null localChatContext (requires direct local dispatch)
           │     ├─ HybridPrivacyBoundary.containsPrivateMaterial() + needsLocalToolPlanning + PrivacyFirewall.isBlocked()
           │     ├─ HybridPrivacyBoundary.decide() -> onHybridRouteDecided(explanation)
           │     ├─ Target.LOCAL -> onBackendSelected(LOCAL_GGUF) -> LocalGgufProvider (fail-closed; no cloud replay)
           │     ├─ Target.CLOUD -> onBackendSelected(CLOUD_OPENAI) -> CloudOpenAiProvider
           │     └─ LOCAL_REQUIRED / IMAGE_REVIEW_REQUIRED / ROUTE_CHANGED / NOT_CONFIGURED -> AiStreamEvent.Error
           ├─► LocalGgufProvider.streamGenerate()
           │     └─► LocalLlmEngine.streamGenerate() [callbackFlow + Dispatchers.IO]
           │           └─► LocalModelManager.withInferenceLock() [inferenceMutex]
           │                 ├─ loadModelUnderInferenceLock() [modelMutex] (if !requireAlreadyLoaded)
           │                 │     ├─ Format == LITERT_LM -> liteRtRamHeadroom() -> prepareLiteRtModelPath() -> LiteRtLocalRuntime.load()
           │                 │     └─ Format == GGUF -> resolveCandidatePaths(/proc/self/fd) -> LlamaBridge.initGenerateModel()
           │                 │        [fallback: SafGgufPrivateCopy -> cacheDir/gguf-saf] -> runLocalWarmup()
           │                 ├─ Format == LITERT_LM -> LiteRtLocalRuntime.streamGenerate() [gate Mutex]
           │                 │     ├─ (Optional debug NPU) closeEngine() -> Context.tryPrivaNpu() -> Binder IPC to :litert_npu LiteRtNpuService -> Process.killProcess
           │                 │     └─ (CPU / fallback) loadCpu() -> Engine.createConversation() -> sendMessageAsync() -> Channel<String>
           │                 └─ Format == GGUF -> LlamaBridge.generate[Json]StreamWithContext() -> GenStream -> LocalReplyFilter -> AiStreamEvent
           └─► CloudOpenAiProvider.streamGenerate()
                 └─► OpenAiCompatibleClient.streamChat() [callbackFlow + Dispatchers.IO]
                       └─► resolveEffectiveEndpoint() -> EndpointOriginPolicy.validateRequestTransport()
                             └─► OkHttp (PrivacyFirewall interceptor, no redirects) -> SSE BufferedReader -> AiStreamEvent
   ```

2. **Engine Settings, Model Acquisition, Benchmarking & RAM Boost:**
   ```text
   AiEngineScreen / DashboardScreen / LocalBenchmarkLab -> PrivaViewModel -> EngineController
     ├─ Import SAF GGUF/LiteRT -> LocalModelManager.importOrSelectSafModel() -> ModelIntegrityVerifier -> [LiteRT private copy / GGUF persistable URI] -> scanModels()
     ├─ Custom URL Download -> CuratedModelCatalog.resolveDownloadUrl() -> ModelDownloadManager.startOrResumeDownload()
     │    └─► OkHttp ("model_download" + PrivacyFirewall) -> .part + .part.meta -> GgufHeaderParser + SHA-256 -> atomicReplace -> scanModels() + selectLocalModel()
     ├─ Benchmarks -> LocalBenchmarkRunner (start / startColdLoad / startSearch)
     │    └─► sampleProcessMemory (500ms PSS + /proc/self/status VmRSS) -> LocalLlmEngine / benchmarkLoadUnloadedModel / measureFixtureRetrieval (in-memory Room)
     └─ RAM Boost -> RamBoostManager (freezeBackgroundApps / restoreFrozenApps / tryStopSecondaryUser)
          └─► ShizukuExecutor.runPrivilegedShell() -> pm suspend / appops / set-standby-bucket / am force-stop / am kill-all / pm trim-caches
   ```

### 2.2 Concurrency Primitives & Lock Ordering

| Component | Primitives Used | Lock Ordering / Lifecycle Notes |
| --- | --- | --- |
| `LocalModelManager` | `inferenceMutex`, `modelMutex`, `liteRtImportMutex`, `activeGenerating` (`AtomicBoolean`), `loadGeneration` (`AtomicLong`), `scope = CoroutineScope(SupervisorJob() + IO)`, `idleUnloadJob: Job?`, `FileChannel.lock()` (`.lock`), `ComponentCallbacks2` | **Canonical order:** `inferenceMutex` → `modelMutex` (enforced by `withLocalModelReleaseLocks`, `ensureModelLoaded`, `withInferenceLock`, `clearContextCache`, `scheduleIdleUnload`). `liteRtImportMutex` is acquired inside `modelMutex` during LiteRT load (`L336`) and standalone during SAF import (`L143`). `idleUnloadJob` is unsynchronized across `touchActivity()` and `modelMutex`. Singleton never unregisters `ComponentCallbacks2` or cancels `scope`. |
| `LiteRtLocalRuntime` | `gate` (`Mutex`), `@Volatile poisonCause`, `Channel<String>(UNLIMITED)`, `CompletableDeferred<Unit>`, `Dispatchers.IO`, `NonCancellable` | Acquired inside `LocalModelManager`'s `inferenceMutex`/`modelMutex`. `unload()`/`resetConversation()` use non-suspending `gate.tryLock()` (`whileIdle`). |
| `LiteRtNpuService` | Separate `:litert_npu` process, `Messenger`/`Handler(MainLooper)`, daemon `thread("PrivaNpuTrial")`, `ServiceConnection`, `CompletableDeferred` x3, `Process.killProcess(myPid())` | One-shot worker process killed on completion, `ABORT`, or `onUnbind`. 30s IPC timeout + 2s abort drain timeout. |
| `LocalLlmEngine` | `callbackFlow`, `Dispatchers.IO`, `NativeGenerationGuard` (`AtomicLong` CAS), `AtomicBoolean(doneSignal)` | Runs blocking `LlamaBridge` JNI directly inside `callbackFlow` before `awaitClose` (see P0-1). |
| `SafGgufPrivateCopy` | Companion `processMutex` (`Mutex`), `FileChannel.tryLock()` with 50ms `delay` polling (`copy.lock`) | Holds both locks across copy + validate + `consume(dest)` (`LlamaBridge.initGenerateModel`). |
| `ModelDownloadManager` | `commandLock` (`Any`), `writerGate` (`Mutex`), `FileChannel.lock()` (`*.download.lock`), `runId: Long`, `scope = CoroutineScope(SupervisorJob() + IO)` | `commandLock` synchronizes state/commands; `activeJob` joins prior `activeJob`/`cleanupJob` before taking `writerGate` + `FileChannel.lock()`. `verifyAndCommit` performs `atomicReplace` + `onCompleted` while holding `commandLock`. |
| `OpenAiCompatibleClient` | `callbackFlow` + `Dispatchers.IO`, OkHttp `Dispatcher` threads (`enqueue`), `AtomicReference<Call?>`, child `launch { delay(backoff) }` | SSE reading runs on OkHttp's callback thread; retries launch inside `ProducerScope`. |
| `RamBoostManager` | `mutex` (`Mutex`), `Dispatchers.IO`, `MutableStateFlow` | Serializes `freezeBackgroundApps` and `restoreFrozenApps`; `refreshState()` and `tryStopSecondaryUser()` do not take `mutex`. |
| `EngineController` / `LocalBenchmarkRunner` | ViewModel `scope`, `Dispatchers.IO`, `CoroutineStart.UNDISPATCHED` (`LocalBenchmarkRunner.launchWork`), `MutableStateFlow` (`_isTestingConnection`, `_credentialStoreOperation`, `_modelUnloadState`), `whisperImportJob: Job?` | `LocalBenchmarkRunner` is `@MainThread` for state transitions and runs work on `Dispatchers.IO` with a 500ms `sampleProcessMemory` child coroutine. |

### 2.3 Cross-Subsystem Dependencies

- **External callers into Pass 1:**
  - `PrivaGptApplication.kt` (`AppContainer`): constructs and owns `LocalModelManager`, `ModelDownloadManager`, `LocalLlmEngine`, `OpenAiCompatibleClient`, `RamBoostManager`, `LocalGgufProvider`, `CloudOpenAiProvider`, `HybridRouterProvider`, `HardwareProfiler`.
  - `PrivaViewModel.kt`: constructs `EngineController` and delegates all engine/RAM-boost/download/benchmark APIs to it.
  - `PrivaAgentOrchestrator.kt`: invokes `AiProvider` implementations, constructs `LocalChatContext`, calls `CloudOpenAiProvider.supportsAssignedVision()`.
  - `ChatController.kt`, `FilesQaController.kt`, `AgentController.kt`: reference `LocalModelManager`, `LocalLlmEngine`, `OpenAiCompatibleClient`, `LocalChatContext`.
  - `LocalRollingHistory.kt`, `ChatMemoryContext.kt`: construct `LocalChatContext.Section`.
  - `SpeechToTextEngine.kt`: calls `OpenAiCompatibleClient` audio transcription/translation.
  - `LocalBenchmarkLab.kt`: invokes `LocalBenchmarkRunner.start`, `startColdLoad`, `startSearch`, `cancel`.
  - `MacroRoutinesScreen.kt:108`: calls `container.ramBoostManager.freezeBackgroundApps(FreezePreset.SAFE_BLOAT)`.
- **External dependencies called by Pass 1:**
  - `core/security/`: `SecureKeyStore`, `ApiPreset`, `CredentialStorageStatus`, `EndpointOriginPolicy`, `GeminiStudioEndpoint`, `ManualCloudModel`.
  - `core/privacy/`: `PrivacyFirewall`, `PrivacyTransportBlockedException`.
  - `core/perception/`: `PrivacyRedactor`, `ScreenSnapshot`.
  - `shizuku/`: `ShizukuExecutor`.
  - `ai/rag/`: `HybridRagStore`, `RagMatch`.
  - `data/db/`: `PrivaDatabase`, `AuditLogEntity`, `ToolEntity`.
  - `ui/theme/`: `AppLocale`, `localizedTitle`.
  - Native / SDK: `com.llamatik.library.platform.LlamaBridge` & `GenStream`, `com.google.ai.edge.litertlm.*`.

---

## 3. Deep Defect & Gap Findings (Categorized by Severity)

### P0 — Blockers

- **[P0-Blocker] `LocalLlmEngine.streamGenerate` `awaitClose` cancel hook is unreachable during blocking `LlamaBridge` JNI calls**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LocalLlmEngine.kt:L175-L231`, `app/src/main/java/com/privagpt/mobile/features/engine/LocalBenchmarkRunner.kt:L64-L79, L194-L196`
  - **What actually happens:** `streamGenerate()` runs the blocking native call `LlamaBridge.generate[Json]StreamWithContext(...)` (`L196–L209`) synchronously inside the `callbackFlow` body **before** execution ever reaches `awaitClose` (`L226`). Furthermore, the `finally` block (`L215–L218`) always executes `generationGuard.end(token)` and clears `myGenerationToken` to `0L` before `awaitClose` is reached. Consequently, `awaitClose`'s `NativeGenerationGuard.cancelIfOwner` block can never fire while GGUF generation is active.
  - **Failure scenario / Risk:** Any coroutine-based cancellation—including `LocalBenchmarkRunner`'s 75s `withTimeoutOrNull` (`L64`), user tapping Cancel in Benchmark Lab (`L195`), or any Flow collector cancellation that does not separately call `cancelGeneration()`—fails to invoke `LlamaBridge.nativeCancelGenerate()`. The `Dispatchers.IO` thread stays blocked in native C++ generating all remaining tokens while holding `inferenceMutex`, stalling subsequent chat turns, benchmarks, or model unloads (and burning CPU/battery).
  - **Minimal safe fix direction:** Register a `coroutineContext[Job]?.invokeOnCompletion { if (!liteRt) generationGuard.cancelIfOwner(myGenerationToken.getAndSet(0L)) { runCatching { LlamaBridge.nativeCancelGenerate() } } }` handle immediately before calling `LlamaBridge.*` and dispose it in `finally`.

- **[P0-Blocker] `LocalChatContext` silently wipes out `contextBlock` (RAG/screen excerpts) and `compactLocalToolsBlock` on both GGUF and LiteRT**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LocalChatContext.kt:L33-L48`, `app/src/main/java/com/privagpt/mobile/ai/local/LiteRtPromptPolicy.kt:L9-L18`, `app/src/main/java/com/privagpt/mobile/ai/provider/ProviderAdapters.kt:L46-L65` (callsite confirmed at `ai/orchestrator/PrivaAgentOrchestrator.kt:L195-L235`)
  - **What actually happens:** `LocalGgufProvider` combines `request.contextBlock` + `request.compactLocalToolsBlock` into `localContext` and passes both `contextBlock = localContext` and `localChatContext = request.localChatContext`. Both `ggufInputContext()` (`LocalChatContext.kt:L39`) and `liteRtInput()` (`LiteRtPromptPolicy.kt:L12`) compute `localChatContext?.render(budget) ?: ordinaryContext.trim().take(budget)`. Because `LocalChatContext.render()` always returns a non-null `String` (even `""` when sections are empty), the Elvis fallback `?:` is never evaluated whenever `localChatContext != null`.
  - **Failure scenario / Risk:** Whenever rolling local history or Personal Memory Vault is active in a local chat turn (`privateContext != null`), all `compactLocalToolsBlock` tool instructions and any `contextBlock` (RAG / screen context) are silently dropped before reaching the model—breaking local tool calling and grounded context silently.
  - **Minimal safe fix direction:** Render `localChatContext` into a bounded prefix and concatenate non-blank `ordinaryContext`/`contextBlock` within the remaining character budget (or combine them into budgeted sections) rather than replacing `ordinaryContext` via `?:`.

- **[P0-Blocker] `OpenAiCompatibleClient` silently reroutes OpenRouter origin & silently substitutes hardcoded `GEMINI_FALLBACK_MODEL` on blank/404/429/503/audio calls**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/cloud/OpenAiCompatibleClient.kt:L85-L109, L156, L220-L223, L342, L478, L700-L720`, `app/src/main/java/com/privagpt/mobile/ai/provider/ProviderAdapters.kt:L146-L168`
  - **What actually happens:** (1) `resolveEffectiveEndpoint()` (`L700–L713`) silently rewrites an OpenRouter URL to Google Gemini or Groq based on API key prefix (`AIza`/`gsk_`). `CloudOpenAiProvider` only blocks this origin switch when `request.expectedCloudModel != null` (`L153–L162`), and `OpenAiCompatibleClient` only blocks it when `imageJpegFile != null` (`L86–L91`). Thus text/audio requests with `expectedCloudBaseUrl` set (but `expectedCloudModel == null`) can silently cross provider origins. (2) On Google origins, `streamChat` (`L106, L156, L220–L223`) silently replaces a blank model or retries HTTP 404/429/503 with hardcoded `GEMINI_FALLBACK_MODEL = "gemini-flash-lite-latest"`, even when `expectedCloudModel` was explicitly approved, and `transcribeAndTranslateAudio` (`L478, L715–L720`) unconditionally ignores the user's configured model on Google origins.
  - **Failure scenario / Risk:** Privacy boundary surprise (data sent to a different host than the approved/configured `apiBaseUrl`) and violation of the user-managed manual cloud model policy (`PLAN.md`, `README.md:39`).
  - **Minimal safe fix direction:** Enforce the origin-match check in `CloudOpenAiProvider` whenever `expectedCloudBaseUrl != null` (not only `expectedCloudModel != null`), disable silent `GEMINI_FALLBACK_MODEL` substitution when an explicit model is configured (or when `expectedCloudModel != null`), and honor configured audio models.

---

### P1 — High

- **[P1-High] `LocalModelManager.onTrimMemory` is unreachable on Android 14 / 15 / 16 (`TRIM_MEMORY_COMPLETE` deprecated)**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LocalModelManager.kt:L723-L746`
  - **What actually happens:** `onTrimMemory(level)` returns immediately if `level < ComponentCallbacks2.TRIM_MEMORY_COMPLETE` (`80`). Starting in Android 14 (API 34), Android deprecated `TRIM_MEMORY_COMPLETE` and only dispatches `TRIM_MEMORY_UI_HIDDEN` (`20`) and `TRIM_MEMORY_BACKGROUND` (`40`). `onLowMemory()` is similarly deprecated and rarely delivered prior to LMKD kill.
  - **Failure scenario / Risk:** On Android 14/15/16 devices (including target test phones Infinix Smart 9 on Android 14 and Honor Win RT on Android 16), resident 500 MB–4.5 GB local models are never evicted under OS memory pressure, causing sudden LMKD process kills.
  - **Minimal safe fix direction:** Trigger the `availRamMb <= 850` pressure check starting at `TRIM_MEMORY_BACKGROUND` (`40`) on API 34+ (still skipping `TRIM_MEMORY_UI_HIDDEN` = `20` when RAM is healthy).

- **[P1-High] 5-second LiteRT CPU cancel timeout permanently bricks ALL local AI runtimes (including GGUF) until app restart**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LiteRtLocalRuntime.kt:L43-L50, L236-L256`, `app/src/main/java/com/privagpt/mobile/ai/local/LocalModelManager.kt:L303, L582, L626`
  - **What actually happens:** If a user cancels a LiteRT CPU generation and `finished.await()` does not complete within `5_000L` ms (`LiteRtLocalRuntime.kt:L242`), `check(drained)` throws and sets `poisonCause` permanently. Because `LocalModelManager` calls `liteRtRuntime.checkCanSwitchRuntime()` unconditionally on every `loadModelUnderInferenceLock` (`L303`), `resetSessionSynchronously` (`L582`), and `unloadInternal` (`L626`), every local model—including unrelated GGUF `LlamaBridge` models—throws `"Restart PrivaGPT to recover the local AI runtime safely."` until the app is force-stopped.
  - **Failure scenario / Risk:** On Entry/Mid devices, CPU prefill on LiteRT-LM frequently blocks native callbacks for >5s before polling cancellation; pressing Stop during prefill permanently bricks all local AI features (even switching to GGUF) for the rest of the session.
  - **Minimal safe fix direction:** Increase the cancellation drain timeout (e.g., 15–20s), and scope `poisonCause` to LiteRT-only paths (only block LiteRT loads/runs, or allow GGUF switching once LiteRT engine is closed/quarantined).

- **[P1-High] Unbounded `.readBytes()` + Base64 + JSON string expansion on images & WAV files in `OpenAiCompatibleClient`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/cloud/OpenAiCompatibleClient.kt:L126-L143, L167, L415, L446, L496, L527`
  - **What actually happens:** `streamChat` (`L128`), `transcribeViaChatInputAudio` (`L415`), and `transcribeAndTranslateAttempt` (`L496`) load entire image/WAV files with `file.readBytes()`, Base64-encode into a `String`, embed into a `JsonObject`, call `payload.toString()`, and convert to UTF-8 bytes in `toRequestBody(...)` with zero file-size limit.
  - **Failure scenario / Risk:** Creates 3–4 simultaneous heap copies (e.g., a 12 MB photo or long WAV recording spikes ~65–80 MB of contiguous heap), risking `OutOfMemoryError` crashes on 3 GB Entry-Tier phones (Infinix Smart 9).
  - **Minimal safe fix direction:** Enforce a hard maximum byte cap before reading (e.g., 6–8 MB for images, 10–12 MB for WAV chunks) and fail cleanly with a user-readable error instead of OOMing.

- **[P1-High] `RamBoostManager` can permanently restrict apps (unrestorable on Android 14+), kills protected apps via `am kill-all`, and swallows `CancellationException`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/core/hardware/RamBoostManager.kt:L132-L195, L256-L263, L280-L355`
  - **What actually happens:**
    1. At `L164`, `echo "OP:$p"` is gated with `&&` on deprecated `cmd appops set "$p" RUN_IN_BACKGROUND ignore`. On Android 14–16, if `RUN_ANY_IN_BACKGROUND ignore` and `am set-standby-bucket "$p" restricted` succeed while `RUN_IN_BACKGROUND` exits non-zero, `restrictedSet` omits `$p`, so `FrozenAppRecord.restrictedBg` is saved as `false` (`L203`). Because `restoreFrozenApps()` (`L287`) only restores `appops`/standby buckets for `it.restrictedBg` (or suspended apps), those apps are never restored!
    2. `restoreFrozenApps()` (`L318–L326`) ignores shell failures on `toAllowOps` and clears `frozenAppStatesJson` anyway, reporting success.
    3. `L190` runs `am kill-all` unconditionally in both `SAFE_BLOAT` and `EXTREME_AI`, terminating background processes of WhatsApp/Telegram/Alarms despite `SAFE_BLOAT`'s description (`L33`).
    4. `runCatching` at `L132` and `L280` swallows `CancellationException` instead of rethrowing it.
  - **Failure scenario / Risk:** User freezes apps with default `SAFE_BLOAT` (no icon dimming), then taps Restore—apps stay stuck in `restricted` standby bucket / `RUN_ANY_IN_BACKGROUND ignore` with broken push notifications; `am kill-all` kills messaging/alarm processes during Safe Bloat; cancelled coroutines corrupt UI state instead of cancelling cleanly.
  - **Minimal safe fix direction:** Echo `OP:$p` whenever *any* of `RUN_ANY_IN_BACKGROUND`, `RUN_IN_BACKGROUND`, or `set-standby-bucket` succeeds (and always include all `validSaved` packages in `toAllowOps` on restore); restrict `am kill-all` to `EXTREME_AI`; rethrow `CancellationException` before handling failure.

- **[P1-High] `LocalModelManager` hardcodes `gpuLayers = 0`, making `HardwareProfiler.recommendedGpuLayers` and the UI GPU Layers tuning setting inert**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LocalModelManager.kt:L376-L388`, `app/src/main/java/com/privagpt/mobile/core/hardware/HardwareProfiler.kt:L196`, `app/src/main/java/com/privagpt/mobile/features/engine/EngineController.kt:L166, L676-L689`
  - **What actually happens:** `HardwareProfiler` sets `recommendedGpuLayers = 16` for Flagship devices, `SecureKeyStore.resolvedLocalGpuLayers(profile)` resolves user overrides, and `EngineController.updateLocalTuning()` persists `gpuLayers`. Yet `LocalModelManager.kt:L387` hardcodes `gpuLayers = 0` in `LlamaBridge.updateGenerateParams(...)`.
  - **Failure scenario / Risk:** Silent dead setting—Flagship users configuring GPU layers get zero effect and misleading UI state (if bundled `llamatik` is CPU-only, UI/profiler still advertise 16 GPU layers).
  - **Minimal safe fix direction:** Either wire `keyStore.resolvedLocalGpuLayers(profile).coerceAtLeast(0)` into `LlamaBridge.updateGenerateParams(...)` (if Vulkan/GPU offload is compiled in) or explicitly set `recommendedGpuLayers = 0` and mark/hide the control as CPU-only in Engine UI/docs.

- **[P1-High] Unreclaimed multi-GB SAF/LiteRT model copies, stale LiteRT URI cache, missing LiteRT persistable permission, and missing LiteRT load rollback**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LocalModelManager.kt:L142-L150, L192-L195, L336-L351, L416-L447, L488-L498, L623-L652`
  - **What actually happens:**
    1. When SAF `/proc/self/fd` fails, `SafGgufPrivateCopy` writes a multi-GB `cacheDir/gguf-saf/saf-*.gguf` copy (`L420–L445`), which `unloadInternal()` (`L623–L652`) never deletes—consuming gigabytes until another SAF copy happens.
    2. `prepareLiteRtModelPath()` (`L192–L195`) and `inspectSafUri()` (`L703–L709`) cache `filesDir/litertlm-models/<uriHash>/model.litertlm` forever with no size/mtime freshness check against the SAF document, no deletion API, and `importOrSelectSafModel()` (`L142–L150`) skips `takePersistableUriPermission` for LiteRT URIs.
    3. `loadModelUnderInferenceLock()` tracks `newGgufInitialized` for rollback on failure (`L490`), but has no `newLiteRtInitialized` rollback if cancellation/failure occurs right after `liteRtRuntime.load()` (`L339`) before `_state.update` (`L341`), leaking a resident native LiteRT `Engine`.
  - **Failure scenario / Risk:** Storage exhaustion on 32–64 GB phones; stale weights served if user replaces a SAF LiteRT file; leaked native RAM if cancelled between `L339` and `L341`.
  - **Minimal safe fix direction:** Delete `cacheDir/gguf-saf/saf-*.gguf` after `LlamaBridge.shutdown()` in `unloadInternal()`; add `newLiteRtInitialized` rollback in `.onFailure`; call `takePersistableUriPermission` for LiteRT SAF imports and add a storage cleanup/prune helper for unreferenced `litertlm-models/` directories.

- **[P1-High] `CloudOpenAiProvider.cancel()` is a no-op (`Unit`) and `LocalLlmEngine.cancelGeneration()` bypasses `NativeGenerationGuard`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/provider/ProviderAdapters.kt:L204, L349-L352`, `app/src/main/java/com/privagpt/mobile/ai/local/LocalLlmEngine.kt:L233-L238`
  - **What actually happens:** `CloudOpenAiProvider.cancel()` does nothing (`Unit`), so calling `AiProvider.cancel()` on Cloud or Hybrid providers leaves active OkHttp requests running unless the caller also cancels the collecting coroutine. Conversely, `LocalLlmEngine.cancelGeneration()` calls `LlamaBridge.nativeCancelGenerate()` unconditionally without checking `NativeGenerationGuard` ownership.
  - **Failure scenario / Risk:** Direct `provider.cancel()` calls fail to abort cloud SSE streams; an unrelated/stale `cancelGeneration()` call can abort another active caller's GGUF generation (e.g., background tool or benchmark).
  - **Minimal safe fix direction:** Track active `Call`s in `OpenAiCompatibleClient` (e.g., `CopyOnWriteArraySet<Call>`) and cancel them from `CloudOpenAiProvider.cancel()`; route `LocalLlmEngine.cancelGeneration()` through `generationGuard` (or accept a cancellation token) so only an owned generation is aborted.

- **[P1-High] `EngineController` persists Cloud mode before disclosure consent, performs Keystore I/O on Main thread, skips transport validation on save, leaks old Whisper `.bin` files, and allows selecting NPU-only LiteRT files**
  - **Location:** `app/src/main/java/com/privagpt/mobile/features/engine/EngineController.kt:L112, L178-L232, L446-L525, L586-L598, L628-L669`
  - **What actually happens:**
    1. `setAiMode(CLOUD_OPENAI)` (`L181`) writes `keyStore.activeAiMode = mode` *before* `maybeTriggerCloudDisclosure(mode)` (`L191`). If the dialog is dismissed or app is killed without clicking Cancel, Cloud mode stays persisted without acknowledgment.
    2. `loadEngineConfig()` (`L112`), `saveApiConfig()` (`L463`), `clearCurrentOriginApiKey()` (`L446`), and `hasSavedApiKey()` (`L409`) invoke Keystore/`EncryptedSharedPreferences` synchronously on the caller (Main) thread.
    3. `saveApiConfig()` never calls `EndpointOriginPolicy.validateRequestTransport(resolvedBaseUrl)`, allowing users to save disallowed `http://192.168.x.x` or invalid URLs with a "Saved" toast.
    4. `importWhisperModel()` (`L636, L658`) creates a new `whisper-*.bin` (up to 650 MiB) on every import without deleting the previously imported `whisper-*.bin` in `filesDir/whisper-models/`.
    5. `selectLocalModel()` (`L586–L598`) checks `generationBlock(model)` but omits `liteRtLooksAcceleratorOnly(model.displayName)`, allowing selection of accelerator-only LiteRT models that fail later at load time.
  - **Failure scenario / Risk:** Unconsented cloud mode persistence; Main-thread jank/ANR on slow hardware Keystores; up to 650 MiB storage leak per Whisper re-import; confusing save-succeeds-then-fails UX for LAN HTTP URLs and NPU LiteRT files.
  - **Minimal safe fix direction:** Defer persisting `activeAiMode` until `acknowledgeCloudDisclosure()` (when disclosure is required); validate `EndpointOriginPolicy.validateRequestTransport()` in `saveApiConfig()`; delete prior `whisper-*.bin` after new Whisper import succeeds; check `liteRtLooksAcceleratorOnly` in `selectLocalModel()`; move Keystore writes off Main thread.

- **[P1-High] `OpenAiCompatibleClient` sends empty `Bearer ` auth header in audio chat methods, uses substring host matching for Google origin, and uses non-blocking `trySend` on error paths**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/cloud/OpenAiCompatibleClient.kt:L81-L99, L202, L363, L445, L526, L542, L573, L579`
  - **What actually happens:**
    1. `transcribeViaChatInputAudio()` (`L445`) and `transcribeAndTranslateAttempt()` (`L526`) unconditionally attach `Authorization: Bearer $apiKey` even when `apiKey` is blank (unlike `L172`, `L387`, `L651`).
    2. `L363`, `L542`, `L573`, and `L579` use `cleanBase.contains("generativelanguage.googleapis.com", ignoreCase = true)` instead of `GeminiStudioEndpoint.isGoogleOrigin(cleanBase)`.
    3. `L202` (and `L81, L88, L93, L99`) call `trySend(AiStreamEvent.Error(...))` instead of `trySendBlocking(...)` right before `close()`.
  - **Failure scenario / Risk:** Local/LAN Ollama endpoints can reject malformed `Authorization: Bearer ` headers; a non-Google URL containing `"generativelanguage.googleapis.com"` in path/query triggers Google-specific audio/retry paths; under backpressure on `onFailure`, `trySend` at `L202` can drop the final error event and leave UI hanging without an error message.
  - **Minimal safe fix direction:** Guard `Authorization` header with `if (apiKey.isNotBlank())`; replace `.contains("generativelanguage.googleapis.com")` with `GeminiStudioEndpoint.isGoogleOrigin(cleanBase)`; use `trySendBlocking` at `L202`.

- **[P1-High] `LocalReplyFilter` suppresses all streaming tokens for non-thinking Qwen3 models until completion (breaks live streaming & benchmark TTFT)**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LocalLlmEngine.kt:L146-L160, L314-L330`, `app/src/main/java/com/privagpt/mobile/features/engine/LocalBenchmarkRunner.kt:L204-L207`
  - **What actually happens:** For any model whose path/name matches `qwen[ ._-]*3`, `maybeImplicitThought` is `true`, and `LocalReplyFilter.visible()` (`L326`) returns `""` for every call while `completed == false` unless `</think>` appears.
  - **Failure scenario / Risk:** When running Qwen3 models in non-thinking mode (or Qwen3 variants that don't emit `</think>`), zero `AiStreamEvent.Token` events are emitted during generation: the chat bubble appears frozen until full completion, and `LocalBenchmarkRunner` records `ttft_ms = null` for every sample.
  - **Minimal safe fix direction:** Only buffer until `</think>` when the output actually begins with `<think>` (or after a small prefix heuristic / configurable toggle), or fall back to streaming once a non-thought prefix threshold is crossed without seeing `<think>`/`</think>`.

---

### P2 — Polish

- **[P2-Polish] `GgufHeaderParser` 16 KiB / 40-KV / 4096-byte string limits can falsely reject valid GGUF files as `GenerationBlock.INVALID`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/GgufHeaderParser.kt:L39, L73-L90, L102-L109`, `app/src/main/java/com/privagpt/mobile/ai/common/ModelRole.kt:L42`
  - **What actually happens:** `GgufHeaderParser` reads only 16 KiB (`maxHeaderBytes`), inspects at most 40 KVs, and aborts parsing if any string KV exceeds 4096 bytes (`L105`), returning `architecture = "unknown"`. `ModelRole.kt:L42` treats `"unknown"` as `GenerationBlock.INVALID`.
  - **Failure scenario / Risk:** Valid third-party GGUFs that store a >4 KB `chat_template`/description or >40 metadata entries ahead of `general.architecture` are rejected as invalid and cleared from `selectedLocalModelPath` in `EngineController.refreshAll()`.
  - **Minimal safe fix direction:** Stream-skip oversized string values (rather than returning `null`) and raise `maxHeaderBytes` to 64 KiB / `inspectCount` to 128 (or stream-seek over the `InputStream`).

- **[P2-Polish] Unsynchronized `idleUnloadJob` mutations in `LocalModelManager` & redundant `/proc/self/fd` re-open for architecture**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LocalModelManager.kt:L464-L469, L572-L576, L654-L670`
  - **What actually happens:** `idleUnloadJob` is mutated without synchronization from `touchActivity()`, `scheduleIdleUnload()`, `unloadInternal()`, and inside the timer coroutine itself. Separately, at `L464–L469`, `detectedArch` ignores the already-validated `info.architecture` from `L311` and re-opens `FileInputStream(usedPath)` (which can fail on `/proc/self/fd/<fd>` after native mmap).
  - **Failure scenario / Risk:** Orphaned idle-unload timer coroutine under concurrent `touchActivity` + `unloadModel`; architecture reported as `"unknown"` on direct SAF `/proc/self/fd` loads.
  - **Minimal safe fix direction:** Guard `idleUnloadJob` with an `AtomicReference<Job?>` (`getAndSet(newJob)?.cancel()`); use `copiedArchitecture ?: info.architecture` at `L464`.

- **[P2-Polish] Dead prompt-formatting code in `LocalLlmEngine` (`buildMessageList`, `formatByArchitecture`) contradicts KDoc**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LocalLlmEngine.kt:L52-L56, L240-L296`
  - **What actually happens:** `buildMessageList()` (`L240`, private) has zero callers; `formatByArchitecture()` (`L266`) is only called in `LocalPromptFormatTest.kt`. Actual GGUF execution passes plain-text `RECENT CHAT HISTORY:` via `ggufInputContext` into `LlamaBridge.*WithContext`.
  - **Failure scenario / Risk:** Misleads reviewers/graders about how multi-turn chat templates work on GGUF models.
  - **Minimal safe fix direction:** Update the KDoc on `LocalLlmEngine` to match actual `LlamaBridge.*WithContext` + `ggufInputContext` behavior and remove or clearly mark `buildMessageList`/`formatByArchitecture` as unused/legacy.

- **[P2-Polish] `EngineController.loadSelectedLocalModel()` lacks double-tap guard and leaves `_modelUnloadState` stuck on `RELEASED`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/features/engine/EngineController.kt:L709-L742`
  - **What actually happens:** Repeated taps on Load queue multiple `ensureModelLoaded` coroutines, and once `unloadLocalModel()` sets `_modelUnloadState = ModelUnloadState.RELEASED`, a subsequent `loadSelectedLocalModel()` never resets `_modelUnloadState` back to `ModelUnloadState.IDLE`.
  - **Failure scenario / Risk:** Stale "Released" unload badge remains shown in UI after the user reloads a model.
  - **Minimal safe fix direction:** Reset `_modelUnloadState.value = ModelUnloadState.IDLE` at the start/success of `loadSelectedLocalModel()` and guard against concurrent loads when `modelManager.state.value.isLoading`.

- **[P2-Polish] Unconditional `ToolCallParser` extraction on non-tool turns & invalid `rawJson` for empty-arg cloud tool calls**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/local/LocalLlmEngine.kt:L117`, `app/src/main/java/com/privagpt/mobile/ai/cloud/OpenAiCompatibleClient.kt:L318, L324-L326`, `app/src/main/java/com/privagpt/mobile/ai/common/AiModels.kt:L172, L196`
  - **What actually happens:** Both engines run `ToolCallParser.extractToolCalls()` even when no tools were requested, so ordinary JSON prose containing `"name"`/`"action"` emits `ToolCallsDetected` (filtered only if the caller applies `limitToolCalls`). Also, `OpenAiCompatibleClient.kt:L318` interpolates `$argsSb` directly into `rawJson` without `.ifBlank { "{}" }`, yielding invalid JSON `{"tool":"foo","args":}` for zero-arg tool calls.
  - **Failure scenario / Risk:** Spurious `ToolCallsDetected` events for direct engine callers and malformed `rawJson` in audit/debug logs for zero-arg cloud tools.
  - **Minimal safe fix direction:** Gate `ToolCallParser.extractToolCalls` on whether tools were supplied for the turn, and use `argsSb.toString().ifBlank { "{}" }` in `OpenAiCompatibleClient.kt:L318`.

- **[P2-Polish] `LocalGgufProvider` mislogs SAF `.litertlm` runs as `"local_model"` in `PrivacyFirewall` and advertises stale `supportsConstrainedDecoding`**
  - **Location:** `app/src/main/java/com/privagpt/mobile/ai/provider/ProviderAdapters.kt:L30, L67`
  - **What actually happens:** `L67` checks `modelPath.substringBeforeLast('?').endsWith(".litertlm")` to distinguish `"litert_lm"` vs `"local_model"` in the Privacy Center audit log; SAF `content://` URIs (e.g., `msf%3A1234`) do not end with `.litertlm`, so they are logged as `"local_model"`. Also `L30` hardcodes `supportsConstrainedDecoding = false` even when GGUF Entry-tier JSON grammar is active.
  - **Failure scenario / Risk:** Inaccurate Privacy Center breakdown for SAF-imported LiteRT models.
  - **Minimal safe fix direction:** Check `modelManager.state.value.loadedFormat == LocalModelFormat.LITERT_LM` at `L67`.

- **[P2-Polish] Minor hardware/RAM-boost heuristic inaccuracies (`GS` TPU false positive, 32-bit cap mismatch, `preview` package in fallback filter)**
  - **Location:** `app/src/main/java/com/privagpt/mobile/core/hardware/HardwareProfiler.kt:L148-L164, L306`, `app/src/main/java/com/privagpt/mobile/core/hardware/RamBoostManager.kt:L422, L477`
  - **What actually happens:** (1) `HardwareProfiler.kt:L306` checks `socUpper.contains("GS")` to label `"NPU (TPU)"`, which can match non-Google SoC strings containing `"GS"`. (2) `HardwareProfiler.kt:L163` tells 32-bit users `<=380MB` while leaving `maxLocalModelSizeMb` at `500`/`950`. (3) `RamBoostManager.kt:L422` passes `emptySet()` to `isProtectedPackage` in `fetchSuspendedThirdPartyPackages()`, while `CORE_PROTECTED_EXACT` (`L477`) only lists `"com.privagpt.mobile"` (omitting `"com.privagpt.mobile.preview"`).
  - **Failure scenario / Risk:** Misleading accelerator badge or model-fit cap on edge hardware.
  - **Minimal safe fix direction:** Match `socUpper.matches(Regex(".*\\bGS\\d{3}\\b.*"))`, cap 32-bit `entryMaxMb` to `380`, and pass `setOf(appContext.packageName)` at `RamBoostManager.kt:L422`.

- **[P2-Polish] Unlocalized English-only status and error strings surfaced to Arabic UI users**
  - **Location:** `LocalModelManager.kt:L59, L306, L333, L347, L404, L451, L483, L495, L602`, `ModelDownloadManager.kt:L120-L136, L169, L242, L258, L295, L314, L318, L363, L373`, `RamBoostManager.kt:L118, L128, L238-L241, L271, L331-L336`, `OpenAiCompatibleClient.kt:L81-L99, L329, L617, L682`, `ProviderAdapters.kt:L44, L79, L140, L148, L170, L174, L332-L343`, `EngineController.kt:L315, L700, L718`
  - **What actually happens:** While newer paths use `AppLocale.pick(ar, en)`, most status banners, download messages, RAM Boost summaries, and provider errors remain hardcoded English strings.
  - **Failure scenario / Risk:** Mixed Arabic/English UI during graduation defense in Arabic mode.
  - **Minimal safe fix direction:** Wrap user-visible status/error strings in `AppLocale.pick(...)` (or Android string resources) in the polish pass.

---

## 4. Test Coverage Gaps

### 4.1 Existing Test Coverage (21 JVM Unit Tests, 0 Instrumented Tests)

| Area | Covered by Existing JVM Tests |
| --- | --- |
| `ai/local/` (13 tests) | `GgufHeaderParserTest` (basic v3 & invalid magic), `LiteRtLmContainerTest` (FlatBuffer v1 header, embedder/NPU rejection), `LiteRtNpuPolicyTest` (SM8750 acceptance & `trialWithLocalCpuFallback`), `LiteRtPromptPolicyTest` (paired history, input budget, accelerator regex), `LiteRtRamPolicyTest` (tier RAM headroom), `LocalModelReleaseLocksTest` (mutex ordering), `LocalPromptFormatTest` (dead `formatByArchitecture` & `LocalReplyFilter` happy path), `LocalWarmupPolicyTest` (warmup restore/reset & prefetch bounds), `ModelCatalogAndProviderErrorTest` (fit tiers, HF URL resolver, `ProviderErrorClassifier`), `ModelDownloadIntegrityTest` (curated pins, `canAppend`, receipt, mocked resume/ETag/SHA mismatch/pause-resume serialization), `ModelIntegrityVerifierTest` (stream sniffing), `NativeGenerationGuardTest` (token ownership), `SafGgufPrivateCopyTest` (atomic copy, cleanup, concurrent serialization) |
| `ai/cloud/` (2 tests) | `OpenAiPrivacyBlockTest` (Local-only block on `streamChat` & `testConnection`, connect-error sanitization), `OpenAiStreamTest` (loopback SSE streaming, slow consumer, `[DONE]`, `finish_reason`, truncation, inline error object) |
| `ai/provider/` (1 test) | `HybridPrivacyBoundaryTest` (`containsPrivateMaterial`, `select`, `decide`, `localOnly`, retry route-change) |
| `ai/common/` (2 tests) | `ModelRoleTest` (role acceptance, opaque SAF BERT block, `resolveMode`), `ReplyLanguageCleanerTest` (AR/EN detection & trailing translation stripping) |
| `core/hardware/` (2 tests) | `HardwareProfilerTest` (3/8/12/16 GB tier classification), `RamBoostManagerTest` (pure target filtering, user parsing, suspend/unsuspend stdout parsing, JSON roundtrip) |
| `features/engine/` (1 test) | `BenchmarkReportTest` (p50/p95, quantization regex, CSV injection neutralization, cold/search reports, `BenchmarkMemory`, `BenchmarkRuntimeIdentity`) |

### 4.2 High-Risk Untested Paths (Zero Coverage)

1. **`LocalModelManager` runtime orchestration (0 tests):** `scanModels`, `importOrSelectSafModel`, `prepareLiteRtModelPath`, `loadModelUnderInferenceLock` (GGUF + LiteRT + SAF fallback + rollback), `withInferenceLock`, `unloadModel`, `scheduleIdleUnload`, `onTrimMemory`.
2. **`LocalLlmEngine.streamGenerate` & `LocalChatContext.ggufInputContext` (0 tests):** Combining `localChatContext` + `ordinaryContext` (`compactLocalToolsBlock`/RAG), flow cancellation during active generation, Entry-tier `useJsonGrammar` streaming, non-thinking Qwen3 TTFT/streaming.
3. **`LiteRtLocalRuntime` & `LiteRtNpuService` (0 tests):** Engine lifecycle, 5s cancellation drain timeout / poison recovery, NPU-to-CPU fallback state transitions, `:litert_npu` IPC timeout/death handling.
4. **`ProviderAdapters` (`LocalGgufProvider`, `CloudOpenAiProvider`, `HybridRouterProvider`) (0 tests):** Origin-redirect blocking (`expectedCloudBaseUrl` vs `expectedCloudModel`), `cancel()` behavior, `PrivacyFirewall.local` tagging for SAF LiteRT, `HybridRouterProvider.testConnection`.
5. **`OpenAiCompatibleClient` non-SSE & edge paths (0 tests):** `resolveEffectiveEndpoint` origin switching, `GEMINI_FALLBACK_MODEL` retry on 404/429/503, HTTP retry backoff cancellation, `transcribeWavAudio`, `transcribeViaChatInputAudio`, `transcribeAndTranslateAudio`, image upload size limits, empty-arg tool call `rawJson`, non-`IOException` failure inside `onResponse`.
6. **`EngineController` & `LocalBenchmarkRunner` (0 tests):** `saveApiConfig` (Gemini/Groq auto-switch & invalid URLs), `setAiMode` + cloud disclosure gating, `importWhisperModel` validation & old-file cleanup, `loadSelectedLocalModel`/`unloadLocalModel` state machine, `LocalBenchmarkRunner` cancel/timeout/cold-load repeats, `measureFixtureRetrieval` (requires instrumented Android Room test).
7. **`RamBoostManager` live execution (0 tests):** `freezeBackgroundApps` / `restoreFrozenApps` shell sequences (specifically Android 14+ `RUN_IN_BACKGROUND` failure + restore verification), `tryStopSecondaryUser`, `CancellationException` propagation.
8. **Instrumented (`androidTest`) coverage for Pass 1:** **0 tests** (no on-device tests for Room fixture benchmark, Android Keystore origin isolation on `EngineController`, SAF URI persistence, or `onTrimMemory`).

---

## 5. Exact "Must-Read" Excerpt List for the Orchestrator (Carbon)

Before issuing final fix Work Orders for Pass 1, Carbon MUST inspect these 7 exact code blocks:

1. **`app/src/main/java/com/privagpt/mobile/ai/local/LocalLlmEngine.kt:L175-L238`**
   Why: Blocking `LlamaBridge` JNI call runs before `awaitClose`, rendering Flow-cancellation hook unreachable (`myGenerationToken` already zeroed in `finally`), plus unguarded `cancelGeneration()`.
2. **`app/src/main/java/com/privagpt/mobile/ai/local/LocalChatContext.kt:L32-L48` & `LiteRtPromptPolicy.kt:L9-L18`**
   Why: `localChatContext?.render(budget) ?: ordinaryContext...` silently drops `contextBlock` and `compactLocalToolsBlock` whenever `localChatContext != null` (rolling history / personal memory).
3. **`app/src/main/java/com/privagpt/mobile/ai/cloud/OpenAiCompatibleClient.kt:L85-L110, L217-L239, L700-L720`**
   Why: Silent endpoint origin switching in `resolveEffectiveEndpoint` and silent `GEMINI_FALLBACK_MODEL` injection/retry (plus `L126-L143, L415, L496` unbounded `.readBytes()` and `L445, L526` empty `Bearer ` header).
4. **`app/src/main/java/com/privagpt/mobile/ai/local/LocalModelManager.kt:L328-L500, L623-L652, L723-L746`**
   Why: Hardcoded `gpuLayers = 0`, missing LiteRT load rollback, uncleaned `cacheDir/gguf-saf` on unload, and dead `onTrimMemory` (`TRIM_MEMORY_COMPLETE`) on Android 14/15/16.
5. **`app/src/main/java/com/privagpt/mobile/ai/local/LiteRtLocalRuntime.kt:L140-L175, L235-L258`**
   Why: 5-second cancellation timeout permanently sets `poisonCause`, bricking all local AI models (including GGUF) until process restart.
6. **`app/src/main/java/com/privagpt/mobile/core/hardware/RamBoostManager.kt:L132-L208, L280-L355`**
   Why: `&& echo "OP:$p"` gated on deprecated `RUN_IN_BACKGROUND` leaves apps unrestorable on Android 14+, `am kill-all` violates `SAFE_BLOAT`, and `runCatching` swallows `CancellationException`.
7. **`app/src/main/java/com/privagpt/mobile/features/engine/EngineController.kt:L178-L232, L463-L525, L628-L669`**
   Why: `setAiMode` persists Cloud before disclosure consent, `saveApiConfig` skips transport validation and runs Keystore I/O synchronously, and `importWhisperModel` leaks previous `.bin` copies.

---

## 6. Documentation & Changelog Delta Notes

| Reference Doc / UI Label | Stated Claim | Actual Code Reality (Pass 1) | Required Action |
| --- | --- | --- | --- |
| `docs/plan/PLAN.md:L21`, `README.md:L39` | Manual user-managed model selection removes app recommendations; user enters cloud model ID manually. | `OpenAiCompatibleClient.kt:L106, L156, L220-L223, L478, L715-L720` still silently falls back to/forces `"gemini-flash-lite-latest"`; `CuratedModelCatalog.MODELS` retains 6 hardcoded GGUF entries (`ModelDownloadManager.kt:L125`); `HardwareProfiler.kt:L159-L161` guidance still recommends Cloud AI and `SmolLM2-360M / Qwen2.5-0.5B`. | Either remove silent Gemini fallback & update `HardwareProfiler` guidance text, or document the fallback/catalog pin behavior accurately. |
| `README.md:L31`, `docs/plan/PLAN.md:L19` | Plain HTTP to LAN hosts is blocked; only literal loopback hosts are exempt, so LAN endpoints need HTTPS. | Enforced at request time by `EndpointOriginPolicy.validateRequestTransport()`, **but** `EngineController.saveApiConfig()` (`L463-L525`) accepts and saves plain HTTP LAN URLs without warning, and `OpenAiCompatibleClient`/`ProviderErrorClassifier` copy still refers to Ollama/LAN without noting HTTPS requirement. | Validate transport in `saveApiConfig()` and align LAN/Ollama guidance strings with the HTTPS-only LAN policy. |
| `LocalModelManager.kt:L68` & `docs/plan/PLAN.md:L76-L77` | `onTrimMemory` eviction safeguards RAM on Entry/Mid/Flagship Android 14–16 devices. | `LocalModelManager.kt:L726` requires `level >= TRIM_MEMORY_COMPLETE` (80), which Android 14+ no longer dispatches. | Fix `onTrimMemory` threshold before Android 14/16 device acceptance tests. |
| `HardwareProfiler.kt:L196`, `EngineController.kt:L166, L676-L689` (Engine UI) | Flagship devices recommend 16 GPU layers and users can tune `gpuLayers`. | `LocalModelManager.kt:L387` hardcodes `gpuLayers = 0` (CPU-only). | Either wire `resolvedLocalGpuLayers` or document/label GGUF as CPU-only and hide/zero the GPU layers control. |
| `RamBoostManager.kt:L31-L34` (`FreezePreset.SAFE_BLOAT` UI label) | "keeps WhatsApp, Telegram, Gmail, Alarms & Adblock." | `RamBoostManager.kt:L190` runs `am kill-all` globally for both presets, killing background processes of protected apps too. | Restrict `am kill-all` to `EXTREME_AI` or update the preset description. |
| `LocalLlmEngine.kt:L52-L56` KDoc | Claims `formatByArchitecture` ChatML/Llama-3/Gemma/Phi-3 fallback formatting is used for multi-turn prompts. | `buildMessageList()` and `formatByArchitecture()` are unused in production; history is flattened via `ggufInputContext` into `LlamaBridge.*WithContext`. | Update KDoc / remove dead code so architecture docs match runtime. |
| `START-HERE-AR.md:L3-L10` / Arabic UI | Consistent formal Arabic UI copy. | Many runtime/download/RAM-boost/provider errors in Pass 1 files remain English-only (not wrapped in `AppLocale.pick`). | Localize remaining user-visible status & error messages before final defense build. |
