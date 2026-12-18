# WO-01 — Privacy Vault, Exported Surfaces & Cloud Destination Pinning

## 1. Goal & Risk Summary
Eliminate all critical privacy/credential leaks across the Hardware Encrypted Vault, Home Screen widgets, exported `SuperToolActivity` / `ProcessTextActivity` surfaces, `PrivaNotificationListenerService`, `PrivaAccessibilityService` (including its 2.5s Main-Looper gesture deadlock), `ScreenTranslateOverlayService` `CLOUD_IMAGE` null-safety bypass, `FilesQaController` `ONLINE` disclosures + 3 GB OOM traps, and `OpenAiCompatibleClient` silent origin/model rerouting.
**Primary Risk:** Breaking Honor Launcher static shortcuts (`res/xml/shortcuts.xml`) or Home Screen widget `PendingIntent`s while locking down `SuperToolActivity`, or breaking Google AI Studio URL normalization while disabling cross-origin OpenRouter rerouting. Follow the exact token-auth and origin-normalization specifications below to keep static shortcuts, widgets, and Google endpoints 100% functional.

---

## 2. Exact Files to Modify
1. `app/src/main/java/com/privagpt/mobile/features/vault/EncryptedVaultScreen.kt` (`L56–L95`, `L205–L285` — `openVaultPrefs`, `EncryptedVaultScreen`)
2. `app/src/main/java/com/privagpt/mobile/features/superhub/SuperToolActivity.kt` (`L125–L214` — `onCreate`, `onNewIntent`, `handleDispatchTrampoline`, `companion object`)
3. `app/src/main/java/com/privagpt/mobile/features/widgets/WidgetDataHelper.kt` (`L65–L86`, `L133–L153` — `openToolPendingIntent`, `triggerShortcutPendingIntent`, `readLatestClipboardOrPinnedNote`, `readDailyBriefLines`)
4. `app/src/main/java/com/privagpt/mobile/core/perception/PrivacyRedactor.kt` (`L48–L55` — `API_TOKEN_REGEX`)
5. `app/src/main/java/com/privagpt/mobile/service/accessibility/PrivaAccessibilityService.kt` (`L245–L260`, `L408–L486`, `L544–L574`, `onDestroy` — `tapText`, `inputTextIntoFocusedOrFirstEditable`, `readActiveEditableText`, `dispatchSyncGesture`)
6. `app/src/main/java/com/privagpt/mobile/features/writing/ProcessTextActivity.kt` (`L123–L215`, `L480–L515` — `onCreate`, `runTransform`, `"Inject"` action)
7. `app/src/main/java/com/privagpt/mobile/features/smartnotif/PrivaNotificationListenerService.kt` (`L41–L82` — `onNotificationPosted`)
8. `app/src/main/java/com/privagpt/mobile/features/smartnotif/SmartNotificationEngine.kt` (`L70–L105` — `analyzeNotifications`)
9. `app/src/main/java/com/privagpt/mobile/features/smartnotif/SmartNotificationScreen.kt` (`L195–L238` — `"✨ AI Summary"` handler)
10. `app/src/main/java/com/privagpt/mobile/features/screentranslate/ScreenTranslateOverlayService.kt` (`L261–L341` — `triggerCaptureAndTranslate` `CaptureMode.CLOUD_IMAGE` branch)
11. `app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt` (`L70–L105`, `L194–L212`, `L385–L465` — `FilesQaUiState`, `openDocumentPreview`, `askQuestion`)
12. `app/src/main/java/com/privagpt/mobile/ai/cloud/OpenAiCompatibleClient.kt` (`L80–L145`, `L200–L240`, `L360–L583`, `L694–L722` — `streamChat`, `consumeResponse`, `transcribeViaChatInputAudio`, `transcribeAndTranslateAttempt`, `resolveEffectiveEndpoint`, `resolveFastRealtimeAudioModel`)
13. `app/src/main/java/com/privagpt/mobile/ai/provider/ProviderAdapters.kt` (`L109–L176` — `CloudOpenAiProvider.capabilities`, `CloudOpenAiProvider.streamGenerate`)

---

## 3. Do-Not-Touch Guardrails
- **Do NOT** set `android:exported="false"` on `SuperToolActivity` or `ProcessTextActivity` in `AndroidManifest.xml` (Honor Launcher static `shortcuts.xml` and Android `ACTION_PROCESS_TEXT` require `exported="true"`).
- **Do NOT** edit `core/security/SecureKeyStore.kt`, `EndpointOriginPolicy.kt`, `GeminiStudioEndpoint.kt`, or `ManualCloudModel.kt`.
- **Do NOT** change `EngineController.saveApiConfig()` key-prefix convenience auto-switching in this WO; only remove silent runtime origin switching inside `OpenAiCompatibleClient.resolveEffectiveEndpoint()`.
- **Do NOT** change `ScreenTranslateOverlayService.cleanupProjection()` or `companion object.stop()` in this WO (reserved for **WO-04**).
- **Do NOT** alter any verified Arabic UI labels (`"تم الحفظ بتشفير AES-256 ✓"`, `"هذا المحتوى محمي ولن يُرسل"`, `"لم أقدر أوثّق إجابة من المقاطع المحددة. راجع المصادر أو جرّب البحث في النص."`).

---

## 4. Surgical Specification per Fix

### Fix 1.1 — Non-Destructive Vault Keystore Handling, `FLAG_SECURE`, `ON_STOP` Lock & Sensitive Clipboard (`P5-P0-1`)
- **Before:** `openVaultPrefs()` catches any `Throwable`, calls `deleteSharedPreferences(VAULT_PREFS)` (destroying all user secrets on transient Keystore errors), and falls back to plaintext `privagpt_hardware_vault_fallback.xml` while still toasting `"Saved with AES-256 ✓"`. `entries` are decoded before `unlocked`, `revealedIds` persist on backgrounding, no `FLAG_SECURE` is set, and `"📋 نسخ"` writes plain `ClipData` without `EXTRA_IS_SENSITIVE` (which `WidgetDataHelper` immediately mirrors onto the Home Screen).
- **After:**
  1. Replace `openVaultPrefs(context)` with `internal fun tryOpenEncryptedVaultPrefs(context: Context): Result<SharedPreferences>` that **never** calls `deleteSharedPreferences` and **never** opens a plaintext fallback file.
  2. When `Result.isFailure`, display a clear bilingual error card (`"تعذّر فتح خزنة التشفير العتادية مؤقتاً. لم تُحذف بياناتك؛ أعد المحاولة بعد فتح قفل الجهاز."` / `"Hardware Keystore temporarily unavailable. Your data was not deleted; unlock device and retry."`) with a `"Retry"` button, and disable saving/revealing so `"Saved with AES-256 ✓"` is impossible without real `AES256_GCM` storage.
  3. Decode `entries` **only** when `unlocked && vaultPrefs != null`; on `Lifecycle.Event.ON_STOP` (via `LifecycleEventObserver`), clear `revealedIds = emptySet()`, clear in-memory `entries = emptyList()` if `hasDeviceLock`, and set `unlocked = !hasDeviceLock`.
  4. Apply `FLAG_SECURE` via `DisposableEffect(Unit)` on `(ctx as? Activity)?.window` while `EncryptedVaultScreen` is composed (restoring prior flag state on dispose).
  5. Mark copied secrets sensitive so Android 13+ hides clipboard previews and `WidgetDataHelper` ignores them, and auto-clear after 60s:
  ```kotlin
  internal fun buildVaultSecretClip(title: String, secret: String): ClipData =
      ClipData.newPlainText("privagpt_vault_secret", secret).apply {
          description.extras = PersistableBundle().apply {
              putBoolean("android.content.extra.IS_SENSITIVE", true)
          }
      }
  ```

### Fix 1.2 — `SuperToolActivity` Internal-Auth Token & Shortcut Allowlist + Widget Redaction (`P5-P0-2` / `P4-P1-6`, `P5-P1-1`, `P2-P1-6`)
- **Before:** Any third-party app can start `SuperToolActivity` with `EXTRA_DISPATCH_SHORTCUT` (bypassing `AssistantShortcutPolicy` pause to start microphone/overlay services) or `EXTRA_OPEN_TOOL_ID` (opening `ENCRYPTED_VAULT`, etc.). `WidgetDataHelper` reads raw clipboard/notification titles onto Home Screen widgets, and `PrivacyRedactor.API_TOKEN_REGEX` misses Groq `gsk_` keys.
- **After:**
  1. In `PrivacyRedactor.kt:L49–L51`, add `gsk_[A-Za-z0-9_-]{16,}` to `API_TOKEN_REGEX`.
  2. In `SuperToolActivity.companion object`:
     ```kotlin
     const val EXTRA_INTERNAL_AUTH = "extra_privagpt_internal_auth"
     private val EXTERNAL_SHORTCUT_ALLOWLIST = setOf(
         SuperToolId.CIRCLE_TO_SEARCH,
         SuperToolId.ASSISTANT_SHORTCUTS,
         SuperToolId.WIDGETS_GALLERY
     )
     @Synchronized
     fun internalAuthToken(context: Context): String {
         val file = File(context.applicationContext.noBackupFilesDir, "internal_activity_token")
         if (file.isFile) {
             val existing = runCatching { file.readText().trim() }.getOrDefault("")
             if (existing.length >= 32) return existing
         }
         val generated = java.util.UUID.randomUUID().toString() + java.util.UUID.randomUUID().toString()
         runCatching { file.writeText(generated) }
         return generated
     }
     fun attachInternalAuth(context: Context, intent: Intent): Intent =
         intent.putExtra(EXTRA_INTERNAL_AUTH, internalAuthToken(context))
     fun hasValidInternalAuth(context: Context, intent: Intent?): Boolean {
         val supplied = intent?.getStringExtra(EXTRA_INTERNAL_AUTH).orEmpty()
         return supplied.isNotBlank() &&
             java.security.MessageDigest.isEqual(
                 supplied.toByteArray(Charsets.UTF_8),
                 internalAuthToken(context).toByteArray(Charsets.UTF_8)
             )
     }
     ```
  3. Call `attachInternalAuth(context, this)` inside `SuperToolActivity.launch(...)`, `WidgetDataHelper.openToolPendingIntent(...)`, and `WidgetDataHelper.triggerShortcutPendingIntent(...)` (also wrap any internal caller constructing `EXTRA_UNIVERSAL_WRITING` if applicable).
  4. In `SuperToolActivity.handleDispatchTrampoline(intent)`: if `rawShortcut.isNotBlank()` and `!hasValidInternalAuth(this, intent)`, immediately `finish(); return true` without calling `ShortcutDispatcher.dispatch`.
  5. When resolving `EXTRA_OPEN_TOOL_ID` in `onCreate` and `onNewIntent`: if `!hasValidInternalAuth(this, intent)`, coerce `SuperToolId.fromId(...)` to `null` unless it is in `EXTERNAL_SHORTCUT_ALLOWLIST`. Also set/clear `FLAG_SECURE` on `window` whenever `activeToolState == SuperToolId.ENCRYPTED_VAULT`.
  6. In `WidgetDataHelper.readLatestClipboardOrPinnedNote(context)`: return `R.string.widget_note_prompt` (never reading raw clipboard) if `PrivacyFirewall.isBlocked()` OR `primaryClip == null` OR `PrivacyRedactor.isClipboardMarkedSensitive(primaryClip)` OR `primaryClip.description?.label == "privagpt_vault_secret"`; otherwise redact with `PrivacyRedactor.redactText(raw).first.orEmpty()`.
  7. In `WidgetDataHelper.readDailyBriefLines(context)`: read `customBlockedPackages` from `SecureKeyStore.PUBLIC_PREFS`, filter `captured` via `!PrivacyRedactor.isSensitivePackage(it.packageName, blocked)`, and sanitize `top.title` via `SmartNotificationEngine.maskSensitiveDigits(PrivacyRedactor.redactText(top.title).first.orEmpty())`.

### Fix 1.3 — `PrivaAccessibilityService` Sensitive-Field Guards & Non-Deadlocking `dispatchSyncGesture` (`P4-P0-1`, `P4-P0-6`, `P4-P1-4`)
- **Before:** `readActiveEditableText()`, `inputTextIntoFocusedOrFirstEditable()`, and `tapText()`'s miss-preview dump ignore `PrivacyRedactor.isSensitivePackage`, `node.isPassword`, `PrivacyRedactor.isPasswordInputType`, and API 34+ `isAccessibilityDataSensitive`. `dispatchSyncGesture()` schedules `GestureResultCallback` on Main Looper while blocking Main Looper on `latch.await(2500ms)`.
- **After:**
  1. Add helper `private fun isBlockedOrSensitiveNode(node: AccessibilityNodeInfo?, customBlocked: Set<String>): Boolean` checking: `node == null`, `PrivacyRedactor.isSensitivePackage(node.packageName?.toString().orEmpty(), customBlocked)`, `node.isPassword`, `PrivacyRedactor.isPasswordInputType(node.inputType)`, or `(Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)`. Read `customBlocked` from `(application as? PrivaGptApplication)?.container?.keyStore?.customBlockedPackages.orEmpty()`.
  2. In `readActiveEditableText()`: return `null` if foreground package is sensitive or candidate node satisfies `isBlockedOrSensitiveNode`, and pass returned text through `PrivacyRedactor.redactText(t).first` when `redactSensitiveNodes` is enabled.
  3. In `inputTextIntoFocusedOrFirstEditable()`: reject (`false to "Blocked: sensitive app or protected password field"`) if foreground package is sensitive or `isBlockedOrSensitiveNode(targetNode, customBlocked)` is `true`.
  4. In `tapText()`'s `matches.isEmpty()` branch (`L253–L258`): if foreground root package satisfies `PrivacyRedactor.isSensitivePackage(..., customBlocked)`, return `false to "No UI element matching '$cleanNeedle' (protected screen)"`; otherwise sanitize `preview` via `PrivacyRedactor.redactSnapshot(...)` before extracting up to 10 `Visible:` labels.
  5. In `dispatchSyncGesture()` (`L544–L573`): create a dedicated lazy `HandlerThread("PrivaA11yGestureCb").apply { start() }` (`gestureCbThread` + `gestureCbHandler`, cleaned up via `quitSafely()` in `onDestroy()`). Always pass `gestureCbHandler` as the 3rd argument to `dispatchGesture(gesture, callback, gestureCbHandler)` so `onCompleted`/`onCancelled` execute on `gestureCbThread` even if a caller invoked `dispatchSyncGesture` on `Looper.getMainLooper()`.

### Fix 1.4 — `ProcessTextActivity` & `SmartNotification` Privacy Boundaries (`P5-P0-3`, `P5-P0-4`)
- **`ProcessTextActivity.kt`:**
  1. Honor `EXTRA_UNIVERSAL_WRITING` and `EXTRA_SCREEN_SNAPSHOT_JSON` **only** when `SuperToolActivity.hasValidInternalAuth(this, intent)` is `true` (update `FloatingAssistantOverlayService` in WO-04 — and if `ProcessTextActivity` has a static helper `createUniversalIntent(context, ...)`, attach `SuperToolActivity.attachInternalAuth` there now).
  2. Validate `screenSnap` with `AgentScreenSafety.fresh(candidateSnap, System.currentTimeMillis(), container.keyStore.customBlockedPackages)`; if false, set `screenSnap = null`.
  3. In `runTransform()`: when `container.keyStore.activeAiMode != PreferredAiMode.LOCAL_GGUF`, fail closed if `PrivacyFirewall.isBlocked()`, redact both `screenContext` and `source` via `PrivacyRedactor.redactText(...)`, and pass `expectedCloudBaseUrl = container.keyStore.apiBaseUrl`.
  4. Before `"Inject"` (`L488–L502`) executes `input_text`, check `a11y?.getForegroundPackage(excludeOwnApp = true)` against `PrivacyRedactor.isSensitivePackage(..., container.keyStore.customBlockedPackages)` and abort with a toast if protected.
- **`PrivaNotificationListenerService.kt` / `SmartNotificationEngine.kt` / `SmartNotificationScreen.kt`:**
  1. In `onNotificationPosted`: drop any `sbn` where `sbn.notification?.visibility == Notification.VISIBILITY_SECRET` or `PrivacyRedactor.isSensitivePackage(sbn.packageName, customBlockedPackages)` is `true`.
  2. In `SmartNotificationEngine.analyzeNotifications`: always apply `maskSensitiveDigits` + `PrivacyRedactor.redactText(...).first.orEmpty()` to **`item.title`** as well as `item.body`.
  3. In `SmartNotificationScreen.kt:L206–L212`: pass `modeOverride = PreferredAiMode.LOCAL_GGUF` on `"✨ AI Summary"` (or block cloud dispatch unless local-only is off and an explicit Cloud Disclosure dialog for notification digest is confirmed with mandatory masking).

### Fix 1.5 — `ScreenTranslateOverlayService` `CLOUD_IMAGE` Fail-Closed Guard (`P4-P0-2`)
- **Before:** `PrivaAccessibilityService.instance.value?.captureSnapshot(...)?.blockedApp != true` evaluates `null != true` (`true`) when Accessibility is off, and ignores `redactedCount > 0` and `expectedCloudModel`.
- **After (`L276–L332`):**
  1. If `PrivacyFirewall.isBlocked()`, set `statusHint = "الوضع المحلي فقط يمنع إرسال صورة الشاشة للسحابة"` and `return@launch`.
  2. Read `val a11y = PrivaAccessibilityService.instance.value` and `val snap = a11y?.captureSnapshot(redactSensitive = true, customBlockedPackages = container.keyStore.customBlockedPackages, excludeOwnApp = true)`.
  3. Evaluate via pure helper `internal fun canUploadScreenTranslateImage(a11yConnected: Boolean, snap: ScreenSnapshot?, userConfirmedUnverifiedScreen: Boolean): Boolean`:
     - If `snap != null && (snap.blockedApp || snap.redactedCount > 0)` → `false` (`statusHint = "هذا المحتوى محمي ولن يُرسل"`).
     - If `!a11yConnected || snap == null` → return `userConfirmedUnverifiedScreen` (if `false`, surface an explicit in-overlay confirmation state warning that Accessibility protection is off and showing target `cloudBaseUrl` + `visionModel` before capturing/uploading).
  4. Pass both `expectedCloudBaseUrl = cloudBaseUrl` and `expectedCloudModel = resolvedVisionModel` to `orchestrator.runPrompt(...)`.

### Fix 1.6 — `FilesQaController` Cloud Disclosure Pinning & 3 GB OOM Guards (`P3-P0-1`, `P3-P1-3`, `P3-P1-4`)
- **In `FilesQaController.kt`:**
  1. **Remove silent model auto-pick (`L388–L393`):** Delete `.ifBlank { modelManager.state.value.discoveredModels.firstOrNull(fileRole::acceptsLocalModel)?.pathOrUri.orEmpty() }` so `filesLocalPath` uses only `keyStore.localModelForRole(fileRole).ifBlank { keyStore.selectedLocalModelPath }`.
  2. **Bound `openDocumentPreview` (`L194–L211`):** Cap `combined` at `MAX_PREVIEW_CHARS = 48_000`; if truncated, append `"\n\n---\n" + loc("… تم عرض أول ٤٨٬٠٠٠ حرف حفاظاً على الذاكرة. استخدم وضع البحث لتصفّح باقي الفقرات.", "… Showing first 48,000 characters to protect memory. Use Search mode to browse all paragraphs.")`.
  3. **Pin & disclose `FilesQaMode.ONLINE` (`L445–L463`):** Resolve `val base = keyStore.apiBaseUrl.trim()` and `val cloudModel = keyStore.cloudModelForRole(fileRole, base).ifBlank { keyStore.apiModel.trim() }`. Check `PrivacyFirewall.isBlocked()` first; require destination approval (`pendingOnlineDisclosureTarget` in `FilesQaUiState` or verified `(normalizeOrigin(base), cloudModel)` acknowledgment matching `ChatDocumentCloudTarget` semantics) before streaming; pass `expectedCloudBaseUrl = base` and `expectedCloudModel = cloudModel` in `ProviderRequest`.

### Fix 1.7 — `OpenAiCompatibleClient` & `CloudOpenAiProvider` Strict Origin/Model Invariance & Byte Caps (`P1-P0-3`, `P1-P1-3`, `P1-P1-9`)
- **`OpenAiCompatibleClient.kt`:**
  1. In `resolveEffectiveEndpoint(baseUrl, apiKey)` (`L700–L713`): remove the two cross-origin `isOpenRouter` rewrite branches (`L705–L709`). Return `(GeminiStudioEndpoint.compatibilityBase(cleanBase) ?: cleanBase) to cleanKey`.
  2. In `streamChat` (`L105–L109`): replace `.ifBlank { GEMINI_FALLBACK_MODEL }` with `ManualCloudModel.normalize(effectiveBase, model)` and fail immediately via `trySendBlocking(AiStreamEvent.Error(...)); close(); return@callbackFlow` if `normalizedModel.isBlank()`.
  3. Remove silent `GEMINI_FALLBACK_MODEL` retry on HTTP 404/429/503 in `consumeResponse` (`L220–L223`) and `transcribeAndTranslateAttempt` (`L532–L540`), and update `resolveFastRealtimeAudioModel` (`L715–L720`) to return `ManualCloudModel.normalize(effectiveBase, configuredModel).ifBlank { GEMINI_FALLBACK_MODEL }`.
  4. Before calling `imageJpegFile.readBytes()` (`L128`) or `wavFile.readBytes()` (`L415, L496`), enforce `require(imageJpegFile.length() <= MAX_IMAGE_UPLOAD_BYTES)` (`8 MiB`) and `require(wavFile.length() <= MAX_AUDIO_UPLOAD_BYTES)` (`12 MiB`), emitting a clean `AiStreamEvent.Error` / `Result.failure`.
  5. Replace all 4 `.contains("generativelanguage.googleapis.com", ignoreCase = true)` checks (`L363, L542, L573, L579`) with `GeminiStudioEndpoint.isGoogleOrigin(cleanBase)`, guard `Authorization: Bearer $apiKey` (`L445, L526`) with `if (apiKey.isNotBlank())`, and use `trySendBlocking` on early error exits (`L81, L88, L93, L99, L202`).
- **`ProviderAdapters.kt` (`CloudOpenAiProvider`):**
  1. At `L117`, use `GeminiStudioEndpoint.isGoogleOrigin(base)`.
  2. At `L153–L162`, run the `normalizeOrigin(effectiveBase) != normalizeOrigin(base)` guard **unconditionally** on every request (not gated on `request.expectedCloudModel != null`).

---

## 5. Required Regression Tests
1. **Update `app/src/test/java/com/privagpt/mobile/core/perception/PrivacyRedactorTest.kt`:**
   - `redactsGroqGskApiTokenInTextAndHybridBoundary()` — verifies `gsk_...` token is replaced by `[REDACTED_TOKEN]` and triggers `HybridPrivacyBoundary.containsPrivateMaterial`.
2. **Add `app/src/test/java/com/privagpt/mobile/features/vault/VaultAndTrampolineSecurityTest.kt`:**
   - `vaultFailureDoesNotDeleteExistingVaultOrFallbackToPlaintext()` — simulated Keystore throw returns `Result.failure` without deleting prefs or creating `*_fallback`.
   - `superToolTrampolineRejectsUnauthenticatedShortcutAndVaultDeepLink()` — verifies external intents without `EXTRA_INTERNAL_AUTH` cannot trigger `EXTRA_DISPATCH_SHORTCUT` or open `SuperToolId.ENCRYPTED_VAULT`, while allowlisted `CIRCLE_TO_SEARCH` succeeds.
   - `screenTranslateCloudImageFailsClosedWhenAccessibilityNullOrRedacted()` — tests `canUploadScreenTranslateImage(false, null, false) == false` and `canUploadScreenTranslateImage(true, snapWithRedactions, true) == false`.
3. **Update `app/src/test/java/com/privagpt/mobile/features/smartnotif/SmartNotificationEngineTest.kt`:**
   - `masksOtpAndTokensInNotificationTitleAsWellAsBody()` — asserts a 6-digit OTP in `item.title` is masked to `[***]` in `analyzeNotifications()` and `formatMarkdownDigest()`.
4. **Update `app/src/test/java/com/privagpt/mobile/ai/cloud/OpenAiStreamTest.kt` & `core/security/GeminiStudioEndpointTest.kt`:**
   - `resolveEffectiveEndpointNeverRewritesOpenRouterToGoogleOrGroq()` — asserts `https://openrouter.ai/api/v1` with `AIza...` or `gsk_...` key is NOT rewritten to `googleapis.com` or `groq.com`.
   - `streamChatDoesNotSilentlySubstituteGeminiFallbackOn404Or429()` — loopback server returning `429` for user-configured model fails with quota error instead of issuing a second request for `gemini-flash-lite-latest`.
   - `oversizedImageRejectedBeforeReadBytesOom()` — file `> 8 MiB` returns `AiStreamEvent.Error` without reading into Base64 heap.
5. **Add `app/src/test/java/com/privagpt/mobile/features/filesqa/FilesQaPrivacyAndBoundsTest.kt`:**
   - `offlineModeDoesNotAutoPickUnselectedDiscoveredModel()`
   - `onlineModeRequiresApprovedDestinationAndPinsOriginAndModel()`
   - `documentPreviewTruncatesCleanlyAt48kChars()`

---

## 6. Verification Commands
Run in Windows PowerShell from `c:\Users\mahmoud\Desktop\study\AI\PrivaGPT`:
```powershell
.\gradlew.bat --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
python docs/plan/checks/check_source_encoding.py
```

---

## 7. Changelog Entry Template
Append this exact 4-line block to `docs/work_orders/CHANGELOG_FINAL.md` upon completion:
```markdown
### WO-01 — Privacy Vault, Exported Surfaces & Cloud Destination Pinning
- **Fixed:** Removed destructive Vault plaintext fallback, added `FLAG_SECURE` + `ON_STOP` re-lock + `EXTRA_IS_SENSITIVE` clipboard & widget redaction, locked `SuperToolActivity` & `ProcessTextActivity` exported surfaces with per-install internal auth tokens, filtered/masked banking notifications, fixed `PrivaAccessibilityService` sensitive-field leaks & `dispatchSyncGesture` Main-thread deadlock, closed `ScreenTranslate` `CLOUD_IMAGE` null-bypass, added `FilesQa` `ONLINE` cloud disclosure/pinning + 48k preview & model-selection OOM guards, and disabled silent `OpenAiCompatibleClient` origin/Gemini-fallback rerouting with 8/12 MiB upload caps.
- **Tests:** Added/updated `PrivacyRedactorTest`, `VaultAndTrampolineSecurityTest`, `SmartNotificationEngineTest`, `OpenAiStreamTest`, `GeminiStudioEndpointTest`, and `FilesQaPrivacyAndBoundsTest` (all green).
- **Device-Pending:** Physical verification of Android Keystore lock/unlock recovery, Honor Launcher static shortcuts, and `FLAG_SECURE` recents masking on Honor Win RT & Infinix Smart 9.
```
