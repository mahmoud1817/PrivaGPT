# PrivaGPT for Android

[ابدأ هنا لمراجعة السورس](START-HERE-AR.md) · [متابعة مصدر العرض: المساعد العائم وتفريغ النماذج والفصحى](docs/plan/assistant-screen-and-polish-ar.md) · [إزالة جسر التطبيقات](docs/plan/remove-app-bridge-ar.md).

PrivaGPT is a local-first Kotlin and Jetpack Compose graduation project: Android assistant tools, AI chat, and scoped search and Q&A over files. Files Text Search does not need a model or API key.

**Latest signed private APK (not included):** ARM64 **Preview 1.0.10**, `com.privagpt.mobile.preview`, versionCode 11. This archive is a newer source-only revision. It is not a signed build or approval to create or distribute one. See [source and signed-build validation](docs/plan/release-validation.md) for the distinction.

## Verify the source

Use JDK 17, Android SDK Platform 36, and the checked-in Gradle wrapper. The source supports Android 10+ (API 29); PDF extraction and the optional scanned PDF OCR require Android 15+. Direct text-PDF extraction does not require enabling OCR.

```powershell
.\gradlew.bat -PprivaStandalone=true :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug
```

Use `./gradlew` on macOS or Linux. Set the SDK path and JDK locally. Initial dependency resolution needs network access. The Wrapper targets Gradle 8.14.9 with the official ZIP SHA-256 pinned in `gradle/wrapper/gradle-wrapper.properties`; the prior compatible round used 8.14.3. The host and device checks and test counts for the current round belong in [validation](docs/plan/release-validation.md), not in claims about the distributed APK.

| Opt-in | Purpose |
| --- | --- |
| `-PprivaStandalone=true` | Selects the Preview package; omit for `com.privagpt.mobile`. Their app data and installation identities are separate. |
| `-PprivaOfflineOcr=true` | Compiles the optional on-device scanned PDF OCR path and checks its pinned AAR digest. Separate Arabic/English data are imported locally; model weights are not part of source or the default build or the private Preview APKs. |
| `-PprivaQualcommNpuJniDir=…` | Debug-only experimental Qualcomm path with matching external runtime and model assets. Keep this off for normal builds. An unavailable NPU does not trigger cloud replay. |

Do not add API keys, signing files, model weights, generated outputs, `.gradle/`, `.kotlin/`, `node_modules/`, or `local.properties` to the source archive.

## Try it

1. **Files → Text Search:** use the synthetic sample notes or import a document; select the relevant file under **Answer sources**. Use Offline AI or Online AI only if you want a generated answer. References can still appear when the answer abstains.
2. **Settings → Models & connection:** choose GGUF or compatible LiteRT-LM for text inference, Whisper for local speech, or configure an explicit provider. A model can be selected without being resident. The benchmark lab times user-started local runs and exports JSON/CSV; memory maxima are sampled and retrieval results use a fixture, not personal files.
3. **Settings → Privacy center:** review app-level local/network attempt metadata and enable Local-only. The switch covers implemented in-app paths, not all Android or other app traffic. Plain HTTP to LAN hosts is blocked; only literal loopback hosts are exempt, so LAN endpoints need HTTPS. Screen content is explicit, current, and scoped; denied or failed capture is not a reason to reuse stale content.
4. **Chat:** Local stays on-device, Cloud uses the configured endpoint, Hybrid applies privacy-aware routing. An explicit OS launch does not transfer the prompt. Recent context and rolling context are controlled separately. **Personal Memory Vault integration is opt-in**, not automatic transcript harvesting. Any new use of saved facts is limited to the explicitly enabled local plain-chat route.
5. **Assistant → In-app voice call:** experimental 1:1 proof of concept, trusted WSS signaling and independent comparison of both callers' DTLS Safety Number. No production service is configured by default. Physical two-network and TURN tests remain open.

Read the [compatible follow-up](docs/plan/compatibility-followup.md) for details. Host compilation, JVM/SQLite/browser checks, physical-device acceptance and a signed release are four different kinds of evidence.

[متابعة تنقيح المحادثة وإعدادات العرض](docs/plan/graduation-chat-polish-ar.md).

Model setup is manual: import a compatible local file or provide a verified download URL, or enter the provider’s model ID in Cloud settings. See [manual model selection](docs/plan/manual-model-selection-ar.md).
