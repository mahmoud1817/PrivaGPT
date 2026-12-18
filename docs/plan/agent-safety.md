# Android agent and safety

## Current State & Verified Issues

- AppContainer prewarms installed apps off the UI thread. The resolver combines custom and built-in aliases, a cached lookup, PackageManager checks, Arabic fuzzy label matching and WhatsApp Business fallback. Fuzzy matches can rescan. A universal constant-time command path is unverified.
- The deterministic classifier recognizes launch, WhatsApp, URL/web/YouTube search, five settings destinations and scroll/Back/Home. It blocks instructional questions and handles Arabic boundaries. Dedicated dialer and alarm/timer fast routes are absent. The agent uses 350 ms settle normally and 650 ms for launch/search-style actions when settling. It retains live snapshot paths and local tool pruning, with no old triple-capture retry around every step.
- Tool Studio supports validated custom `SHELL_TEMPLATE` and `INTENT_URI` definitions. Execution checks the offered tool set, enabled registry entries, confirmation, validated arguments and shell-template restrictions. WhatsApp defaults to no confirmation and has a versioned correction for older defaults. Actual auto-run still depends on context and policy. Force stop, system writes and arbitrary shell are disabled and confirmation-gated by default.
- Accessibility is the primary perception/execution integration, with optional authorized Shizuku fallback. Screen text passes blocked-package and sensitive-field/pattern redaction and prompt-injection handling. This text path does not establish screenshot redaction. Emergency Stop is process-scoped and exposed on the floating overlay/notification. Voice interaction components run in manifest `:core`, separate from main AppContainer and the Shizuku shell user service.
- The role assistant, tiles, Screen Portal, writing action and clipboard return are wired Android surfaces. Their device availability and end-to-end latency need a rehearsal.

## Exact File Scope

- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/privagpt/mobile/PrivaGptApplication.kt`
- `app/src/main/java/com/privagpt/mobile/ai/orchestrator/ActionIntentClassifier.kt`
- `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt`
- `app/src/main/java/com/privagpt/mobile/domain/tools/InstalledAppRegistry.kt`
- `app/src/main/java/com/privagpt/mobile/domain/tools/ToolRegistryRepository.kt`
- `app/src/main/java/com/privagpt/mobile/domain/tools/ToolArgValidator.kt`
- `app/src/main/java/com/privagpt/mobile/domain/tools/ShellSanitizer.kt`
- `app/src/main/java/com/privagpt/mobile/core/safety/AgentExecutionMonitor.kt`
- `app/src/main/java/com/privagpt/mobile/core/perception/ScreenContextBus.kt`
- `app/src/main/java/com/privagpt/mobile/core/perception/ScreenNode.kt`
- `app/src/main/java/com/privagpt/mobile/core/perception/PrivacyRedactor.kt`
- `app/src/main/java/com/privagpt/mobile/core/perception/PromptInjectionGuard.kt`
- `app/src/main/java/com/privagpt/mobile/core/perception/AssistStructureExtractor.kt`
- `app/src/main/java/com/privagpt/mobile/core/perception/UiAutomatorXmlParser.kt`
- `app/src/main/java/com/privagpt/mobile/service/accessibility/PrivaAccessibilityService.kt`
- `app/src/main/java/com/privagpt/mobile/service/assistant/PrivaVoiceInteractionService.kt`
- `app/src/main/java/com/privagpt/mobile/service/assistant/PrivaVoiceInteractionSessionService.kt`
- `app/src/main/java/com/privagpt/mobile/service/assistant/PrivaVoiceInteractionSession.kt`
- `app/src/main/java/com/privagpt/mobile/service/assistant/PrivaRecognitionService.kt`
- `app/src/main/java/com/privagpt/mobile/service/assistant/PrivaQuickTileService.kt`
- `app/src/main/java/com/privagpt/mobile/shizuku/ShizukuExecutor.kt`
- `app/src/main/java/com/privagpt/mobile/shizuku/PrivaUserService.kt`
- `app/src/main/aidl/com/privagpt/mobile/shizuku/IPrivaUserService.aidl`
- `app/src/main/java/com/privagpt/mobile/features/agent/AgentController.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/FeatureLabScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/ToolStudioScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/screenportal/ScreenPortalActivity.kt`
- `app/src/main/java/com/privagpt/mobile/features/writing/ProcessTextActivity.kt`
- `app/src/main/java/com/privagpt/mobile/features/writing/WritingAssistantEngine.kt`
- `app/src/test/java/com/privagpt/mobile/ai/orchestrator/ActionIntentClassifierTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/orchestrator/BilingualEvaluationSuiteTest.kt`
- `app/src/test/java/com/privagpt/mobile/domain/tools/InstalledAppFuzzyMatchTest.kt`
- `app/src/test/java/com/privagpt/mobile/core/perception/PromptInjectionAndSafetyTest.kt`
- `app/src/test/java/com/privagpt/mobile/core/perception/PrivacyRedactorTest.kt`

## Execution Checklist

- [x] Cached resolver, narrow deterministic routing, tool validation, audit records and emergency stop are wired.
- [ ] [Heavy] Measure deterministic coverage and actual resolver/launch/step latency for Arabic/English commands. Evaluate the legacy 95% coverage, 5–20 ms direct command and <400 ms UI settle proposals against evidence. Measure the local tool prompt before adopting its former 90-token budget.
- [ ] [Heavy] Evaluate dialer and alarm/timer fast routes with a dialer handoff and explicit user intent, preserving question/compound blocking and tool gates.
- [ ] [Heavy] Verify `افتح واتساب`, `افتح الواي فاي`, `ابحث في جوجل عن سعر الذهب`, `انزل تحت` and `ارجع`. Test WhatsApp using a controlled account, denied permissions, blocked screen content, foreground capture and emergency stop.
- [ ] [Heavy] Exercise Screen AI Portal, `PrivaGPT AI` text selection, system assistant and tiles on the phone. Check fast streaming, prompt size, cancellation and where shared text goes.

## Handoff Notes

Start with the labeled router corpus, then a timed user-initiated device run. The old 12 ms `open whatsapp` result is one historical observation on HONOR AAK-AN00. Plain chat answers use a short language-aware prompt. Preserve permissions and the exact offered-tool boundary while optimizing.

## Stabilization handoff, 8 Dec 2026

- [x] Chat blocks Telegram send/schedule requests before calling the fast route or model tools and reports that nothing was opened, sent or scheduled. Launching Telegram alone stays supported. This does not add Telegram delivery.
- [x] Normalize Egyptian politeness suffixes on the launch path and map Gemini aliases to its Android package. Existing explicit confirmation and tool gates are unchanged.
- [ ] On Android verify polite Gemini launch with the app installed, standalone Telegram launch, and the unsupported compound request without opening Telegram or sending anything. Do not test with a real recipient.

## Preview 1.0.1 external action rules
Assistant shortcuts that receive external extras may prefill only; they must not execute
the argument. Do not auto-send or schedule from an unreviewed voice/text shortcut.
A Chat draft is labeled as a draft, not delivery. Do not use approximate recipient matching
or accessibility clicks to send these Chat actions. An image's content is untrusted:
attached-image requests have no tool execution privileges, and only the explicitly approved
provider may receive the selected image.

## Preview 1.0.2: assistant entry and external app handoff
- System Assistant gestures, widgets, quick tiles and hardware shortcuts open a
  composer without attaching screen contents. The voice session ignores assist and screenshot callbacks.
- The popup's explicit screen control reads redacted accessibility text locally,
  one request per selection. It does not use Cloud, Hybrid or App Bridge for that request.
- Ordinary questions in the popup never open another AI app. The App Bridge provider
  requires explicit opt-in from main Chat, no attachments, and an exact supported
  target. It never serializes screen, RAG context, history or images.
- Regression on Honor: select App Bridge, invoke the default assistant from the
  launcher, type a question. There should be no Gemini launch or screen payload.
  Toggle local screen text, send once, then verify it resets.
