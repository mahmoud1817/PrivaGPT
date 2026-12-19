# Builds, release and demo verification

## Preview 1.0.8 — private ARM64 release, 11 Dec 2026

- APK `PrivaGPT-Preview-1.0.8-ARM64.apk`: **72296546 bytes**, SHA-256 `4bf6a3b5315b45d98c9ff4f4a5d65ec7e076513f932a5f9ffe3d36ebdf206398`. Same signer as 1.0.7: SHA-256 `bb3f9ba2b2047dce38800dbf22bf24f1e70aa94126a868c9e2267e3b7539a050`, v3 verified. Same Preview application ID and data identity; versionCode **9**, versionName **1.0.8**, minSdk 29 / targetSdk 36, ARM64 only, non-debuggable. Production package unchanged.
- Clean matching source ZIP and per-file SHA-256 manifest are separate Drive files. The ZIP hash is supplied separately to avoid embedding a self-referential hash. This source is the historical 1.0.7 archive plus the verified Astra overlay plus the 1.0.8 changes; the 1.0.7 archive remains unchanged.
- Fixes: Arabic bare-stem shortlist + graded final ranking; numeric-only OCR body lines and duplicate Arabic header folding; rolling Chat scan capped to 16 × 32 rows. No new permissions or cloud fallback. Historical source and results below apply only to their respective checkpoints.

### Verification on host

```sh
./gradlew --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
python docs/plan/checks/check_room_migrations.py
python docs/plan/checks/check_chat_placeholder.py
python docs/plan/checks/check_source_encoding.py
python docs/plan/checks/check_ranked_fts.py
cd server && npm ci --ignore-scripts && npm test
CHROMIUM=/path/to/chrome-headless-shell PLAYWRIGHT_MODULE=/path/to/playwright node voice-client.e2e.mjs
```

- JDK 17 / Wrapper 8.14.9: **430/430 JVM tests**, 127 suites, no errors/failures/skips; **Lint 0 errors / 128 warnings**. Release R8 and shrinking enabled. R8 Kotlin-metadata compatibility warning lines: 100. OCR pinned AAR gate passed; experimental NPU disabled.
- SQLite migration 1/2/3→4, retained rows, cascade and 8 conditional Chat cleanup cases passed. Source encoding guard passed. Scoped ranked FTS fixtures include a bare Arabic noun behind 100 earlier decoys and the previously tested 2,049th paragraph. Browser and Node: 7/7 signaling tests and Chromium 159 loopback WSS/two peers with fake audio/SAS; no real-device or TURN claim.
- Verified same signer and v3, ZIP CRCs, all 14 native entries ZIP/ELF 16 KiB alignment, exact voice and OCR notice asset bytes, and no recognized signing keys, model files or credential formats bundled.

### Still device-pending

Upgrade in place from 1.0.7/1.0.6 on Honor and verify existing chats/files; exercise local-only microphone/share paths, native GGUF/LiteRT/OpenAI-compatible JSON handling, OCR Arabic/English and numeric table layouts, and measure device speed. Verify experimental calls on two networks and TURN separately. Host results are not an installation/upgrade or device performance test.

## Source-only candidate follow-up, 12 Dec 2026

The exact-duplicate shortlist and excerpt-window changes are not in the signed APK above. The host command `python3 docs/plan/checks/check_ranked_fts.py` passed, including the identical-rank failure case and scoped provenance. Kotlin 2.3.21/JUnit passed 18 focused tests with compile-only platform stand-ins. A separate host bridge passed using results from the production FTS4 query, then the Kotlin reranker, excerpt selector and citation verifier. It did not execute the Android controller, Room-generated DAO or an AI provider. No Gradle Android build, Lint, install, or new APK is claimed for this overlay.

## Historical signed release

Post-release source changes are tracked in the [Astra follow-up](astra-followup.md); neither their host evidence nor their future device acceptance changes the fingerprint or results of the signed APK below.

## Preview 1.0.7 — private ARM64 release validation, 11 Dec 2026

### Exact artifact and source

- APK: `app-arm64-v8a-release.apk`, **72,247,394 bytes**; APK SHA-256 `dec17c7f8b3c67a9750900e621e138f9d4403907f5c4d48b12f9f3bdff86f76e`.
- `com.privagpt.mobile.preview`: versionCode **8**, versionName **1.0.7**, minSdk **29**, targetSdk **36**, ARM64 only, non-debuggable. Production package/version unchanged.
- Signer SHA-256 `bb3f9ba2b2047dce38800dbf22bf24f1e70aa94126a868c9e2267e3b7539a050` matches Preview 1.0.6; APK Signature Scheme **v3** verified. This allows a matching signed update, not proof that the Honor's actual data survived installation.
- Source archive: `PrivaGPT-Preview-1.0.7-clean-source.zip`; per-file checksums in its companion `Preview-1.0.7-source-files.sha256`. The exact ZIP digest is supplied alongside the ZIP, not embedded in the archive itself.
- Based on [integration-hardening.md](integration-hardening.md) (historical 423-test source round); the checks below were rerun on the **1.0.7** source. Smart Notes checks Local-only before any manual sharing intent, and Chat retains a visible abort status if its local-memory boundary changes before dispatch rather than leaving an empty reply. No new product feature or cloud fallback.

### Host gate

JDK 17 (Amazon Corretto 17.0.21.1), Gradle Wrapper **8.14.9**, Android SDK Platform 36, build-tools 35.0.0 for verification:

```sh
./gradlew --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
python docs/plan/checks/check_room_migrations.py
python docs/plan/checks/check_chat_placeholder.py
python docs/plan/checks/check_source_encoding.py
cd server && npm ci --ignore-scripts && npm test
CHROMIUM=/path/to/chrome-headless-shell PLAYWRIGHT_MODULE=/path/to/playwright node voice-client.e2e.mjs
```

- Android gate successful: **423/423 JVM tests (126 suites; 0 failures, errors, or skips); Lint 0 errors and 126 warnings**. Release R8 and resource shrinking enabled; Release Lint Vital succeeded. The runner logged that it packaged prebuilt native libraries without additional symbol stripping; this is distinct from R8. R8 emitted 100 Kotlin metadata compatibility warning lines (separate from Lint); runtime smoke is still required.
- **OCR enabled; experimental NPU disabled.** Pinned Tesseract4Android AAR SHA-256 `bce5d6413a1a5ae3d7240033fbbc851ba3217d0a08d9769400e17a077f42cb2a` passed the Gradle gate. The OCR APK contains `assets/ocr-third-party-notices.txt` with the exact upstream Tesseract4Android, Tesseract, Leptonica, IJG libjpeg and libpng notices; no traineddata. See [optional local PDF OCR](offline-pdf-ocr.md).
- ZIP integrity, `zipalign -c -P 16 -v 4` and ELF `PT_LOAD` checks passed for all **14** packaged ARM64 `.so` files. Each native entry is stored uncompressed, has a 16 KiB-aligned data offset and all its LOAD segments are aligned to at least 16 KiB. This follows the [Android page-size guide](https://developer.android.com/guide/practices/page-sizes); static alignment is not a runtime test.
  - Native entries: `libandroidx.graphics.path.so`, `libggml-base.so`, `libggml-cpu.so`, `libggml.so`, `libjpeg.so`, `libleptonica.so`, `liblitertlm_jni.so`, `libllama-common.so`, `libllama.so`, `libllama_jni.so`, `libomp.so`, `libpngx.so`, `libtesseract.so`, `libwhisper.so`.
- Call assets matched source bytes (SHA-256): 
  - `voice_call.html`: `a3084b8379d53df862425e2a45ec9c45d037c8903827ef7943e694d97494fb2a`
  - `voice_call.js`: `ee5aa2d22f561c2aababbb73a466b3d92077dc067749080e4577f718188fe348`
  - `voice_call.css`: `460ecaecd60375cd715ffa792ac65da40ed1d7d7371b7a4a4506ce04bb2beda2`
- APK entries and content scans found no bundled model files, common embedded credential formats, or private signing keys. Archive excludes build/cache folders, local SDK paths, node_modules, model weights and credentials (ordinary synthetic detector fixtures remain tests only).
- Room SQLite upgrades from v1, v2 and v3 to v4: schema parity, retention, foreign keys and cascade passed. KSP schema v4 SHA-256 `8200c79c0c9110b90ed156cc1e75e6ed7573cc9a46ce7b6b8655faa990ab2017`. Exact conditional chat cleanup passed 8 SQLite cases. Source guard passed strict UTF-8 (288 main/126 test text files).
- Node signaling **7/7**; two isolated Chromium peers passed fake audio over localhost WSS, locale, touch/font, mute/hangup, invite expiry and matching SAS. No production signaling deployment or physical Android run.

### Device-pending on Honor Win RT

- Clean install plus in-place upgrade from Preview 1.0.6 with retained data and unchanged tabs, shortcuts and IME.
- Local-only Smart Notes manual Share and platform microphone blocking; changing Chat memory settings mid-send must show the status and retain only the user message. Check actual privacy audit in the Android core process, overlay permission revocation and background/battery behavior.
- Real GGUF, LiteRT and on-device Arabic/English scanned PDF OCR with manually imported data, file-search citation/upgrade checks and hardware memory/runtime behavior.
- Calls with two physical phones on different networks, independent Safety Number and TURN. No claim of tested NPU.

## Historical source baseline and verified issues

- Android app `com.privagpt.mobile` v1.0.0 uses minSdk 29, compile/target 36, JVM 17, Gradle 8.14.9, AGP 8.13.2, Kotlin 2.3.21 and KSP 2.3.14. The version catalog pins Compose, Room, OkHttp, Llamatik, Shizuku and the Android security dependency. Debug/release split arm64-v8a and x86_64. Release is R8/resource-shrunk and unsigned. Models are separate.
- **Previously delivered APK:** private ARM64 **Preview 1.0.6**, package
  `com.privagpt.mobile.preview`, version code 7. Use its signing and hash
  record below. The artifacts already in Drive's generated build folders may
  be older: neither those files nor the historical source checks are the 1.0.7 artifact above.
- **Historical source verification:** use the phased-upgrade evidence below. It does not describe an installed update or the delivered APK.
- Room schema v4 explicitly migrates 1→2→3→4. Host SQLite parity/retention/cascade checks are not an Android Room upgrade rehearsal.
- The workspace is a standalone checkout with no Git metadata. Historical patch files cover 26 files (first review) and 11 (7 Dec polish). Their replay results apply to the recorded base snapshots.

## Final pre-1.0.7 source verification — 11 Dec 2026

At that checkpoint the latest delivered APK was **Preview 1.0.6 / versionCode 7**. No new APK, signature, upgrade, production call service, or publication was attempted in that round. The JDK 17 / Gradle 8.14.9 source gate passed: **407 tests** in the default configuration, **407 tests** with optional OCR, final Lint **0 errors / 123 warnings**. See [commands and checksums](pre107-verification.md).

## 11 Dec 2026 phased-upgrade acceptance

**Historical source-only round.** Preview 1.0.6 must not be used as evidence for these changes. Do not assemble/package a final deliverable, sign it, publish it or deploy calls without the owner's explicit release instruction. For a future authorized APK record a commit or exact source SHA manifest, versionCode, ABI, APK SHA-256, signer SHA-256, and matching test reports.

### Host verification
- JDK 17 and Gradle 8.14.3: Preview `:app:compileDebugKotlin` + `:app:testDebugUnitTest`, 384/384 in 117 classes. Standalone selects the Preview package; no physical device, APK assembly, signature check or acceleration claim.
- Preview `:app:lintDebug`: passed, 0 errors and 124 warnings. Explicit `includeSubdomains="false"` on all three loopback domains satisfies the lint rule without broadening their scope. XML SHA-256 `610bf02de49349265076b1ad1e90e8ad012d5e8ebcc69441648184d87c6810e5`.
- [53 Phase 6 changed sources and checksums](phase-6-source-sha256.txt); this is a change manifest, not a Git commit or full-repository fingerprint.
- Host SQLite matched Room schema 4 after migration from versions 1, 2 and 3, with preserved records and cascade checks. No failing fixture was skipped.
- Server: clean `npm ci --ignore-scripts`, seven Node tests and the Chromium WebRTC loopback/SAS test passed. No production deployment.

### Compatible follow-up (unreleased)

See [compatible follow-up](compatibility-followup.md) for a precise split between work implemented, host evidence and device acceptance. No signed build or publishing is implied.

### Physical-device acceptance — not yet run
Use the Honor Win RT as the main target and the Poco X3 Pro / Infinix Smart 9 for compatibility. Use synthetic text, contacts, files and peer identities.
1. Clean install and authorized signed upgrade over the delivered Preview. Confirm applicationId, signer, tab deep links and IME identity; verify retained chat, settings and Files records from the older version.
2. Toggle Local-only with cloud/web/model downloader active; retry after force-stop and from the separate process. Use controlled traffic observation, with Android background traffic distinguished from app traffic. Try a fresh request as well as canceling an in-flight one. No sending screen data on blocked or stale capture. Never assume a button or audit row proves zero bytes.
3. Import Arabic TXT/DOCX and a multipage text PDF on API 35+, including a blank page, same-named files, a scanned PDF, contradictory sources, a question without an answer, and cancel during ingestion. Verify Arabic full paragraphs, page/paragraph links, scoped results, no model requirement for text search and explicit unsupported behavior on older Android.
4. Revoke overlay, Accessibility and mic permissions mid-use; rotate, change font scale to 200%, and enable Battery Saver. Verify Circle bubble, TalkBack on microphone, selection, stops, local translation, IME, and no stale preview. Include Honor with Home access and background microphone tests.
5. Within a private call test lab, use two phones on different networks; check audio, mute, expiry, TURN, same session code via a separate trusted channel, and access revocation. Device networking, native accelerators and remote deployment remain unverified even if localhost tests pass.
6. Cold start and normal use on Infinix 3 GB without a model; optional small local model loaded alone. Compare responsiveness, memory pressure and eviction on Honor. NPU is opt-in and experimental; any fallback stays on CPU, never silently to cloud.

## Exact File Scope

- `README.md`
- `app/build.gradle.kts`
- `build.gradle.kts`
- `settings.gradle.kts`
- `gradle.properties`
- `gradle/libs.versions.toml`
- `gradle/wrapper/gradle-wrapper.properties`
- `gradlew.bat`
- `gradlew`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/privagpt/mobile/data/db/PrivaDatabase.kt`
- `app/build/test-results/testDebugUnitTest/` (generated JVM XML)
- `app/build/reports/lint-results-debug.txt`
- `app/build/reports/lint-results-debug.html`
- `app/build/outputs/apk/` (generated APKs)
- `docs/evidence/implementation.patch`
- `docs/evidence/2026-12-07-polish.patch`
- `docs/evidence/2026-12-07-sources-ar.png`
- `docs/evidence/2026-12-07-result-ar.png`
- `docs/evidence/chat-first-launch.png`
- `docs/evidence/chat-arabic.png`
- `docs/evidence/files-budget.png`
- `docs/evidence/appearance-ar.png`
- `docs/evidence/aurora-chat.png`

## Execution Checklist

- [x] Retain historical evidence and record current JVM versus older lint/APK scope.
- [ ] [Fast] After feature changes, run JDK 17 `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease`. Record counts, warnings, APK fingerprints and version. Install freshly built x86_64 debug on `Medium_Phone_API_36.1` and capture evidence in `docs/evidence/`.
- [ ] [Heavy] Run the emulator matrix for Home overlays, playback, four model-picker modes and saved Arabic app/task triggers. Include model-free scoped Files and stopped-reply recovery. Apply each section's device acceptance checks.
- [ ] [Heavy] Pin the demo phone, Android build, model filename/quantization/context, provider model ID and sample corpus. Run 20 cold/warm trials per chosen configuration for startup, extraction, first token and throughput. Log p50/p95, device and thermals. Set budgets from the baseline. Historical emulator observations were 5,564 ms cold start and 15 ms single-file search. Earlier <220 ms launch and <600 ms cloud-first-token goals are proposals.
- [ ] [Fast] Document Room deletion, export and third-party handoffs. Stage owner-signed release for distribution. Smoke-test the release APK and rehearse twice on the presentation phone, including one offline run. Verify repeatable installation, a Search hit, a scoped miss and a generated reply. Archive fingerprints, test counts, constraints, replay instructions, paper, diagrams, labeled evaluation and demo recordings.

## Handoff Notes

Start with a clean install and the Files scope/miss demo, then one provider reply and stop/retry. A second person should reproduce the demo from the recorded configuration. The 7 Dec continuation artifacts below were hash-checked during the documentation audit.

| APK under `app/build/outputs/apk/` | Bytes | SHA-256 |
| --- | ---: | --- |
| `debug/app-arm64-v8a-debug.apk` | 59291328 | `382d22e4eaacae1282d379268d4e8f7ae191dff41a1819603ec3b11c069e52ca` |
| `debug/app-x86_64-debug.apk` | 59796721 | `9a798d13170be496776c61c0c549b5e8290fe51c65d8e398d68c3eedb3abfe84` |
| `release/app-arm64-v8a-release-unsigned.apk` | 17947978 | `a4378ec5d3cfc6546ff48fed7a278a209e50f50436fd25c084428cbf0b53a5d0` |
| `release/app-x86_64-release-unsigned.apk` | 18330695 | `6a4b261a61fea362e7af4df07536f7ac709eb1b97499174305674facb96e4c58` |

## Stabilization preview identity

The normal package remains com.privagpt.mobile. The opt-in Gradle property privaStandalone=true sets com.privagpt.mobile.preview and the launcher label PrivaGPT Preview; the Preview installs side by side with the normal package, with separate data, model settings, and permissions. A later Preview with the same certificate and a higher version code can update an earlier Preview in place. Do not imply old data migration or install compatibility with a different certificate. Validate manifest and signature on the produced APK; a target-phone test is still required for overlay, microphone and Shizuku behavior.

### Preview QA record — 8 Dec 2026

- JDK 17 and Android SDK 36: `gradle -PprivaStandalone=true :app:testDebugUnitTest :app:assembleDebug` succeeded. 210 tests, 74 suites, zero failed/errored/skipped. This includes three new tests for the Telegram guard, Egyptian launch suffix, and split Qwen reasoning delimiters.
- ARM64 APK: 58,087,454 bytes, min API 29, target API 36, package com.privagpt.mobile.preview. ZIP integrity, zip alignment, and APK certificate verification passed.
- APK SHA-256: `a7820d27b9c5728b396b9831fddcaa385107d9d7eebfb275bd389db5940a4347`. Debug certificate SHA-256: `bb3f9ba2b2047dce38800dbf22bf24f1e70aa94126a868c9e2267e3b7539a050`.
- A fresh emulator could not boot in this environment because it required hardware virtualization. No Android install, camera/screen crop, provider, microphone, Shizuku, or overlay behavior has been verified on a device for this APK. The copy is meant for device acceptance, not production release.
- The same snapshot passed lintDebug: 0 errors and 141 warnings. Warnings remain for follow-up; lint does not replace device acceptance.

## Preview 1.0.1 acceptance checklist
- Check prior Preview upgrade without data wipe and verify version/cert; original package untouched.
- On Home draw around Files; match preview pixels exactly; test rotation and secure screen
  failure, then Google and Bing text queries and explicit AI image (no private screenshots).
- Enable voice overlay, press Home, relaunch using Quick Settings and pinned shortcut. Verify
  no background mic; test denied permission/retry and dark translation overlay.
- Attach harmless fixture image, verify displayed endpoint and no extra context. Test unsupported
  provider and cancellation; test simple Telegram launch vs Saved Messages share draft, plus
  literal Arabic WhatsApp recipient and no auto-send, without sending any real message.
- Import English/Japanese sample video and save SRT. Check ordering, Unicode, approximate
  timing, cancellation, offline no transfer. Verify live playback with both capturable and
  opt-out sources. Test cloud only with owner-configured keys and explicit permission.
- Assign two compatible GGUFs, alternate files/translation/chat while checking memory and
  selected model. Confirm missing/incompatible model does not silently use a cloud endpoint.

Additional checks: import a list of 500 aliases into one rule, reject ambiguous/duplicate
names, try common Gemini misspellings and a compound command with no app-only fallback.
Press/release/cancel the mic in Chat and the shortcut popup; pin the widget without a
screenshot. Schedule an app-open reminder, test notifications disabled and exact alarms
disabled independently, then verify reboot/recovery and notification tap. Verify no
automatic send, dial, phone-call recording, or permission bypass. For the conversation
interpreter verify a user-initiated foreground Arabic turn with Whisper and that Home
stops recording. A device test without a real call must not be reported as call capture.

### Verified Preview 1.0.1 build record — 8 Dec 2026
- `-PprivaStandalone=true :app:testDebugUnitTest :app:assembleDebug`: successful;
  237 tests across 80 suites, 0 failed, 0 errors, 0 skipped.
- ARM64 APK: 60,358,484 bytes, `com.privagpt.mobile.preview`, versionCode 2,
  versionName 1.0.1, minSdk 29, targetSdk 36. APK signature and zip alignment verified.
- APK SHA-256: `438c25769d7beb36d7c625326cc1debd7a10711fac25fcf922af0e54ea64d8aa`.
- Signing certificate SHA-256: `bb3f9ba2b2047dce38800dbf22bf24f1e70aa94126a868c9e2267e3b7539a050`.
  Matches the delivered Preview 1.0.0. Unrelated original package or differently
  signed APKs are not update targets. Keep the same Preview signing key private.
- Device smoke attempt: Android 34 software emulator became visible to ADB but did
  not complete system boot within the run (Android reported no input service).
  No install/upgrade, model inference, microphone, capture, or Honor alarm-delivery
  claim is based on that attempt. The package, version and signing identity support
  Preview update eligibility; exercise the listed runtime cases on the Honor separately.
- Model picker and interpreter: import an official Whisper .bin via document picker,
  then try both directions with Arabic/Chinese; confirm explicit raw text speech
  and optional automatic translation playback use the installed offline device voice.
- Final Android Lint: 0 errors, 150 warnings.

## Preview 1.0.2: device checks
- Upgrade Preview 1.0.1 in place. Test Arabic RTL and dark/light with larger font.
- Historical removed mode only: with App Bridge selected, use the system assistant to ask a general question:
  no external app or screen payload. Test explicit local screen text is single-use.
- Circle: select multiple labels including wrapped text and check extraction order.
  Google text search prefers the Google app if it handles the request. Verify visual
  sharing passes only the crop; when Lens is unavailable check the stated fallback.
- With microphone, overlays and accessibility off, open each feature and central
  Permissions screen. Test deny and grant and verify state on return.
- Search a file with more than 12 matching excerpts, check total and page navigation.
- In an active call, explicitly open the typed companion; check placement, copy,
  source/translated TTS and whether the device permits local playback. Do not
  infer that the other participant hears TTS.

### Verified build record
- Preview 1.0.2 ARM64, version code 3, package com.privagpt.mobile.preview,
  min API 29, target API 36. 58,743,441 bytes. ZIP alignment and signing validated.
- APK SHA-256: b28bc5f40fef2ad9046bd2373dab8991f6cf053b77e7d8d55e420feb43e58181.
- Signing certificate SHA-256 matches Preview 1.0.1:
  bb3f9ba2b2047dce38800dbf22bf24f1e70aa94126a868c9e2267e3b7539a050.
- JVM suite: 241 tests across 80 classes; zero failures, errors or skipped.
  Tests include explicit bridge opt-in, full Circle labels and >4 scoped text matches.
- Honor device behavior, Lens receipt, physical call audio routing, actual
  usability/latency and Android in-place installation were not device-tested.

## Preview 1.0.3: translation keyboard
- ARM64 Preview upgrade com.privagpt.mobile.preview, version code 4, version 1.0.3,
  59,553,161 bytes, signed by the same Preview key. SHA-256:
  0d066cdf352e359c2a520d3b1b1618455bc30fca4a26500d9c4fc8973648c99a.
- Build and Android lint passed; 244 JVM tests / 81 suites, zero failures/errors/skips.
- Checked packaged IME declaration is protected by android.permission.BIND_INPUT_METHOD.
  Real phone input, model quality and WhatsApp insertion remain device acceptance checks.
  See [translation keyboard](translation-keyboard.md).

## Preview 1.0.4: in-app call proof of concept
- ARM64 Preview version code 5, 1.0.4, 58,831,779 bytes, previous Preview signature,
  verified ZIP alignment and the matching packaged voice_call.html.
- APK SHA-256: f263330d2c320a2ac72d7ce052dc9897a2423bf92bb9b65bdc36f155c9b37628.
- Android JVM tests: 244 tests across 81 classes, zero failures/errors/skips. Backend:
  five Node tests. Desktop Chromium with two synthetic microphones exchanged
  actual inbound WebRTC RTP over local WSS-assisted setup, verified mute, hang-up
  and audio-track cleanup. No two-phone, real Internet NAT/TURN, actual speaker
  quality or hosted ingress test. This release includes the 1.0.3 keyboard.
- No signaling service was deployed. The APK expects a user-supplied trusted
  WSS endpoint. See [in-app calls](in-app-calls.md).
- Android lint: zero errors, 150 warnings, 1 hints.

## Preview 1.0.5 private release, 9 Dec 2026

- Owner authorized this APK after the feedback batch. Preview 1.0.5 (version code 6) updates Preview 1.0.4 (version code 5) with the same application ID `com.privagpt.mobile.preview` and the identical signing certificate. The separately named `com.privagpt.mobile` package is unchanged. See [Android's update rules](https://developer.android.com/google/play/app-updates).
- Release review also found the legacy screen assistant Quick Settings tile did not honor the global shortcut pause. Both assistant tile paths now honor it, and the internal screen portal is no longer externally launchable. Verified matching source revisions in the original Drive. No bundled credentials were found in checked text sources; the app's Android backup setting remains off.
- JDK 17 / Android SDK 36: `:app:testDebugUnitTest :app:assembleRelease` passed, including Release Lint Vital and R8/resource shrinking. 267 Android JVM tests across 88 suites passed with 0 failures/errors/skips. The WebRTC signaling server's isolated Node suite passed all five tests (join/leave, room cap, validation, rate limit, expiry); this is not a live call or hosted-service test.
- Non-debuggable ARM64 APK: 18,355,233 bytes, min API 29, target API 36. SHA-256 `4e7d64a36c1276f65a82c9b1dd139c958d67c53a5b62f6599a50fcad168b5fd7`. Same signer SHA-256 `bb3f9ba2b2047dce38800dbf22bf24f1e70aa94126a868c9e2267e3b7539a050`. Verified APK Signature Scheme v3, ZIP integrity and ZIP alignment, single intended ABI, 16 KiB ELF LOAD segment alignment across the packaged ARM64 native libraries, and byte-identical call HTML. Also inspected JavaScript syntax. This is a private Preview signed for continuity; not a Play Store upload.
- The signed x86_64 test variant uses the same package, version and signer and contains the same app and bundled HTML. SHA-256 `2a09eb4c82a835aa13af2c63084da0fd9a0be9f5d69096ceaa3ba5e6e0afd6ec`; do not distribute that variant to the Honor.
- Device acceptance still required on the physical Honor, especially microphone foreground startup/stop, overlay permissions, Google/Bing handoffs, screen crop, and alarm notification during locked-screen Power Saver. Keep Power Saver enabled for the first five-minute scheduled-open check; retest with Saver off only as a control if a failure is observed. The scheduled notification opens the target only on tap. No real external message or call was issued during release QA.

- The full `:app:lintRelease` pass did not complete under the cloud runtime constraints. The packaged Release passed its Lint Vital gate; do not interpret that as a claim of zero warnings or a fully completed lint report.
- The reduced-memory Android 14 x86_64 software emulator reported boot completion, but system services did not settle and the install/smoke harness did not complete. The earlier attempts also failed before app runtime; there is no observed Android install, preserved-history, model-inference, or phone smoke result for this release. Upgrade eligibility was checked on the signed artifacts by matching the two packages and certificates and confirming the higher version code. No factory reset or uninstall is required for a matching Preview install.

## Review follow-up — 10 Dec 2026
No APK or release was produced. Fresh server run: five signaling tests passed, with byte-matched source. Desktop SQLite matched the exported v3 schema after 1→3 and 2→3 migrations, including paragraph deletion cascade; this is not Room instrumentation. Android Gradle/lint could not start because the wrapper distribution was unavailable to Java in this environment. Require current Gradle/KSP and device smoke before any release; do not reuse the old Preview code 6 for distribution. Keep Qualcomm NPU experimental in Debug only until verified on the target Honor.

Focused Kotlin/JVM harness: 18 tests passed with real OkHttp and a loopback provider, substituting Android/native boundaries. The same scoped FTS SQL passed on stock SQLite with Arabic and English fixtures. Gradle/KSP and physical Android checks remain separate.

## Preview 1.0.6 — private update, 10 Dec 2026
- Built the synced project with Gradle 8.14.3, JDK 17 and Android SDK 36. `-PprivaStandalone=true :app:testDebugUnitTest :app:assembleRelease` succeeded, including Release R8 and Lint Vital. JVM: 298 tests, 94 suites, 0 failures/errors/skips.
- Preview identity stays `com.privagpt.mobile.preview`, now version code 7. Both signed APKs match the 1.0.5 Preview certificate; this is an in-place update candidate for that Preview, not the regular app. Test installation on the actual Honor is still pending; the software-only emulator did not finish booting in this review.
- Checked APK signatures, ZIP integrity/alignment and all 10 native ELF files per ABI for 16 KiB PT_LOAD alignment. Static checks do not replace Android runtime validation. Normal private Release leaves Qualcomm NPU disabled; no API key or model weights were bundled.
- Signed arm64-v8a SHA-256: `a494749a831d2d0f6797e9994775b311a51112b309f0e360a03a45312fa2428d`
- Signed x86_64 SHA-256: `efee75a7786a64d1587099b990d6f14f35ddc3a69ef2d1fde958a0493b6ad262`

## Codex audit follow-up — 11 Dec 2026 (source only)

- Continued the newly completed Codex review, not the earlier quota-cutoff turn.
  Implemented the five actionable findings visible in its chat summary: fresh Chat
  capture, retry retention, non-destructive credential-store failures, independently
  checked Files Q&A evidence, and per-package static shortcuts. The full Codex
  PDF/HTML was not available through the accessible chat and has not been reviewed.
- [x] Four static launcher shortcut intents share the variant-specific
  `shortcut_target_package` resource generated from the same package string as
  `applicationId`. Exact files: `app/build.gradle.kts`,
  `app/src/main/res/xml/shortcuts.xml`. Historical APKs and verification reports
  are not release candidates; use the hash and signing record above to identify
  the delivered 1.0.6. No new release, version bump, signature, or deployment.
- [x] Five local signaling tests passed. Independently repeated the exact Drive
  call-client harness with two isolated headless Chromium peers and synthetic
  microphones. Four local runs passed: bidirectional inbound audio packets,
  mute, hang-up, and track cleanup. Codex's environment timed out before audio;
  no call code changed, and the different outcome is not evidence of a fix.
  No hosted service, mobile microphone, or Internet NAT/TURN path was tested.
- [ ] Validate all four shortcuts on Android with both packages installed, then
  test an in-place Preview update with synthetic chat, selected document and model
  access across restart. Verify WebRTC audio in both directions on two phones on
  separate networks and record ICE/TURN results before calling it reliable.
- Current staged source: Preview `:app:testDebugUnitTest :app:processDebugResources`
  succeeded on JDK 17/SDK 36 with **304 JVM tests across 95 suites, zero failures,
  errors or skips**. Regular `:app:processDebugResources` succeeded separately.
  AAPT showed all four target references resolve to each linked manifest's own
  package in both builds. No physical launcher test or new APK was produced.

## مطابقة تقرير Codex الكامل
- سجل [البنود الـ٢٥](codex-audit-2026-12-11.md) يوضح ما تغير بعد Preview 1.0.6، والبنود الجزئية، والتحققات التي لا يمكن استنتاجها من السورس.
- عند بناء APK مأذون به: أدخل إصدار التطبيق ورقمه وحزمته وABI وبصمة السورس وبصمة APK وشهادة التوقيع، واربطها بسجل Lint واختبارات الوحدة والجهاز المطابقة. لا تستبدل دليل البناء القديم بمجرد تحديث السورس.
- قواعد Android للاستبعاد من النسخ والنقل مربوطة في بيان التطبيق؛ نجاح ربط المورد ليس اختبار نقل جهاز. جرّب تنظيفًا وترقية على Honor، واستخدم محادثة وملفًا ومفتاحًا وهميين في اختبار النقل.
- لا تستخدم `local.properties` أو كاش Gradle/Kotlin/npm أو مجلدات البناء في حزمة التسليم. تحقق من ملف التوزيع ببصمة Wrapper المثبتة.

### Phase 1 handoff
[Build, localization and widgets](phase-1-build-widgets.md) records the check of the clean source projection, Gradle verification and the remaining device matrix. No APK or App Bundle was assembled, signed, delivered or published in phase 1.

## Source-only changes after signed Preview 1.0.9

No new release artifact is authorized by this source round. See [the exact follow-up, checks, and Honor acceptance scope](assistant-screen-and-polish-ar.md). Do not assign earlier signed APK results to this revision.

متابعة المصدر: [إزالة جسر التطبيقات والإبقاء على فتح التطبيق فقط](remove-app-bridge-ar.md).

[متابعة كيبورد بريفا: مساحة الأزرار وفصل لغات الكتابة والترجمة](translation-keyboard-ux-ar.md).

## Source-only: chat document attachment and local microphone follow-up

See [chat documents](chat-document-attachment-ar.md) and [local microphone latency](mic-live-latency-ar.md).
JDK 17, Gradle 8.14.9, SDK 36: `-PprivaStandalone=true -PprivaOfflineOcr=true :app:testDebugUnitTest :app:assembleDebug` built Debug and passed 476 JVM tests across 141 suites (zero failures, errors or skips). This includes six chat document tests and seven additional mic policy tests. Host SQLite matched the Room 5 message columns after migration, preserving an Arabic row and its session relationship. No private preview or public APK was delivered. Native model, real provider, SAF/OCR behavior and microphone latency still require a matching Android build on hardware.

### 17 December 2026 · Manual model selection (source only)

[Source changes and device checklist](manual-model-selection-ar.md). All four focused model-policy JUnit tests passed; changed Kotlin parses without syntax errors. Full Android compile/test was blocked before configuration by dependency resolution for Android Gradle Plugin 8.13.2. No matching APK or device test.

### 17 December 2026 · App speech and Voice Assistant entry (source only)

See [shared device speech](app-wide-voice-ar.md) and [voice assistant entry](voice-assistant-entry-ar.md). Host JUnit: 15/15 focused tests (seven voice policy, four assistant entry, four retained manual Cloud model selection). Kotlin PSI: 19 changed/added Kotlin files parse. The shared speech adapter type-checks against Android SDK 36 with a localization stub. No physical device/audio audition, emulator session, or matching installed APK. No change to model inference or microphone recognition engines.

Integrated follow-up completed on JDK 17, Android SDK 36 and Gradle 8.14.9:
`-PprivaStandalone=true -PprivaOfflineOcr=true :app:testDebugUnitTest :app:compileDebugKotlin`.
Android Debug Kotlin/Java and resources compiled. All 488 JVM tests passed across 143 suites (zero failures, errors, or skips), including the new voice and assistant entry coverage and the previous manual-model change. This was a compile/test run, not APK assembly, Android installation, or a phone audio test.

### 17 December 2026 · Precise Circle Search selection and motion (source only)

[Selection and on-device checklist](circle-precise-selection-ar.md) and [motion](circle-selection-motion-ar.md). JDK 17 / SDK 36 / Gradle 8.14.9: `-PprivaStandalone=true -PprivaOfflineOcr=true :app:testDebugUnitTest :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin` succeeded. 496/496 JVM tests across 144 suites (no failures, errors or skips), including eight new cases for the live lasso and regression with the nearby icon and widget. The Android masked-bitmap test compiled but was not run. No APK built, no Honor installation/animation smoothness check and no external image receiver verification.

### 17 December 2026 · Private Preview 1.0.10

[تسليم أسترا وكاربون](dec17-assistant-handoff-ar.md). Integrated build command on JDK 17, Android SDK 36 and Gradle 8.14.9: `-PprivaStandalone=true -PprivaOfflineOcr=true :app:testDebugUnitTest :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin :app:assembleRelease`. Build and release-vital lint completed; R8 retained known Kotlin metadata warnings. 510/510 JVM tests across 147 suites, zero failures, errors or skips. Android tests compiled for media normalization, widget intents, Portal registration and earlier lasso masking; no tests ran on the cloud Android emulator, which did not reach a verified package manager under software acceleration. Ten synthetic audio fixtures decoded on the computer using FFmpeg; no speech accuracy claim.

Signed ARM64 review-only APK: `PrivaGPT-Preview-1.0.10-ARM64.apk`, `com.privagpt.mobile.preview`, versionCode 11, versionName 1.0.10, 72,415,554 bytes. Certificate SHA-256 `bb3f9ba2b2047dce38800dbf22bf24f1e70aa94126a868c9e2267e3b7539a050`, same as Preview 1.0.9. SHA-256 `91a6a7eb22c0c9d7ef56a04b44f5da3daaefee7a046acdc8f5f8fd0657f1e4b4`. Verified APK v3 signature, CRC, and 16 KiB ZIP/14 native ELF alignments. This supports an in-place upgrade from Preview 1.0.9; physical Honor installation and migration remain untested. No public release or NPU experiment. Use a higher preview versionCode and the established signer for subsequent previews.

### 17 December 2026 · Settings, first run, typography, and icons (source review only)

See [الإعدادات وأول تشغيل](settings-and-first-launch-ar.md), [العناوين والفقرات الكاملة](readable-headings-ar.md), and [أيقونات المزايا](feature-icons-ar.md). Verified on JDK 17, Android SDK 36, Gradle 8.14.9 with `-PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin`. Final offline rerun on the exact source succeeded in 46 seconds: 515 JVM tests in 148 suites, zero failures/errors/skips. Tests include first-run/upgrade gating, Settings routing and a long Arabic paragraph ending at its own boundary. Android instrumental test code compiled, but was not run. Node.js 24: all seven local signaling unit/integration tests in `server/index.test.mjs` passed (`npm ci --ignore-scripts`, `npm test`); not external WebRTC/device validation.

Source archive only. No APK was assembled or signed. The device acceptance lists (clean install, upgrade, RTL/large fonts, keyboard, theme preview, and widgets on Honor) remain open.

### 19 December 2026 · Final-Polish Source Hardening (`WO-01`..`WO-06b`, source-only — no signed APK)

See [MASTER_PLAN.md](../work_orders/MASTER_PLAN.md) and [CHANGELOG_FINAL.md](../work_orders/CHANGELOG_FINAL.md).

#### Source-fixed & Host-verified
- **Host Gradle command** (JDK 17, Android SDK 36, Gradle Wrapper 8.14.9):
  ```powershell
  .\gradlew.bat --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest :app:lintDebug
  ```
  Result: **569/569 JVM unit tests passed across 157 suites** (0 failures, 0 errors, 0 skips) and `:app:lintDebug` passed. Android instrumented test sources compiled (`compileDebugAndroidTestKotlin`), not executed on a physical device. (`:app:assembleRelease` R8 builds for Preview and default packages were verified in `WO-04`.)
- **Host Python checks (4/4 PASS):**
  - `python docs/plan/checks/check_source_encoding.py` — PASS (`app/src/main/java`: 323 files, `app/src/test`: 157 files; strict UTF-8, zero raw mojibake).
  - `python docs/plan/checks/check_room_migrations.py` — PASS (`1 → 6`, `2 → 6`, `3 → 6`, `4 → 6`, `5 → 6`: schema parity, vocalized Arabic FTS4 rebuild, retained rows, foreign keys and cascade).
  - `python docs/plan/checks/check_ranked_fts.py` — PASS (relevance before LIMIT, Arabic `unicode61` punctuation/tashkeel/hamza/bare-stem recall behind 100 decoys, duplicate dedup).
  - `python docs/plan/checks/check_chat_placeholder.py` — PASS (8 conditional DAO SQL cleanup cases).
- **Verified architectural parity:**
  - Bundled GGUF inference runs **CPU-only (`gpuLayers = 0`)** for cross-device stability.
  - On-device PDF extraction & optional scanned-PDF OCR require **Android 15+ (`API 35`)**; on Android 14 devices (e.g., Infinix Smart 9), TXT/MD/CSV/JSON/DOCX work while PDF import is disabled.
  - Room schema is **`v6`** (`unicode61` + normalized Arabic `searchContent` FTS4 index); `useLegacyPackaging = false` enforces 16 KiB `.so` alignment across both Preview and default Release packaging; `SuperToolActivity` / `ProcessTextActivity` exported surfaces enforce per-install internal auth tokens.
  - `InAppCallActivity` blocks completely when Local-only mode is ON; when allowed, WebRTC signaling/STUN/TURN run inside the foreground WebView sandbox rather than OkHttp's per-request `PrivacyCenter` log. Secondary utility screens are deferred per `docs/work_orders/MASTER_PLAN.md`.
  - Core UI guards (`WO-05`): `EngineController` defers persisting Cloud/Hybrid mode until Cloud Disclosure acknowledgment; `ModelStatusBar` / `ChatScreen` / `FilesQaScreen` reflect `PrivacyFirewall` Local-only state honestly and enforce 3 GB `ModelFit.WONT_FIT` warnings; in-app `"المساعد العائم"` buttons route through `MANUAL_ENTRY_COMPONENT`; `MagicPortalScreen` routes detected secrets to `ENCRYPTED_VAULT` instead of plaintext RAG.

#### Device-pending acceptance matrix (NOT satisfied by host/JVM checks)
- **Honor Win RT (Android 16):** in-place Room `v5 → v6` upgrade retention, Android Keystore lock/unlock & `FLAG_SECURE` recents masking, Shizuku `PROJECT_MEDIA` auto-grant & `uiautomator dump` cleanup, Honor Launcher static shortcuts/widgets/RTL/200% font, MediaProjection red-indicator dismissal after one-shot Screen Translate, and Local-only traffic check.
- **Poco X3 Pro:** startup without resident models, unload/cancel behavior, and two-network WebRTC call SAS verification (paired with Honor).
- **Infinix Smart 9 (Android 14, 3 GB RAM):** `TRIM_MEMORY_BACKGROUND` local-model eviction, `ModelFit.WONT_FIT` warning flow, and Android 14 document picker filtering (TXT/MD/CSV/JSON/DOCX enabled, PDF disabled).
