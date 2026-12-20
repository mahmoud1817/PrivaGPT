# PrivaGPT

PrivaGPT is an Android graduation project for a bilingual Arabic and English assistant. It supports on-device chat, questions about imported documents, and user-initiated screen assistance. Users can configure a cloud provider or restrict the app to local processing.

Local inference requires a compatible model and enough device memory. Model weights and cloud credentials are supplied separately. Text extraction from PDFs requires Android 15 or later.

## Requirements

- Android Studio or Android SDK command-line tools, SDK Platform 36 and JDK 17
- Android 10 or later on arm64-v8a or x86_64
- Internet access for the initial dependency download
- Node.js 22 or later for the optional [call signaling server](server/README.md)

## Build and test

Set the Android SDK path in local.properties or ANDROID_HOME. Run these commands from the repository root on Windows. On macOS or Linux, replace .\gradlew.bat with ./gradlew.

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease
```

APKs are written under app/build/outputs/apk/ by build type and ABI. Sign release builds locally with the intended signing key.

For the separate Preview app with offline OCR, use the following commands. Import compatible Tesseract language data on the device. Keep the [OCR notices](app/src/ocr-enabled/assets/ocr-third-party-notices.txt) with the distribution.

```powershell
.\gradlew.bat -PprivaStandalone=true -PprivaOfflineOcr=true :app:testDebugUnitTest
.\gradlew.bat -PprivaStandalone=true -PprivaOfflineOcr=true :app:assembleRelease
```

## Libraries and technologies

| Technology | Role |
| --- | --- |
| Kotlin, Android SDK | Application logic and device integration |
| Jetpack Compose, Material 3, Navigation Compose | Screens, controls and navigation |
| AndroidX Lifecycle, ViewModel | Lifecycle and UI state management |
| Kotlin Coroutines, Flow | Background work and streaming updates |
| Kotlin Serialization | JSON encoding and decoding |
| Room, SQLite FTS4, KSP | Local storage, text search and database code generation |
| AndroidX DocumentFile | Access to user-selected documents |
| AndroidX Security Crypto, Android Keystore | Local credential protection |
| Llamatik, LiteRT-LM | On-device model inference |
| Tesseract4Android | Optional offline text recognition |
| OkHttp | HTTP requests and streamed responses |
| Shizuku, AIDL | Optional system integration and interprocess communication |
| WebView, WebRTC | In-app peer audio calls |
| Node.js, ws | WebSocket call signaling |
| Gradle, Android Gradle Plugin, R8 | Build, packaging and release optimization |
| JUnit, kotlinx-coroutines-test | JVM unit tests and asynchronous test execution |
