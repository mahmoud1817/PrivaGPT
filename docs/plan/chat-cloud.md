# Chat and cloud (with historical bridge notes)

**Latest source:** [App Bridge removed](remove-app-bridge-ar.md). Historical Preview notes below are not current behavior.

## Current State & Verified Issues

- `ChatController` owns Room sessions and generation, with ~35 ms in-memory preview updates, ~900 ms interim writes, finalization and cancellation cleanup. Deleting an active conversation cancels and joins its job. Clear/delete prompt for confirmation. History filters by title, voice gestures support hold/lock/cancel and a late transcript during a reply stays as a draft. `أحدث رسالة ↓` resumes tail-following.
- Ordinary Chat leaves file retrieval detached. Screen and web context are opt-in. Web may use the network with local generation. Chat starts blank. Saved Room history is reopened only on request, and its per-conversation context toggle is separate from the Agent preference. See [staged Chat startup contract](chat-and-model-setup.md). The provider contract supports Local GGUF, Cloud/LAN and Hybrid. Hybrid considers the model and request budget for eligible plain text, but plans tools locally to keep installed-app and capability schemas off cloud. Image handoff requires separate approval.
- The chat model sheet shows Cloud provider shortcuts, key status for the current origin, and the configured model ID. Model IDs are entered manually in Engine settings. The Local picker shows discovered models and supports SAF import. App Bridge is no longer active.
- API keys use Keystore-backed encrypted preferences. Keys and saved models are keyed by normalized `scheme://host[:port]`, with legacy migration. Transport checks reject credentials on remote plain HTTP, with localhost/LAN exceptions. Chat/connection tests retain provider-prefix auto-selection for default OpenRouter endpoints. Connection tests require a configured model ID.
- Cloud SSE covers interrupted/missing terminal events, provider errors, length limits with retained partial text, invalid tool args and backpressure. Recorded JVM tests cover origin isolation and loopback transport. Current Android picker behavior and live provider output remain pending.

## Exact File Scope

- `app/src/main/java/com/privagpt/mobile/ui/screens/ChatScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt`
- `app/src/main/java/com/privagpt/mobile/features/chat/ChatMessageComponents.kt`
- `app/src/main/java/com/privagpt/mobile/features/chat/ChatErrorFormatter.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/AiEngineScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/engine/EngineController.kt`
- `app/src/main/java/com/privagpt/mobile/ai/provider/AiProvider.kt`
- `app/src/main/java/com/privagpt/mobile/ai/provider/ProviderAdapters.kt`
- `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt`
- `app/src/main/java/com/privagpt/mobile/ai/common/ReplyLanguageCleaner.kt`
- `app/src/main/java/com/privagpt/mobile/ai/cloud/OpenAiCompatibleClient.kt`
- `app/src/main/java/com/privagpt/mobile/ai/speech/InAppSpeechController.kt`
- `app/src/main/java/com/privagpt/mobile/core/security/SecureKeyStore.kt`
- `app/src/main/java/com/privagpt/mobile/core/security/EndpointOriginPolicy.kt`
- `app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt`
- `app/src/test/java/com/privagpt/mobile/ai/cloud/OpenAiStreamTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/common/ReplyLanguageCleanerTest.kt`
- `app/src/test/java/com/privagpt/mobile/core/security/OriginCredentialIsolationTest.kt`
- `app/src/test/java/com/privagpt/mobile/features/chat/ChatErrorFormatterTest.kt`

## Execution Checklist

- [x] Four-mode transport, origin-scoped settings and model-sheet branches are implemented.
- [x] Loopback stream and credential isolation tests have passing saved results.
- [ ] [Heavy] Test send, follow-up with memory on/off, stop, rotation, switching sessions and partial recovery in Arabic, English and mixed script. Check for frozen input, duplicate turns, cross-session updates and lost drafts.
- [ ] [Fast] On the emulator, switch Cloud presets/models and test keys, then Hybrid, Local and Bridge. Check per-origin badges and model restoration, missing key, invalid URL and unloaded model. Confirm Bridge handoff separately from cloud SSE history.
- [ ] [Heavy] Exercise mic grant, denial, interruption, cancellation and retry on the phone. Record cloud first-token and UI frame times during a long Arabic stream.

## Handoff Notes

Begin device testing with a synthetic loopback SSE fixture and test credentials. The 7 Dec emulator replayed 100 lines and recovered the stored reply after cold launch. Real provider quality, current model-picker rendering and mobile latency still need measurements.

## Stabilization handoff, 8 Dec 2026

- [x] Local answer filtering separates delimited thinking from ordinary reply text before display, persistence and tool parsing for unstructured generations. Qwen3 can omit the opening tag, so the visible stream waits for the closing tag or ordinary completion. There is no separate expanded reasoning pane. Plain untagged responses are preserved on completion.
- [x] Historical pre-removal milestone: Bridge distinguished a manual share/outbound handoff from a direct API reply. Chat exposes Review copied action without requiring the overlay. Existing review and confirmation still apply. Bridge does not auto-send in the external app or import arbitrary replies.
- [ ] On a device verify Qwen3-0.6B streaming, copy/listen/reopen, and Android clipboard review with a dummy tool proposal.

## Preview 1.0.1: attachments, tool output and app handoff
Use Photo Picker for one image, a bounded temporary JPEG, and explicit confirmation of
the vision endpoint. Send only image + prompt; no tools, history, RAG, other screen,
or web context. Refuse a changed endpoint and delete the working file. Images are not
stored/replayed from history; reattach to retry. No native image generator is registered.
Gemini explicit compound handoff is a manual share when the app accepts ACTION_SEND.
WhatsApp Chat requests preserve the literal recipient; confirmation opens a package-pinned
draft for a unique exact contact or explicit number, never taps Send. Telegram Saved Messages
stages a share draft: the user selects Saved Messages and taps Send; other sends and
schedules remain unsupported. A launch is not a completed multi-step task. Launch tool
arguments accept the known snake_case alias but reject conflicting canonical/alias values.
Filter local reasoning before any tool parsing (including JSON-grammar path) and keep
tool JSON out of a completed Chat tool reply. Old stored output is not automatically migrated.

Hold-to-talk commits a recognized assistant turn after release. Chat may keep fallback
text as an editable draft when recognition doesn't finalize promptly. The local `call/dial`
shortcut opens Android's dialer with an explicit number or one exact saved contact and
leaves the actual call to the user. Dates/times in delayed-open commands are handled by
the local Task Planner, not the action model.

## Preview 1.0.2: App Bridge is a Chat-only, text-only handoff
Select the installed target explicitly in AI Engine and send plain text from
Chat without screen, web, file or image attachments. The chosen app receives
the current text (and a tool schema for deliberate tool requests), not prior turns,
screenshots or captured screen labels. If the selected app cannot handle the share,
do not choose another recipient. Submitting from the floating or default assistant
never opens App Bridge. An explicit Google text-search button there is a separate
user-selected action and passes only the written/transcribed question.

## Review follow-up — 10 Dec 2026
All OpenAI-compatible requests now reject unencrypted remote HTTP, including requests without a key. The endpoint parser rejects unsupported schemes and embedded credentials; private IPv4 detection uses numeric octets, not DNS-name prefixes. Only literal loopback may use plain HTTP. A configured LAN endpoint, including mDNS .local, must use HTTPS. Chat, attachments, health checks and speech share a client that does not follow redirects; set the final API endpoint directly. User-visible policy errors do not echo the raw URL.

## Codex audit follow-up — 11 Dec 2026 (source only)

- [x] **إرفاق الشاشة / Screen** in Chat uses a fresh accessibility capture only. Screen
  context is never taken from the shared snapshot cache. Known sensitive and
  user-blocked applications are checked across all candidate windows before reading;
  an unverifiable window, a blocked app, or an empty capture aborts the send. Chat
  forces text redaction, skips embedded nodes from other packages, and sends no
  screenshot or tools with this route. Other surfaces keep their existing capture
  entry points, with the accessibility blocklist applied to every candidate root.
- [x] **إعادة / Retry** preserves the question and reply in Room until a nonempty
  replacement succeeds. Commit to the same reply atomically only if the latest pair
  and session still match. Cancel, switch, deletion and model failure do not delete
  the old turn. No tools, App Bridge, or repeat app actions on retry. Reattach screen
  or image in a new request; retry uses text and the existing Files context flag, not
  a second live web search.
- [x] **مفاتيح API**: an encrypted-preferences exception no longer deletes the
  store. Keep failures out of the key cache, retry initialization on the next
  access, and surface unsuccessful key save/clear. Saving only model or endpoint
  settings never overwrites an existing key with blank input.
- Exact scope added: `features/chat/ChatController.kt`, `features/chat/ChatSetupPolicy.kt`,
  `service/accessibility/PrivaAccessibilityService.kt`, `core/perception/PrivacyRedactor.kt`,
  `core/security/SecureKeyStore.kt`, `features/engine/EngineController.kt`, and tests
  `ChatSetupPolicyTest.kt`, `PrivacyRedactorTest.kt`, `OriginCredentialIsolationTest.kt`.
- [ ] Verify on Android: allowed and blocked split-screen windows, unavailable capture
  after a good capture, cancel or switch during retry, and a synthetic Keystore
  failure without erasing existing keys. Do not use real account credentials for QA.
