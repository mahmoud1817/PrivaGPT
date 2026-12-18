# WO-05 — Core UI State Truthfulness, Arabic Flow Polish & Final Documentation Parity

## 1. Goal & Risk Summary
Align core user-facing UI states with the hardened privacy/memory boundaries from `WO-01`..`WO-04`: prevent `EngineController` from persisting Cloud mode before Cloud Disclosure consent, enforce `ModelFit.WONT_FIT` 3 GB OOM warnings in `ChatScreen` and `ModelStatusBar`, reflect `PrivacyFirewall.isBlocked()` (Local-only) accurately across `ModelStatusBar`, `ChatScreen`, and `FilesQaScreen`, route in-app `"المساعد العائم"` buttons through `MANUAL_ENTRY_COMPONENT` so they work when system shortcuts are paused, prevent `MagicPortalScreen` from indexing detected secrets into plaintext RAG, localize remaining English-only banners on core Arabic Chat/Engine flows, and synchronize `README.md`, `START-HERE-AR.md`, `docs/plan/PLAN.md`, `docs/plan/release-validation.md`, and `docs/work_orders/CHANGELOG_FINAL.md`.
**Primary Risk:** Over-reaching into frozen secondary screens or modifying verified Arabic trigger/label strings (`AGENTS.md` Rule 10). Touch ONLY the 8 code files and 5 documentation files listed below.

---

## 2. Exact Files to Modify
1. `app/src/main/java/com/privagpt/mobile/features/engine/EngineController.kt` (`L178–L241` — `setAiMode`, `acknowledgeCloudDisclosure`, `cancelCloudDisclosureAndStayLocal`)
2. `app/src/main/java/com/privagpt/mobile/ui/screens/ChatScreen.kt` (`L850–L862`, `L1190–L1225`, `L1500–L1535` — `chat_web` Local-only guard, image Send Local-only/mode guard, model sheet `ModelFit.WONT_FIT` OOM confirmation)
3. `app/src/main/java/com/privagpt/mobile/ui/screens/ModelStatusBar.kt` (`L55–L99` — Local-only cloud-blocked status label & `WONT_FIT` guard on `"حمّل"` / `"Load"`)
4. `app/src/main/java/com/privagpt/mobile/ui/screens/FilesQaScreen.kt` (`L310–L325`, `L440–L455`, `L928–L934` — Local-only warning & `ONLINE` Cloud Disclosure dialog wiring, API 35+ PDF MIME filter)
5. `app/src/main/java/com/privagpt/mobile/ui/screens/DashboardScreen.kt` (`L300–L312`, `L612–L855` — `"المساعد العائم"` `MANUAL_ENTRY_COMPONENT` + `runCatching` on `startActivity`)
6. `app/src/main/java/com/privagpt/mobile/ui/screens/FeatureLabScreen.kt` (`L260–L288` — `"المساعد العائم"` `MANUAL_ENTRY_COMPONENT` + accurate `"39 أداة متكاملة"` count)
7. `app/src/main/java/com/privagpt/mobile/features/superhub/SuperToolsHubScreen.kt` (`L114–L124` — `"المساعد العائم"` `MANUAL_ENTRY_COMPONENT` + `runCatching`)
8. `app/src/main/java/com/privagpt/mobile/features/magicportal/MagicPortalScreen.kt` (`L95–L118` — route detected secrets to `SuperToolId.ENCRYPTED_VAULT` instead of plaintext `ragStore.indexDocument`)
9. `README.md`
10. `START-HERE-AR.md`
11. `docs/plan/PLAN.md` & `docs/plan/release-validation.md`
12. `docs/work_orders/CHANGELOG_FINAL.md`

---

## 3. Do-Not-Touch Guardrails
- **Do NOT** rewrite or re-architect `ChatScreen.kt`, `AiEngineScreen.kt`, `DashboardScreen.kt`, `FilesQaScreen.kt`, or any of the 13 deferred secondary integration/utility screens (`DirectChatScreen`, `AutoReplyScreen`, `VoiceMemoScreen`, `ToolStudioScreen`, etc.).
- **Do NOT** alter any verified Arabic UI labels, navigation tab names (`"الرئيسية"`, `"الإعدادات"`), abstention phrases, or assistant trigger phrases (`AGENTS.md` Rule 10).
- **Do NOT** assemble or claim a newly signed owner-release APK as delivered device evidence; strictly separate **Source-fixed**, **JVM/Host-verified**, and **Device-pending** in `PLAN.md` and `release-validation.md` (`PLAN.md` Agent Protocol #3–4).

---

## 4. Surgical Specification per Fix

### Fix 5.1 — Defer Persisting Cloud Mode Until Cloud Disclosure Is Acknowledged (`P1-P1-8`)
- **Before (`EngineController.kt:L178–L232`):** `setAiMode(CLOUD_OPENAI)` writes `keyStore.activeAiMode = mode` *before* showing `CloudDisclosureRequest`. Dismissing the dialog or killing the app leaves Cloud mode persisted without user consent.
- **After:**
  1. In `setAiMode(mode)`: if `mode != PreferredAiMode.LOCAL_GGUF` and disclosure has not yet been acknowledged for the current normalized origin (`maybeTriggerCloudDisclosure(mode)` returns `true`), store `mode` inside `CloudDisclosureRequest(requestedMode = mode, ...)` **without** updating `keyStore.activeAiMode` or `_engineConfig.value.activeAiMode`.
  2. Only write `keyStore.activeAiMode = req.requestedMode` and update `_engineConfig` inside `acknowledgeCloudDisclosure()`.

### Fix 5.2 — Core Screen Local-Only Truthfulness & 3 GB `ModelFit.WONT_FIT` OOM Guards (`P5-P1-5`)
1. **`ModelStatusBar.kt` (`L55–L99`):**
   - Observe/read `val localOnly = PrivacyFirewall.isBlocked()` (via `PrivacyFirewall.enabled.collectAsState()`).
   - When `!localApplicable && localOnly`: set `healthy = false` and render `baseStatus = tr("الوضع المحلي فقط نشط • السحابة محجوبة", "Local-only active • Cloud blocked")` (instead of healthy `"السحابة مضبوطة"` / `"Cloud configured"`).
   - Compute `val selectedInfo = runtime.discoveredModels.firstOrNull { it.pathOrUri == path }` and `val wontFit = selectedInfo != null && CuratedModelCatalog.evaluateFit(selectedInfo.sizeMb, hardwareProfile) == ModelFit.WONT_FIT`. When `wontFit == true`, clicking `"حمّل"` / `"Load"` (`L92`) calls `onManage()` (opening Engine management with its oversized-load warning) rather than `vm.loadSelectedLocalModel()` directly.
2. **`ChatScreen.kt` (`L850–L862`, `L1190–L1225`, `L1500–L1535`):**
   - Observe `val localOnly by PrivacyFirewall.enabled.collectAsState()`.
   - `chat_web` chip (`L853–L858`): if `localOnly`, disable/block toggling `attachWeb = true` and show a snackbar/banner `tr("البحث عبر الإنترنت محجوب أثناء تفعيل الوضع المحلي فقط.", "Web search is blocked while Local-only mode is active.")`.
   - Image Send (`L1192`): require `selectedImage != null && cloudConfigured && !localOnly && engineConfig.activeAiMode != PreferredAiMode.LOCAL_GGUF` (and render a subtle helper line above the composer when an image is attached while `localOnly` or `LOCAL_GGUF` is active explaining that Vision upload requires Cloud/Hybrid mode with Local-only off).
   - Model picker bottom sheet (`L1508–L1514`): check `CuratedModelCatalog.evaluateFit(model.sizeMb, hardwareProfile) == ModelFit.WONT_FIT`. If `WONT_FIT`, show a bilingual confirmation `AlertDialog` warning of potential OOM crash on low-RAM devices (`tr("حجم النموذج يتجاوز الذاكرة المتاحة وقد يسبب إغلاق التطبيق. هل تريد التحميل رغم ذلك؟", "This model exceeds safe RAM headroom and may crash the app. Load anyway?")`) before calling `vm.loadSelectedLocalModel()`.
3. **`FilesQaScreen.kt` (`L310–L325`, `L440–L455`, `L928–L934`):**
   - Observe `val localOnly by PrivacyFirewall.enabled.collectAsState()`. When `state.mode == FilesQaMode.ONLINE && localOnly`, show an explicit warning card (`tr("الوضع المحلي فقط نشط؛ أوقفه من مركز الخصوصية أو اختر وضع عدم الاتصال/البحث.", "Local-only mode is active; disable it in Privacy Center or use Offline / Search mode.")`) and disable the Ask button.
   - Render a clean confirmation `AlertDialog` whenever `state.pendingOnlineDisclosureTarget != null` (wired to `FilesQaController`'s **WO-01** approval/cancel actions, displaying exact host + model before excerpts leave the device).
   - In `filesImportTypes()` (`L929–L934`): include `"application/pdf"` only when `Build.VERSION.SDK_INT >= 35` so Android 10–14 document pickers match the documented Android 15+ PDF gate.

### Fix 5.3 — Manual In-App Assistant Launch When System Shortcuts Are Paused & Smart Portal Secret Guard (`P5-P1-7`, `P5-P1-8`)
1. **`DashboardScreen.kt` (`L303–L309`, `L612–L855`), `FeatureLabScreen.kt` (`L263, L280–L285`), `SuperToolsHubScreen.kt` (`L116–L120`):**
   - Replace direct `Intent(ctx, AssistantPopupActivity::class.java)` launches on in-app `"المساعد العائم"` buttons with explicit manual entry:
     ```kotlin
     runCatching {
         ctx.startActivity(
             Intent().setComponent(ComponentName(ctx, ShortcutDispatcher.MANUAL_ENTRY_COMPONENT))
                 .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
         )
     }
     ```
     so tapping `"المساعد العائم"` inside PrivaGPT always opens even when external system shortcuts are paused.
   - Wrap the remaining system `Settings.*` `startActivity(...)` calls in `DashboardScreen.kt` (`L615, L624, L651, L718, L801, L826, L851`) in `runCatching`.
   - In `FeatureLabScreen.kt:L263`, update `"20 ميزة مستقلة"` to `"39 أداة متكاملة"`.
2. **`MagicPortalScreen.kt` (`L95–L118`, `P5-P1-7`):**
   - When `analysis` flags sensitive secrets (API keys, card numbers, OTPs), replace the plaintext `container.ragStore.indexDocument(...)` action with `SuperToolActivity.launch(ctx, SuperToolId.ENCRYPTED_VAULT)` (`tr("فتح خزنة الأسرار المشفّرة (AES-256)", "Open Encrypted Hardware Vault (AES-256)")`) so raw secrets are never written into unencrypted Room `rag_chunks`.

### Fix 5.4 — Core Arabic Flow Error Polish & Final Documentation Parity (`README.md`, `START-HERE-AR.md`, `PLAN.md`, `release-validation.md`, `CHANGELOG_FINAL.md`)
1. Wrap any remaining unlocalized core error strings emitted directly onto Arabic Chat / Engine screens from `ProviderAdapters.kt` (`L44, L140, L148, L170, L174`) in `AppLocale.pick(ar, en)` (preserving HTTP status codes like `"HTTP 401"` so `ChatErrorFormatter` classification remains unchanged).
2. Update **`README.md`**, **`START-HERE-AR.md`**, **`docs/plan/PLAN.md`**, and **`docs/plan/release-validation.md`** with exact code parity:
   - State clearly that bundled GGUF inference runs **CPU-only (`gpuLayers = 0`)** for cross-device stability.
   - State clearly that on-device PDF extraction & optional scanned-PDF OCR require **Android 15+ (`API 35`)** (noting explicitly that on Android 14 devices such as Infinix Smart 9, TXT/MD/CSV/JSON/DOCX work while PDF import is disabled).
   - Document Room schema **`v6`** (`unicode61` + normalized Arabic `searchContent` FTS4 index), 16 KiB `.so` alignment across both Preview and default Release packaging (`useLegacyPackaging = false`), and `SuperToolActivity` internal token boundary.
   - Clarify that In-App Call (`InAppCallActivity`) blocks completely when Local-only mode is ON, while WebRTC signaling/STUN/TURN connections operate inside the foreground WebView sandbox rather than OkHttp's per-request `PrivacyCenter` log, and note secondary utility screens deferred in `docs/work_orders/MASTER_PLAN.md`.
   - Record exact commands, test counts, Lint results, and separate **Source-fixed / Host-verified** vs. **Device-pending** acceptance rows on Honor Win RT, Poco X3 Pro, and Infinix Smart 9 (`AGENTS.md` Rules 7–10).
   - Finalize `docs/work_orders/CHANGELOG_FINAL.md` ensuring all 5 Work Order sections (`WO-01`..`WO-05`) are complete and internally consistent.

---

## 5. Required Regression Tests
1. **Add `app/src/test/java/com/privagpt/mobile/features/engine/EngineCloudConsentPolicyTest.kt`:**
   - `switchingToCloudModeDoesNotPersistActiveModeBeforeDisclosureAcknowledged()` — verifies `keyStore.activeAiMode` remains `LOCAL_GGUF` while `pendingCloudDisclosure != null` and updates only after `acknowledgeCloudDisclosure()`.
   - `cancellingCloudDisclosureKeepsLocalModePersisted()`
2. **Update `app/src/test/java/com/privagpt/mobile/features/magicportal/MagicPortalEngineTest.kt`:**
   - `detectedSecretActionNeverRoutesToPlaintextRagIndex()` — asserts secret classification maps exclusively to vault handoff action rather than `SAVE_TO_FILES` RAG indexing.
3. **Update `app/src/test/java/com/privagpt/mobile/features/chat/ChatSourceEncodingTest.kt` / host Python checks:**
   - Run all 4 host Python check scripts (`check_room_migrations.py`, `check_ranked_fts.py`, `check_chat_placeholder.py`, `check_source_encoding.py`) to confirm zero UTF-8 mojibake and 100% Arabic label preservation.

---

## 6. Verification Commands
Run the full final host verification gate in Windows PowerShell from `c:\Users\mahmoud\Desktop\study\AI\PrivaGPT`:
```powershell
.\gradlew.bat --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug :app:assembleRelease
python docs/plan/checks/check_room_migrations.py
python docs/plan/checks/check_ranked_fts.py
python docs/plan/checks/check_chat_placeholder.py
python docs/plan/checks/check_source_encoding.py
```

---

## 7. Changelog Entry Template
Append this exact 4-line block to `docs/work_orders/CHANGELOG_FINAL.md` upon completion:
```markdown
### WO-05 — Core UI State Truthfulness, Arabic Flow Polish & Final Documentation Parity
- **Fixed:** Deferred `EngineController` Cloud mode persistence until Cloud Disclosure acknowledgment, enforced `ModelFit.WONT_FIT` 3 GB OOM warnings in `ChatScreen` & `ModelStatusBar`, surfaced honest Local-only blocked states across `ModelStatusBar` / `ChatScreen` / `FilesQaScreen` (+ API 35 PDF picker filter & `ONLINE` disclosure dialog), routed in-app `"المساعد العائم"` buttons via `MANUAL_ENTRY_COMPONENT`, redirected `MagicPortalScreen` detected secrets from plaintext RAG to `ENCRYPTED_VAULT`, localized remaining core `ProviderAdapters` error banners, and synchronized `README.md`, `START-HERE-AR.md`, `PLAN.md`, and `release-validation.md`.
- **Tests:** Added `EngineCloudConsentPolicyTest`, updated `MagicPortalEngineTest`, and passed full Gradle (`testDebugUnitTest`, `compileDebugAndroidTestKotlin`, `lintDebug`, `assembleRelease`) + all 4 Python SQLite/encoding host checks.
- **Device-Pending:** Final physical acceptance matrix on Honor Win RT (Android 16), Poco X3 Pro, and Infinix Smart 9 (Android 14, 3 GB RAM): in-place upgrade `v5 → v6`, Honor Launcher shortcuts/widgets/RTL/200% font, Local-only traffic test, and two-network WebRTC call SAS verification.
```
