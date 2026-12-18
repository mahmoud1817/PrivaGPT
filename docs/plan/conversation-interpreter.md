# Conversation interpreter

The foreground conversation screen and the legacy text-only floating overlay are separate from a phone-call recording or translation tool. Neither captures a cellular or VoIP call stream, uses the speakerphone as a workaround, or tries to inject audio into a call. Android may make the microphone unavailable during a call; when Android reports a call/communication mode, the foreground tool refuses to start a recording and leaves text translation available.

## Foreground path

1. Select the two languages; Arabic is the default if no language is saved.
2. Tap the microphone for your turn or for the other person standing nearby, speak, then stop. This records at most 20 seconds of ordinary foreground microphone input, stops if the screen is left, and converts it to text. The selected speaker language is sent as a transcription hint (Arabic is `ar`). A multilingual Whisper model is required for local Arabic. Android device speech services are not called as a fallback.
3. Review the draft and pick the corresponding translation direction. The local phrasebook is checked first. Free-form text uses the Translation model role and is not sent to cloud unless API mode is explicitly selected in this screen. API sends the chosen speech segment and translation request to the configured provider.
4. Press Speak to play a translation through an installed non-network Android TTS voice. Playback is not injected into a call. Missing voices and failed translation are not shown as success. Conversation history is in memory until explicitly copied or saved.

The legacy floating service remains as a text-only path for existing shortcuts. It does not open a microphone. Its phrase buttons prepare text for manual playback or reading, not automatic call replies. Free-form translation uses local mode.

## Verification

Device test on the Honor: try Egyptian Arabic → English and English → Arabic with a multilingual local Whisper model while offline; verify review-before-translation and explicit TTS. Repeat with denied mic permission, Home during recording, and an active call. Verify float + mute/privacy indicator while launched from old shortcuts. Android/cellular/VoIP call audio is outside the supported surface; never claim it passed an audio capture test.

For typed output, **Speak text as-is** uses the selected "my language" voice without
a translation/model request. **Speak translation automatically** is opt-in for either
translation direction. Playback uses Android's ordinary offline TTS/audio output,
not call audio injection. Chinese is available in the language catalog, but both
translation accuracy and installed offline voice availability need device testing.

## Using it during a call

The conversation screen explicitly opens **Call Companion (typing)** without a microphone permission prompt. The companion uses a movable overlay where Android and the other app allow overlays. During an active call, type what you heard or a reply, then pick either translation direction. The result is displayed first; optional **Speak on device**, or **Speak text as-is** before translation, is separate, uses an installed offline TTS voice, and follows the device's current output route. It is not sent into the call and may not be audible during a call. Closing the overlay discards any unsaved text. No automatic call checks, routing changes, focus requests, capture or injection are performed by the companion service. See [Android input sharing rules](https://developer.android.com/media/platform/sharing-audio-input#voice-call-ordinary-app).

### Carrier calls and ADB
Selecting a default dialer can give an app system call UI/control via InCallService,
but does not give it PCM for the carrier call. Android reserves the voice uplink/downlink
capture permission CAPTURE_AUDIO_OUTPUT for system/privileged components. A standard
ADB runtime permission grant or Shizuku session does not make PrivaGPT a privileged
audio component. A separate VoIP app can process its own audio streams with consent,
not a carrier call or another app's calls. Keep the typed companion independent of
any call-media access.

## أصوات المترجم (تعديل مصدر)

«صوت النطق» يتيح اختيار صوت مثبت دون اتصال لكل لغة، مع عيّنة عربية أو إنجليزية (ولسائر اللغات من أحدث ترجمة متاحة). يُحفظ الاختيار لكل لغة ويُستخدم للنطق اليدوي والتلقائي، وكذلك في بقية التطبيق. انظر [صوت التطبيق الموحد](app-wide-voice-ar.md). يعطي التطبيق أولوية لصوت رجالي إذا وصفه المحرك بذلك صراحةً؛ عندما لا يحدد المحرك نوع الصوت، استمع إلى العينة بدل الاعتماد على التخمين. لا يُستخدم صوت شبكي بدل حزمة محلية مفقودة. تحقق من جودة الصوت الفعلية على Honor، والنطق اليدوي والتلقائي بعد إعادة فتح الشاشة.
