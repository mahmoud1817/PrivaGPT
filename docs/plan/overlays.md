# Floating overlays and Circle to Search

## Current State & Verified Issues

- `FloatingAssistantOverlayService` uses a compact, non-focusable `TYPE_APPLICATION_OVERLAY`, successful-start `START_STICKY`, position clamping and an emergency stop. The catalog entry `المساعد العائم الذكي` and HomeCenter quick toggle `الزر العائم` / `إيقاف الزر العائم` share the service route. The voice tile still dispatches `SCREEN_GEMINI_LIVE` to `AssistantPopupActivity`.
- HomeCenter already has shortcuts for `دائرة البحث`, `ترجمة الشاشة` and `الترجمة الحية`. Circle opens a single full-screen, focusable lasso with `START_NOT_STICKY`. Both Circle trigger IDs call the same start method. Accessibility screenshot capture is available on API 30+.
- Screen Translate, Live Subtitles and Call Interpreter use service overlays and return `START_NOT_STICKY`. Their drag updates are unclamped. Launcher persistence for those services is still pending.

## Exact File Scope

- `app/src/main/java/com/privagpt/mobile/ui/components/EmbeddedToolHost.kt`
- `app/src/main/java/com/privagpt/mobile/features/superhub/UnifiedToolCatalog.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/HomeCenterScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/DashboardScreen.kt`
- `app/src/main/java/com/privagpt/mobile/service/overlay/FloatingAssistantOverlayService.kt`
- `app/src/main/java/com/privagpt/mobile/service/overlay/OverlayComposeLifecycleOwner.kt`
- `app/src/main/java/com/privagpt/mobile/features/assistanttrigger/AssistantPopupActivity.kt`
- `app/src/main/java/com/privagpt/mobile/features/assistanttrigger/ShortcutDispatcher.kt`
- `app/src/main/java/com/privagpt/mobile/features/circlesearch/CircleToSearchOverlayService.kt`
- `app/src/main/java/com/privagpt/mobile/features/circlesearch/CircleSearchScreen.kt`
- `app/src/main/java/com/privagpt/mobile/features/circlesearch/CircleSearchTileService.kt`
- `app/src/main/java/com/privagpt/mobile/service/accessibility/PrivaAccessibilityService.kt`
- `app/src/main/java/com/privagpt/mobile/features/screentranslate/ScreenTranslateOverlayService.kt`
- `app/src/main/java/com/privagpt/mobile/features/screentranslate/ScreenTranslateConsentActivity.kt`
- `app/src/main/java/com/privagpt/mobile/features/livesub/LiveSubtitleService.kt`
- `app/src/main/java/com/privagpt/mobile/features/calltranslate/CallInterpreterService.kt`
- `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/test/java/com/privagpt/mobile/features/circlesearch/CircleSearchEngineTest.kt`
- `app/src/test/java/com/privagpt/mobile/features/superhub/UnifiedToolCatalogTest.kt`
- `app/src/test/java/com/privagpt/mobile/features/assistanttrigger/HardwareShortcutEngineTest.kt`

## Execution Checklist

- [x] A service-backed Floating Assistant exists, with explicit stop and emergency stop.
- [x] [Fast] Route the Floating Assistant catalog key and HomeCenter quick toggle to the service. Request overlay permission only when missing. Keep the voice popup as its own action and reuse existing HomeCenter shortcuts.
- [ ] [Heavy] Implement draggable Circle `BUBBLE` / `LASSO_ACTIVE` modes. Use `WRAP_CONTENT` with `FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN` for the bubble, clamp and snap to an edge, and capture context on expansion. Back and result close collapse to bubble. Explicit stop removes it. Route Bubble and Lasso triggers distinctly.
- [ ] [Heavy] Use sticky restart for active overlay sessions where restart is recoverable. Clamp and restore collapsed/expanded positions across geometry changes. Handle null intents, revoked permission and fresh MediaProjection or microphone setup before restoring capture.
- [ ] [Heavy] On `Medium_Phone_API_36.1`, check the Floating Assistant, Circle bubble, subtitles and Screen Translate over Home, Settings, Chrome and YouTube. Press Home via `adb shell input keyevent KEYCODE_HOME`. Inspect `adb shell dumpsys window windows`, launcher touch-through, Back, rotation, explicit stop and restart. Repeat permission grant/denial and OEM checks on the presentation phone.

## Handoff Notes

### Floating Assistant verification, 8 Dec 2026

- A fresh Debug build with JDK 17.0.14 passed `:app:compileDebugKotlin`, `:app:testDebugUnitTest` and `:app:assembleDebug`. All ten focused tests passed across `UnifiedToolCatalogTest` (2), `HardwareShortcutEngineTest` (5) and `CircleSearchEngineTest` (3). The first incremental APK crashed at startup with `NoSuchMethodError` in `EngineController.loadEngineConfig`. Building the same sources in an empty output tree resolved it.
- Installed the x86_64 APK on `Medium_Phone_API_36.1` (`emulator-5554`). The AVD would not boot on C: due to free space, so the run used a copy of its existing data at `A:/PrivaGPT-overlay-verification-31072`. The installed APK and the workspace file `app/build/outputs/apk/debug/app-x86_64-debug.apk` had the same SHA-256, `c129f5fc44725fdd4c3fbd6a6ca9c324ddfecd9589e060f9dbe6e30abed012fa`.
- With `SYSTEM_ALERT_WINDOW` denied, tapping `الزر العائم` opened system overlay settings. Returning with permission off left zero assistant windows and no running assistant service. After granting permission in Settings and returning, tapping `المساعد العائم الذكي` started the service. With permission granted, both the catalog entry and the quick toggle started and stopped it directly. Tapping `المساعد الصوتي الحي` opened `AssistantPopupActivity` with zero overlay windows.
- After `adb shell input keyevent KEYCODE_HOME`, `adb shell dumpsys window windows` showed one PrivaGPT `APPLICATION_OVERLAY` over NexusLauncherActivity with `isOnScreen=true` and `isVisible=true`. On Settings home and Display settings the window retained its surface but reported `isVisible=false`. Settings home set `HIDE_NON_SYSTEM_OVERLAY_WINDOWS`. Returning to Home restored the same window. Tapping `إيقاف الزر العائم` removed the window and service.

**Next action.** Implement the draggable `دائرة البحث` bubble and its transition to and from the lasso. The broader device matrix, process restart and presentation-phone checks remain pending.

## Stabilization handoff, 8 Dec 2026

- [x] Circle AI waits for the current crop and requires actual selected text or an image. The input question is not evidence by itself. A visual crop needs explicit AI action and a vision-capable provider. Hybrid visual requests use the configured cloud provider rather than silently becoming text. Success requires a completed nonempty result without an error.
- [x] The voice popup offers an explicit handoff to the existing floating button, with Android overlay permission if needed. The handoff does not keep the microphone running in the background.
- [ ] On the target phone verify crop timing, image + question, missing capture, local text-only model, provider error, clear/redraw, popup to bubble, and Home behavior under Android policy. The independent Circle draggable bubble remains pending.

## Preview 1.0.1: frozen-frame Circle and floating launch
Circle prepares a permitted accessibility screenshot, then draws and crops on that same
frozen bitmap. Mapping includes overlay origin and rejects mismatched geometry/orientation;
no stale screenshot or Shizuku fallback should be used. Quick Settings uses a non-exported
entry Activity. Google/Bing open text queries (typed or extracted); ask the image model
only through the separate image action. No search-provider API credentials are implied.
The assistant bubble is a separate overlay and remains a launch control, not an always-on
microphone. First-use permissions may require enabling overlays; Quick Settings and pinned
launcher shortcuts are device/launcher-dependent. The translation overlay uses a bounded
draggable, theme-aware panel; distinguish local translation, cloud route, and offline
phrasebook. Never claim translation succeeded merely because unchanged text was returned.

### Voice refinements
Assistant popup hold captures one voice turn and releases it into assistant chat;
cancellation discards it. Recognition is from Android's selected speech service here,
not a guarantee of offline Whisper. The Voice-only Home widget opens the foreground
popup without sending a screenshot. Launcher pin availability varies. The persistent
overlay is a small launch control, not a background recorder, and its runtime permission
does not imply microphone access. Conversation Interpreter and media SRT offer the
separately configured on-device Whisper path.

### Circle selection: full text and explicit image handoff

- Circle uses a scoped accessibility capture with screen bounds and visible text/content descriptions, up to 12,000 chars per item and 80,000 per snapshot. Other surfaces retain their existing limits. Redaction and the package blocklist stay on for this selection path. The copy action uses all selected accessibility labels, not just the nearest candidate. This is not OCR for images with no accessibility text.
- Google text search first tries the Google app using Android's public `ACTION_WEB_SEARCH` + query extra, then uses a browser URL; Bing uses a browser URL directly. These paths only send text and do not upload a screenshot.
- Direct crop sharing is offered only if Lens or the main Google app resolves Android's public `ACTION_SEND` for JPEG; only the Lens target is labeled Lens. Otherwise users can explicitly choose an image-capable receiver in Android Sharesheet. No private Lens API, automatic upload, or assertion that a provider successfully analyzed the image. The non-exported circle-only FileProvider grants read access to a copy of the displayed crop, never the frozen full screen. Cache cleanup removes outdated exports on a subsequent Circle launch.
- Verify on Android: select several visible labels and compare complete clipboard text; search with and without the Google app; test Lens present without a compatible receiver; use a local share receiver to verify it receives only the image visible in the preview.
