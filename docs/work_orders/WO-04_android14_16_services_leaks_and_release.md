# WO-04 — Android 14–16 Foreground Services, Resource Leaks, 16 KiB Alignment & R8 Hardening

## 1. Goal & Risk Summary
Eliminate Android 14–16 Foreground Service crashes (`LiveVoiceAssistantService` `ForegroundServiceDidNotStartInTimeException`, background `startService(...ACTION_STOP)` `IllegalStateException` across 4 overlay services, and background `LIVE_SUBTITLES` microphone FGS `SecurityException`), fix native/UI resource leaks (`MediaProjection`/`VirtualDisplay`/`ImageReader` in `ScreenTranslateOverlayService`, 75–500 MB `WhisperBridge` heap & `OverlayComposeLifecycleOwner` in `LiveSubtitleService` / `FloatingAssistantOverlayService`, `Activity` reference in `ScreenPortalActivity`, and ~192 KB `SavedStateHandle` Binder overflow in `ChatSessionState`), require explicit Vision cloud confirmation in `CircleToSearchOverlayService`, enable 16 KiB `.so` packaging alignment for all builds (`useLegacyPackaging = false`), and harden ProGuard/R8 rules (`@Keep` on `DelayedOpenReminder` + Serialization/Room/AIDL/JNI keeps).
**Primary Risk:** Causing R8 `minifyReleaseWithR8` warnings/stripping or Manifest action mismatches between `MainActivity`/`ShortcutDispatcher` and `AndroidManifest.xml`. Always run `:app:lintDebug` and `:app:assembleRelease` to verify 16 KiB alignment and R8 shrinking end-to-end.

---

## 2. Exact Files to Modify
1. `app/src/main/java/com/privagpt/mobile/features/assistanttrigger/LiveVoiceAssistantService.kt` (`L113–L160`, `L545–L563` — `onStartCommand`, `startFromVisibleActivity`)
2. `app/src/main/java/com/privagpt/mobile/features/screentranslate/ScreenTranslateOverlayService.kt` (`L318–L342`, `L997–L1002` — `CLOUD_IMAGE` `finally` `cleanupProjection`, `companion object.stop`)
3. `app/src/main/java/com/privagpt/mobile/features/livesub/LiveSubtitleService.kt` (`L282–L288`, `L538–L541`, `L597–L615`, `L642–L652`, `L802–L820`, `L903–L907` — `attachSubtitlePill`, `audioLevel`, `exportTranscript`, pill drag clamping, `onDestroy` Whisper release, `companion object.stop`)
4. `app/src/main/java/com/privagpt/mobile/service/overlay/FloatingAssistantOverlayService.kt` (`L338–L344`, `L373–L404`, `L506–L511` — `attachOverlay`, `launchUniversalWriting` blocked-app + internal-auth guard, `companion object.stop`)
5. `app/src/main/java/com/privagpt/mobile/features/calltranslate/CallInterpreterService.kt` (`L540–L545` — `companion object.stop`)
6. `app/src/main/java/com/privagpt/mobile/features/circlesearch/CircleToSearchOverlayService.kt` (`L538–L585` — `runAiExplainSelection` Vision cloud disclosure & origin/model pins)
7. `app/src/main/java/com/privagpt/mobile/features/assistanttrigger/ShortcutDispatcher.kt` (`L78–L92` — `ShortcutTargetAction.LIVE_SUBTITLES` background FGS guard)
8. `app/src/main/java/com/privagpt/mobile/features/screenportal/ScreenPortalActivity.kt` (`L117–L125`, `L165–L185`, `onDestroy` — `AgentExecutionMonitor` leak & `LOCAL_GGUF` error formatting)
9. `app/src/main/java/com/privagpt/mobile/features/chat/ChatSessionState.kt` (`L12–L84` — `MAX_CHAT_DRAFT_LENGTH` & total Binder budget cap)
10. `app/src/main/java/com/privagpt/mobile/features/taskplanner/DelayedAppOpenScheduler.kt` (`L25–L35` — `@Keep` on `DelayedOpenReminder`)
11. `app/build.gradle.kts` (`L134–L138`) & `app/src/main/AndroidManifest.xml` (`L112–L118` — `useLegacyPackaging = false`, `${applicationId}` custom action namespacing)
12. `app/proguard-rules.pro` (`L1–L34` — Room, Kotlinx Serialization `Companion.serializer()`, AIDL, and JNI keep rules)

---

## 3. Do-Not-Touch Guardrails
- **Do NOT** change `applicationId`, `versionCode`, `versionName`, `minSdk`, `targetSdk`, or add any `<uses-permission>` in `app/build.gradle.kts` / `AndroidManifest.xml`.
- **Do NOT** alter `ScreenTranslateOverlayService`'s `CLOUD_IMAGE` privacy/blocked-app check added in **WO-01** (`L276–L332`); only update the `finally` block (`L338–L340`) and `companion object.stop` (`L997–L1001`).
- **Do NOT** touch `features/incall/` (`InAppCallActivity.kt`, `voice_call.html/.js/.css`).
- **Do NOT** remove any existing `-keep` rule in `app/proguard-rules.pro`; only append/strengthen missing rules.

---

## 4. Surgical Specification per Fix

### Fix 4.1 — Android 14–16 Foreground Service Lifecycle Compliance (`P4-P0-3`, `P4-P1-8`, `P4-P1-9`)
1. **`LiveVoiceAssistantService.kt` (`L113–L160`, `L545–L563`):**
   - Every path entered via `ContextCompat.startForegroundService()` **must** call `startForeground(...)` within 5 seconds before `stopSelf()`, or Android throws fatal `ForegroundServiceDidNotStartInTimeException`.
   - First, in `startFromVisibleActivity()` (`L545–L558`), pre-check `Settings.canDrawOverlays(activity)`, `hasMic(activity)`, and notification channel enabled/non-`IMPORTANCE_NONE` **before** calling `ContextCompat.startForegroundService(...)` (showing the toast directly if unavailable so the FGS isn't even started).
   - Second, inside `onStartCommand()` (`L113–L158`), create the notification channel and build `notification` **at the top of `onStartCommand`** before any early-return `endSession(...)` branch: call `runCatching { startForeground(NOTIFICATION_ID, notification, ...) }` (falling back to `ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST` or base `startForeground` if mic permission was revoked mid-flight) before calling `stopSelf()`.
2. **Replace `context.startService(...ACTION_STOP)` with `context.stopService(...)` (`P4-P1-8`):**
   - Update `companion object fun stop(context: Context)` in all 4 services (`FloatingAssistantOverlayService.kt:L506–L510`, `ScreenTranslateOverlayService.kt:L997–L1001`, `LiveSubtitleService.kt:L904–L906`, `CallInterpreterService.kt:L541–L543`) to call:
     `runCatching { context.stopService(Intent(context, <ServiceClass>::class.java)) }`
     (each service's `onDestroy()` already tears down overlays, jobs, projections, and notifications cleanly, and `stopService()` never throws `BackgroundServiceStartNotAllowedException`).
3. **`ShortcutDispatcher.kt` (`L78–L90`, `P4-P1-9`):**
   - For `ShortcutTargetAction.LIVE_SUBTITLES`: on Android 14+ (`Build.VERSION.SDK_INT >= 34`), if `context !is android.app.Activity` (e.g. hardware key press inside `PrivaAccessibilityService` while PrivaGPT is backgrounded), launch `SuperToolActivity.launch(context, SuperToolId.LIVE_SUBTITLES)` instead of calling `LiveSubtitleService.startMicMode(context)` from background (which Android 14–16 blocks for `FOREGROUND_SERVICE_TYPE_MICROPHONE`).

### Fix 4.2 — MediaProjection, Whisper Native Heap, Overlay Lifecycle, Activity & Binder State Leaks (`P4-P0-5`, `P4-P1-1`, `P4-P1-3`, `P4-P1-10`, `P5-P1-9`, `P3-P1-7`)
1. **`ScreenTranslateOverlayService.kt:L338–L341` (`P4-P1-1`):**
   - In `CaptureMode.CLOUD_IMAGE`'s `finally` block:
     ```kotlin
     } finally {
         file.delete()
         withContext(Dispatchers.Main) { cleanupProjection() }
     }
     ```
     so `VirtualDisplay`, the 2-buffer `RGBA_8888` `ImageReader`, and `MediaProjection` (plus Android's red recording indicator) stop immediately after the single frame is captured.
2. **`LiveSubtitleService.kt` (`P4-P0-5`, `P4-P1-3`):**
   - In `onDestroy()` (`L809–L820`): release native `WhisperBridge` memory (`75–500 MB`) before `super.onDestroy()`:
     `(application as? PrivaGptApplication)?.container?.let { c -> c.appScope.launch { c.speechToTextEngine.release() } }`.
   - In `attachSubtitlePill()` (`L284, L803–L807`): assign `lifecycleOwner = owner` inside `runCatching { owner.attachTo(view); wm.addView(view, params); overlayView = view; lifecycleOwner = owner }.onFailure { owner.destroy(); stopSelf() }`.
   - Clamp drag coordinates (`L644–L649`) using `OverlayPositionClamping.clamp(...)` so the pill can never be dragged off-screen.
   - At `L539`, do not write Compose `mutableFloatStateOf` (`audioLevel`) from `Dispatchers.IO`; throttle updates (every `>= 80ms`) via `mainHandler.post { audioLevel = ... }`.
   - In `exportTranscript()` (`L597–L614`): check `PrivacyFirewall.deny("live_subtitle_export")` first (showing `"الوضع المحلي فقط يمنع المشاركة الخارجية"` if blocked), write `outFile.writeText(content)` inside `serviceScope.launch(Dispatchers.IO)`, and wrap `startActivity(chooser)` on `Dispatchers.Main` inside `runCatching`.
3. **`FloatingAssistantOverlayService.kt` (`P4-P0-1`, `P4-P1-10`):**
   - In `attachOverlay()` (`L339–L343`): wrap `wm.addView(view, params)` in `runCatching` and call `owner.destroy()` on failure so `OverlayComposeLifecycleOwner` never leaks.
   - In `launchUniversalWriting()` (`L373–L404`): if `screenSnap?.blockedApp == true` or `PrivacyRedactor.isSensitivePackage(screenSnap?.pkg.orEmpty(), keyStore.customBlockedPackages)`, show a brief toast (`"هذا التطبيق محمي بواسطة حارس الخصوصية"`) and return immediately without calling `readActiveEditableText()` or starting `ProcessTextActivity`. Attach `SuperToolActivity.attachInternalAuth(this, intent)` on legitimate internal `ProcessTextActivity` launches (matching **WO-01** Fix 1.4).
4. **`CircleToSearchOverlayService.kt:L538–L585` (`P4-P1-2`):**
   - In `runAiExplainSelection()`: if `PrivacyFirewall.isBlocked()`, block immediately with a bilingual Local-only message. When `keyStore.activeAiMode == PreferredAiMode.HYBRID_LOCAL_CLOUD` (or `CLOUD_OPENAI`), require explicit one-tap user approval showing the resolved cloud host + Vision model before uploading the cropped JPEG, and pass **both** `expectedCloudBaseUrl = base` and `expectedCloudModel = visionModel` to `orchestrator.runPrompt(...)`.
5. **`ScreenPortalActivity.kt` (`L117–L125, L165–L185`, `P5-P1-9`):**
   - Clear `AgentExecutionMonitor` stop handler in `runPrompt`'s `finally` block and in `Activity.onDestroy()` (e.g. `AgentExecutionMonitor.finishRun()` / clear callback if owned by this run) so the destroyed `Activity` cannot stay pinned by the process singleton.
   - Pass `mode = PreferredAiMode.LOCAL_GGUF` (not `container.keyStore.activeAiMode`) to `ChatErrorFormatter.formatProviderError(...)` at `L165–L170` and `L179–L184`.
6. **`ChatSessionState.kt:L12–L84` (`P3-P1-7`):**
   - Lower `MAX_CHAT_DRAFT_LENGTH` from `8_000` to `2_000` and enforce `MAX_TOTAL_DRAFT_CHARS = 16_000` across stored drafts (evicting oldest non-active drafts first) so `SavedStateHandle` stays well below Android's 500 KB Binder parcel limit.

### Fix 4.3 — 16 KiB `.so` Alignment, Manifest Action Namespacing & R8 Keep Verification (`P4-P1-5`, `P5-P1-6`, `P4-P2-8`)
1. **`app/build.gradle.kts:L134–L138`:**
   - Replace `useLegacyPackaging = !standaloneTest` with `useLegacyPackaging = false` so **all** Debug, Preview, and Release APKs store native `.so` libraries uncompressed at 16 KiB-aligned ZIP/ELF boundaries (required for Android 15/16 `targetSdk = 36`).
2. **`app/src/main/AndroidManifest.xml:L112–L118` (+ any Kotlin constant referencing those 2 custom actions):**
   - Namespace custom implicit actions `com.privagpt.mobile.ACTION_VOICE_ASSISTANT` and `com.privagpt.mobile.ACTION_GEMINI_SCREEN` to `${applicationId}.ACTION_VOICE_ASSISTANT` and `${applicationId}.ACTION_GEMINI_SCREEN` (and use `${BuildConfig.APPLICATION_ID}.ACTION_*` if referenced in Kotlin) so side-by-side Preview (`com.privagpt.mobile.preview`) and production installs never collide.
3. **`DelayedAppOpenScheduler.kt:L26` & `app/proguard-rules.pro`:**
   - Add `@androidx.annotation.Keep` to `@Serializable data class DelayedOpenReminder`.
   - Append to `app/proguard-rules.pro`:
     ```proguard
     # Kotlinx Serialization: preserve Companion.serializer() across all app @Serializable models
     -keepclassmembers @kotlinx.serialization.Serializable class com.privagpt.mobile.** {
         public static ** Companion;
         <fields>;
     }
     -keepclassmembers class com.privagpt.mobile.**$Companion {
         kotlinx.serialization.KSerializer serializer(...);
     }

     # Room Entities, DAOs, and generated implementations
     -keep @androidx.room.Entity class com.privagpt.mobile.** { *; }
     -keep @androidx.room.Fts4 class com.privagpt.mobile.** { *; }
     -keep interface com.privagpt.mobile.data.db.** { *; }

     # Shizuku AIDL inner Proxy & Native Whisper / Llama JNI bridges
     -keep class com.privagpt.mobile.shizuku.IPrivaUserService$Stub$* { *; }
     -keep class com.privagpt.mobile.ai.speech.** { *; }
     ```

---

## 5. Required Regression Tests
1. **Update `app/src/test/java/com/privagpt/mobile/features/chat/ChatSessionPolicyTest.kt`:**
   - `draftStorageEnforces2000CharPerSessionAnd16000TotalBinderBudget()` — verifies pasting twelve 8,000-char drafts truncates/evicts oldest non-active sessions so total serialized chars never exceed `16,000`.
2. **Update `app/src/test/java/com/privagpt/mobile/core/security/ManifestPrivacyPolicyTest.kt`:**
   - `customAssistantActionsAreNamespacedWithApplicationIdPlaceholder()` — parses `AndroidManifest.xml` and verifies custom `ACTION_VOICE_ASSISTANT` / `ACTION_GEMINI_SCREEN` use `${applicationId}` rather than hardcoded `com.privagpt.mobile`.
3. **Update `app/src/test/java/com/privagpt/mobile/features/taskplanner/DelayedOpenRequestTest.kt`:**
   - `delayedOpenReminder carriesKeepAnnotationAndRoundTripsJson()` — asserts `DelayedOpenReminder::class.java.isAnnotationPresent(androidx.annotation.Keep::class.java)` and verifies JSON round-trip serialization.
4. **Add `app/src/test/java/com/privagpt/mobile/features/circlesearch/CircleVisionPrivacyGateTest.kt`:**
   - `hybridModeRequiresExplicitVisionCloudApprovalAndBlocksUnderLocalOnly()` — verifies `CircleToSearch` Vision explain refuses silent `HYBRID → CLOUD` upload until destination + model are confirmed and blocks completely when `PrivacyFirewall.isBlocked()`.

---

## 6. Verification Commands
Run in Windows PowerShell from `c:\Users\mahmoud\Desktop\study\AI\PrivaGPT`:
```powershell
.\gradlew.bat --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug :app:assembleRelease
.\gradlew.bat --no-daemon -PprivaOfflineOcr=true :app:assembleRelease
python docs/plan/checks/check_source_encoding.py
```

---

## 7. Changelog Entry Template
Append this exact 4-line block to `docs/work_orders/CHANGELOG_FINAL.md` upon completion:
```markdown
### WO-04 — Android 14–16 Foreground Services, Resource Leaks, 16 KiB Alignment & R8 Hardening
- **Fixed:** Prevented `LiveVoiceAssistantService` `ForegroundServiceDidNotStartInTimeException`, switched 4 overlay `stop()` helpers from `startService()` to `stopService()`, routed background `LIVE_SUBTITLES` shortcuts via `SuperToolActivity` on Android 14+, released `ScreenTranslate` `MediaProjection`/`VirtualDisplay` after one-shot `CLOUD_IMAGE` and `WhisperBridge` native heap on `LiveSubtitleService.onDestroy()`, guarded `OverlayComposeLifecycleOwner` & `ScreenPortalActivity` leaks, enforced `CircleToSearch` Vision cloud consent/pinning, capped `ChatSessionState` Binder draft size, set `useLegacyPackaging = false` globally for 16 KiB `.so` alignment, namespaced Manifest implicit actions, and hardened R8/ProGuard keeps (`@Keep DelayedOpenReminder` + Serialization/Room/AIDL/JNI).
- **Tests:** Updated `ChatSessionPolicyTest`, `ManifestPrivacyPolicyTest`, `DelayedOpenRequestTest`, added `CircleVisionPrivacyGateTest`, and passed `:app:lintDebug` + `:app:assembleRelease` R8 builds for both Preview and default packages.
- **Device-Pending:** Physical verification of `zipalign -c -P 16 -v 4` on signed APK, MediaProjection red-indicator dismissal after one-shot Screen Translate, and background hardware-shortcut triggers on Honor Win RT (Android 16) & Infinix Smart 9 (Android 14).
```
