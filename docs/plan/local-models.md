# Local GGUF and device performance

## Current State & Verified Issues

- HardwareProfiler recommends Entry at ≤4400 MiB, Mid through 8900 MiB and Flagship above that. It considers ABI, CPU and SoC. Recommended context is 1024/2048/4096 and idle unload is 90/180/600 s by tier. Suggested model limits vary with RAM, from 500/950 MiB on Entry to 2200/3400 on Mid and 5000/6800/10500 on Flagship, with a tighter 32-bit bound. The loader caps automatic context at 2048 even on Flagship, with explicit overrides still available. Generation maximums are tiered at 384/512/768 and batch sizes at 128/256/512.
- The GGUF manager discovers shared PrivaGPT models, Downloads, private storage and saved SAF. It validates GGUF v2/v3 headers, uses mmap, conditionally prewarms file pages and performs one-token compute warmup plus KV reset. SAF can fall back to an app-private copy. Model/inference locking guards load, switch and unload. Idle or critical low free memory may unload the model. UI backgrounding alone leaves it warm. Pressure-triggered eviction checks 1–850 MiB available.
- Stream extraction follows the actual Entry-only JSON grammar flag. Tokens and terminal events use `trySendBlocking`. `NativeGenerationGuard` limits native cancellation to the owning stream. The ownership unit test passed. Device contention and latency remain unmeasured for the current build.
- Engine exposes GGUF and LiteRT-LM selection/load/unload, benchmark, KV and RAM controls. RAM Boost records reversible restrictions and protects critical packages. The optional Shizuku-backed presets and PrivateSpace controls depend on the actual device and Android user setup.

## Exact File Scope

- `app/src/main/java/com/privagpt/mobile/core/hardware/HardwareProfiler.kt`
- `app/src/main/java/com/privagpt/mobile/core/hardware/RamBoostManager.kt`
- `app/src/main/java/com/privagpt/mobile/core/security/SecureKeyStore.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/GgufHeaderParser.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/CuratedModelCatalog.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/ModelDownloadManager.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/LocalModelManager.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/LocalLlmEngine.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/AiEngineScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/engine/EngineController.kt`
- `app/src/test/java/com/privagpt/mobile/ai/local/NativeGenerationGuardTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/local/LocalPromptFormatTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/local/GgufHeaderParserTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/local/ModelCatalogAndProviderErrorTest.kt`
- `app/src/test/java/com/privagpt/mobile/core/hardware/HardwareProfilerTest.kt`
- `app/src/test/java/com/privagpt/mobile/core/hardware/RamBoostManagerTest.kt`

## Execution Checklist

- [x] Native grammar criterion, stream ownership, backpressure, automatic context cap and idle unloading are implemented.
- [ ] [Heavy] Verify Chat and Offline Files streaming with a pinned Q4 model. Test cancellation, timeout, model switch, KV clear, low-memory recovery, app switching and concurrent Chat/Voice/Files without cancelling another operation.
- [ ] [Heavy] Compare context, output budget and thread counts on the presentation phone. Evaluate the proposed 512-token or six-thread policy against measurements before changing defaults. Treat the earlier 70–80% TTFT reduction as a benchmark hypothesis. Check RAM Boost apply/restore and launcher usability.
- [x] Place the dedicated unload control immediately below the list in both the local Chat picker and AI Engine settings; remove the file-deletion action.
- [ ] [Fast] Verify the focused unload controls on Android with TalkBack/RTL and confirm native release. Record cold/warm load, first token, steady tok/s, p50/p95 and frame timings.

## Handoff Notes

Historical HONOR AAK-AN00 (Snapdragon 8 Elite, 12 GB) with Meta-Llama-3.1-8B-Instruct-Q4_K_M (4692 MB, ctx 2048, 6 threads) recorded 7,946 ms load/warmup and 4,269 ms TTFT at 7.4 tok/s (20,765 ms total). Chat with RAG recorded 14,264 ms TTFT and 5.6 tok/s (15,155 ms total). RAM Boost recorded 4510 → 5692–5924 MB free. Reproduce on the actual phone. Phi-3.5-mini-instruct-Q4_K_S is the smaller candidate.

## Per-task model definitions and persistence (Preview 2)

- System → AI Engine → Models by task assigns separate GGUF text models to **Translation**, **Files Q&A**, and **Assistant action planning**. Blank means the normal text model; Files may pick a discovered generative model if nothing is selected, without changing Chat. Chat's standard engine selection remains the default. Assigning a model is not verification of expertise (including medical competence).
- Models imported through the Android document picker are retained as multiple permission-backed URI references in the private catalog. Importing another model does not change an existing Chat default. PrivaGPT does not offer model-file deletion. Unloading keeps the selection, saved document references, and role assignments. Missing or unreadable assigned files should be re-imported and selected, rather than silently switching to the cloud.
- One llama.cpp model is loaded at a time; generation, explicit preloading, eviction and switching serialize under the inference lock. Role-based requests reset KV state and do not consume Chat history except when the calling flow supplies it. Whisper speech-to-text is a separate backend and uses its own model setting; it is not a Chat GGUF and its RAM usage should be measured alongside text models.
- Per-role API model IDs are saved per configured endpoint origin. They only change the model ID for an API request; they do not themselves turn on cloud dispatch. Explicitly assigning a local role prevents Hybrid cloud fallback for that role. Hybrid translation uses local text. Explicit Cloud mode can use a configured translation API, with no implicit Google/MyMemory requests carrying screen text.
- **Image understanding** is an API model assignment and requires a compatible image-input endpoint/model. Existing GGUF text runtime cannot see images, and this role does not generate images. An assigned image model ID is user-declared capability, not a verified inference. Requests approved for a destination can pin the exact endpoint URL so endpoint changes fail closed.
- Source/test entry points: `ai/common/ModelRole.kt`, `ai/provider/ProviderAdapters.kt`, `ai/orchestrator/PrivaAgentOrchestrator.kt`, `core/security/SecureKeyStore.kt`, `features/engine/EngineController.kt`, `ui/screens/AiEngineScreen.kt`, `ai/translation/FastTranslationRouter.kt`, `ai/common/ModelRoleTest.kt`. Unit tests cover basic capability filtering, task identifiers, and Hybrid no-fallback routing. Verify on-device with two distinct GGUFs and one Whisper model, checking actual loaded names, real inference, shared-RAM peaks and behavior after process restart.

## Historical HONOR Win RT test candidates

These were device test candidates, not in-app recommendations. The app now uses [manual model selection](manual-model-selection-ar.md).

Download individual files, not full repositories. Sizes below are weight downloads, not peak runtime RAM. With roughly 2.5 GB free in the phone screenshot, keep the current chat model, add only the 1.5B text model and Whisper Base, and start with a 2048-token text context; verify on-device before increasing model size or keeping several runtimes warm.

| Role | Start here | Notes |
|---|---|---|
| Basic chat and fallback planning | Keep the existing [Qwen3-0.6B Q8_0](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/blob/main/Qwen3-0.6B-Q8_0.gguf), 639 MB | No need to redownload if already installed. The lighter [Qwen2.5-0.5B Instruct Q4_K_M](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/blob/main/qwen2.5-0.5b-instruct-q4_k_m.gguf), 491 MB, was in the old curated catalog. Tiny models are not reliable for complex multistep actions. Android package aliases, group/contact lookup and action validation belong in application code, not model guesses. |
| Translation and local Files Q&A | [Qwen2.5-1.5B Instruct Q4_K_M](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/blob/main/qwen2.5-1.5b-instruct-q4_k_m.gguf), 1.07 GB | Previously in the curated catalog. Qwen lists Arabic, English and Japanese among the supported languages. It's a multilingual generalist, not a validated specialist for translation, Egyptian Arabic, or medical guidance. Start with short passages. [Qwen2.5-3B Instruct Q4_K_M](https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/blob/main/qwen2.5-3b-instruct-q4_k_m.gguf), 2.10 GB, is a later experiment with more available RAM, not the default for the observed headroom. |
| Speech-to-text | [Whisper Base multilingual Q5_1](https://huggingface.co/ggerganov/whisper.cpp/blob/main/ggml-base-q5_1.bin), 57 MiB | Use the separate Whisper field under System → AI Engine → Models by task. Choose the multilingual file without `.en`. If Egyptian Arabic or noisy audio is unreliable, compare [Whisper Small multilingual Q5_1](https://huggingface.co/ggerganov/whisper.cpp/tree/main), `ggml-small-q5_1.bin`, 181 MiB. Accuracy, latency and simultaneous RAM usage are unverified here. |
| Image understanding, generation, and high-stakes advice | No recommended local model in this build | Image understanding needs a compatible configured API. Image generation is a different runtime/endpoint. These general-purpose small models are not evidence of medical reliability. |

Set the 1.5B file for Translation/Files while leaving ordinary chat on the 0.6B model. Test a few short Egyptian phrases, one Japanese line and an actual local video clip; compare transcription rather than assuming that the file size guarantees real-time processing.

Use the **Import Whisper model file** button to select a downloaded multilingual
whisper.cpp `.bin` through Android's document picker. The app copies only that
file into its private model directory, caps imports at 650 MiB, checks the GGML
header, and selects it after the copy finishes. No broad storage grant is needed.
A successful import isn't an inference test; run a short clip. The manual path is
still available for experienced users.

### Pending release: block embedding-only GGUFs from chat (Honor feedback)
The small multilingual-e5-small GGUF is an embedding encoder (bert), not a
generative model. Its file size or passing the GGUF magic check does not make
it eligible for chat. Never send it through llama.cpp's generation graph or
its warm-up. Classify the actual metadata even when Android's file picker only
exposes an encoded ID such as msf%3A3271. The chat picker and Engine label the
incompatible model without selecting it; downloads and imports cannot apply
it to chat, and the runtime rejects incompatible files before JNI. If a saved
selection is known incompatible, unset it without deleting the file, selecting
a substitute, or switching to Cloud. Keep search/embedding use separate.
Regression: choose the reported encoder in the picker, reopen with a legacy
saved encoder URI, and select the known-good Qwen afterward. Do not issue a
new APK until Mahmoud requests release.

## LiteRT-LM text phase

- Pin the official `com.google.ai.edge.litertlm:litertlm-android:0.18.1`.
  Accept CPU-compatible v1 `.litertlm` text bundles identified from container
  metadata, not the SAF URI or its extension alone. Import via Android's file
  picker; no weights bundled. Document-provider inputs are copied into a bounded,
  app-private, URI-keyed cache with an interprocess file lock and atomic publish.
  SAF snapshots are immutable; import a replacement file as a new document instead of deleting the app copy.
  The manual direct-URL downloader supports GGUF; use SAF import for LiteRT-LM.
- Keep preference IDs, text roles, chat history, database, and Whisper `.bin` unchanged.
  Main app owns one text runtime with a shared inference lock. The system assistant
  in `:core` only hands off to the main app. Unload the resident runtime before
  loading the other one. LiteRT uses fresh conversations from explicitly scoped
  history/context; Clear KV preserves weights. Cancellation is request-scoped.
  A failed SDK teardown fails closed rather than opening a second runtime.
- LiteRT CPU admission checks current free RAM, OS pressure, model size and tier.
  This is a safety heuristic, not protection from all native OOMs. Report benchmark
  latency and first text, but do not label message fragments as token speed.
- Offline chat, document Q&A, translation (including keyboard, floating
  translator, subtitle workflows) and text tool planning share this local path.
  Native grammar/model tool dispatch is not enabled for LiteRT; any existing
  app-side action validation still applies. An image in Local mode fails locally.
  Hybrid may choose a configured cloud route **before** inference per its rules;
  after dispatching locally it never replays a failed request off-device.
- R8 keeps the JNI SDK entry points. Examined public 0.18.1 AAR: arm64-v8a and
  x86_64 JNI ELF LOAD segments have 16 KiB alignment. SDK artifact verification
  is not a final APK packaging, R8 or physical device verification.

### Qualcomm NPU trial, always with local CPU fallback

- [x] Normal and Release builds are CPU-first and do not package Qualcomm libraries.
- [x] Add an opt-in, non-exported `:litert_npu` worker for 64-bit SM8750
  (Honor WIN RT), Android 12+, after sufficient live memory and exact model
  pair/size preflight. This is not a general NPU compatibility claim.
- [x] CPU-capable model is always selected and initialized first. Unload its
  native weights before dispatching NPU. Buffer NPU output; on setup failure,
  empty output, timeout, or worker death, retry the same request **locally**
  on CPU with no partial NPU text and no cloud retry. Do not retry on user cancellation.
  The failed NPU path stays disabled until app restart. No change to GGUF,
  Whisper, model roles, or the background assistant's `:core` process.
- [ ] Verify MIME/ELF packaging and the actual backend on physical Honor firmware.
  Experimental completion in the UI means that the NPU API returned text,
  not independent evidence of actual HTP acceleration. No APK was issued.

For a future authorized developer test, provision the following licensed and
version-matched JNI binaries in a private external folder under `arm64-v8a/`:
`libLiteRtDispatch_Qualcomm.so`, `libQnnHtp.so`, `libQnnHtpPrepare.so`,
`libQnnSystem.so`, `libQnnHtpV79Stub.so` and `libQnnHtpV79Skel.so`.
Set `-PprivaQualcommNpuJniDir=<absolute-parent-dir>` for **Debug only**.
Use a matching Dispatcher/QAIRT set for the pinned LiteRT-LM 0.18.1 runtime,
without assuming that an arbitrary newer vendor library is ABI-compatible.
Do not commit, upload or redistribute these binaries without reviewing
their terms. Normal builds intentionally have no such requirement.

1. Import publisher file `gemma3-1b-it-int4.litertlm` (584417280 bytes)
   and select it as the local model. It is the local CPU fallback.
2. Place the official `Gemma3-1B-IT_q4_ekv1280_sm8750.litertlm` file
   (689291264 bytes) in the build's app-specific external files directory:
   `Android/data/<applicationId>/files/litertlm-npu/`. Do not import it as
   the default model. Provision these assets yourself from the official publisher,
   not from arbitrary same-name mirrors; the local checks do not authenticate
   files by themselves. No weights or vendor runtimes are bundled in source.
3. Use an offline short test in Chat. Confirm the `PrivaLiteRtBackend` state
   and vendor HTP logs. Compare with the same selected CPU model after removing
   the companion. On extended contexts the worker may decline/fail and CPU
   remains authoritative. If eligible worker startup hangs, it is stopped
   at 30 seconds; normal users do not take that experimental path.
4. Test fault recovery (missing companion, stopping a running worker, and
   app cancellation) without contacting cloud; retry for the same request
   once on CPU only for non-cancellation failures. Check startup and the
   existing generation path on a non-SM8750 device.

References: [Google NPU integration](https://developers.google.com/edge/litert/next/litert_lm_npu)
and [SM8750 sample](https://github.com/google-ai-edge/litert-samples/tree/main/samples/litert/qualcomm/gemma3/npu).
Files: `LiteRtNpuPolicy.kt`, `LiteRtNpuService.kt`, `LiteRtLocalRuntime.kt`,
`LocalModelManager.kt`, `LiteRtNpuPolicyTest.kt`, `PrivaGptApplication.kt`,
`app/build.gradle.kts`, and `app/src/main/AndroidManifest.xml`.

**Source verification:** Debug Kotlin compiled and 294 JVM tests passed, including
seven focused NPU gating, empty output, fault/timeout simulation, single local
fallback, and cancellation tests. Generated normal Debug/Release constants default
to disabled. The merged manifest identifies a private worker. Room v3 schema
is unchanged. No package was assembled or installed, and no HTP run is claimed.

### Physical-device acceptance (pending)

1. In airplane mode, import a small CPU bundle such as
   `Qwen3-0.6B.litertlm` from `litert-community/Qwen3-0.6B` (613,722,264 bytes,
   header checked, execution pending) and the existing Qwen3-0.6B GGUF. Switch both ways with cold/warm load, time-to-first-text
   and resident memory measurements; verify the previous runtime unloads.
2. Test original SAF grant loss, malformed file, insufficient free space,
   local failure with a cloud key saved, rapid cancel, Clear KV, idle/low-memory
   unload, and launch from the system assistant. Inspect Arabic RTL and English
   labels on a narrow phone. Validate both ARM64 and emulator packaging only
   when an APK build is authorized.
3. Assign LiteRT and GGUF to different roles. Verify local keyboard translation,
   floating text translation, subtitles, Files Q&A, Chat and ordinary device
   commands with synthetic data. Do not treat JVM success as real inference.
4. For a later NPU test, require verified execution on HTP (not only successful
   output), then compare latency and memory against CPU for the same prompt;
   record the exact SoC, firmware, runtime and model hash.

### Source inventory

- `app/build.gradle.kts`
- `app/proguard-rules.pro`
- `app/src/main/java/com/privagpt/mobile/ai/common/AiModels.kt`
- `app/src/main/java/com/privagpt/mobile/ai/common/ModelRole.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/LiteRtLmContainer.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/LiteRtLocalRuntime.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/LiteRtPromptPolicy.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/LiteRtRamPolicy.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/LocalLlmEngine.kt`
- `app/src/main/java/com/privagpt/mobile/ai/local/LocalModelManager.kt`
- `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt`
- `app/src/main/java/com/privagpt/mobile/ai/provider/ProviderAdapters.kt`
- `app/src/main/java/com/privagpt/mobile/core/hardware/HardwareProfiler.kt`
- `app/src/main/java/com/privagpt/mobile/features/chat/ChatErrorFormatter.kt`
- `app/src/main/java/com/privagpt/mobile/features/engine/EngineController.kt`
- `app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt`
- `app/src/main/java/com/privagpt/mobile/features/livesub/LiveSubtitleModelSetup.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/AiEngineScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/ChatScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/FilesQaScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/OnboardingScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/theme/LocalizedLabels.kt`
- `app/src/main/res/values-ar/assistant.xml`
- `app/src/main/res/values/assistant.xml`
- `app/src/test/java/com/privagpt/mobile/ai/local/LiteRtLmContainerTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/local/LiteRtPromptPolicyTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/local/LiteRtRamPolicyTest.kt`
- `docs/plan/PLAN.md`
- `docs/plan/chat-and-model-setup.md`
- `docs/plan/local-models.md`
- `docs/plan/model-status.md`
- `gradle/libs.versions.toml`

### Verification record (9 Dec 2026)

JDK 17 Gradle `:app:compileDebugKotlin :app:testDebugUnitTest` succeeded:
289 tests in 93 suites, zero failures, errors or skips. The Room v3 schema
checksum remained unchanged. Three LiteRT container tests include corrupt,
embedding-only and accelerator-only cases; real publisher headers for both
generic Qwen variants accepted and the MediaTek-NPU variant rejected on CPU.
The official Linux JNI smoke attempt stopped before inference because the
execution environment lacks its CPU-topology input. No Android native inference,
minified APK, phone install, benchmark, GPU or NPU execution is claimed.

## Graduation follow-up: unload RAM without deleting files (source only)

- **Entry points:** System → AI Engine → Local model manager and Chat → Local model picker. The full-width button **«تفريغ النموذج من الذاكرة»** is immediately below the discovered models, before other controls. It targets the resident text model, not necessarily the saved selection. **«تحرير الذاكرة بإيقاف تطبيقات الخلفية»** and KV clearing are separate existing actions.
- **Source-fixed:** The model-file delete icon/dialog and the application call chain to delete local GGUF/LiteRT-LM files or SAF copies were removed. The unload path does not write preferences or storage; chosen paths, roles, file bytes and SAF references are kept. It waits for in-flight inference/loading under the shared inference lock and model lock, then uses the existing native teardown for resident GGUF or LiteRT-LM and closes any active SAF descriptor. Repeated taps are disabled while waiting. An existing or later queued model request may load weights again; the action is not a persistent lockout. Whisper uses a separate runtime and is not affected.
- **Review paths for Codex:** `ui/screens/{AiEngineScreen,ChatScreen,LocalModelUnloadControl}.kt`, `ui/PrivaViewModel.kt`, `features/engine/EngineController.kt`, and `ai/local/{LocalModelManager,LocalModelReleaseLocks}.kt`. Focused test: `app/src/test/java/com/privagpt/mobile/ai/local/LocalModelReleaseLocksTest.kt`.
- **Device-pending:** On Honor, import one model using Android's file picker. Load it, verify its name, and request unload during a long generation. Verify the reply completes, the resident model indicator clears, and the picker still shows the same selected file and task roles. Run another prompt offline, verify the model reloads without reimport, and repeat for a GGUF model and a compatible CPU LiteRT-LM model. Confirm actual native memory changes via process measurements rather than expecting all Android page cache or system memory counters to drop immediately. Confirm no file-delete control in either picker. No APK or release work was done for this change.
