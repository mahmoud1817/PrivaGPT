# Live Subtitles

## Current State & Verified Issues

- `LiveSubtitleService` supports demo, mic and consented Media Audio. Mic uses continuous `InAppSpeechController` first. Media without a configured Whisper path or API key also enters the recognizer. The recognizer can repeatedly restart. The reported playback interruptions and the actual audio-focus owner require device evidence.
- PCM already uses 16 kHz mono `AudioRecord` with playback capture or microphone, `EnergyVad`, 420 ms minimum pause flush, 1.05 s max window and a conflated queue. Accepted PCM captions await translation before publishing either line. Final recognizer/PCM paths can call the orchestrator, whose optional translation fallback has a 6 s timeout. Partial recognizer translation already uses a null fallback.
- Fast translation tries an offline dictionary, then network translation as needed. The cloud STT path can perform combined transcription/translation in eligible modes. Call Interpreter is a separate speakerphone/turn-taking flow.

## Exact File Scope

- `app/src/main/java/com/privagpt/mobile/features/livesub/LiveSubtitleService.kt`
- `app/src/main/java/com/privagpt/mobile/features/livesub/LiveSubtitleStudioSheet.kt`
- `app/src/main/java/com/privagpt/mobile/features/livesub/LiveSubtitleEngine.kt`
- `app/src/main/java/com/privagpt/mobile/features/livesub/WavAudioUtil.kt`
- `app/src/main/java/com/privagpt/mobile/features/livesub/MediaProjectionConsentActivity.kt`
- `app/src/main/java/com/privagpt/mobile/ai/speech/InAppSpeechController.kt`
- `app/src/main/java/com/privagpt/mobile/ai/speech/SpeechToTextEngine.kt`
- `app/src/main/java/com/privagpt/mobile/ai/translation/FastTranslationRouter.kt`
- `app/src/main/java/com/privagpt/mobile/ai/cloud/OpenAiCompatibleClient.kt`
- `app/src/main/java/com/privagpt/mobile/features/calltranslate/CallInterpreterService.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/test/java/com/privagpt/mobile/features/livesub/LiveSubtitleEngineTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/translation/FastTranslationCodecTest.kt`

## Execution Checklist

- [x] PCM and VAD infrastructure, demo mode and foreground/consent entry points exist.
- [ ] [Heavy] Prefer passive PCM for Media Audio and microphone. Show a localized setup state when neither usable Whisper nor cloud STT is configured. Exercise missing/invalid configuration, unsupported or silent playback capture, denied consent and stop.
- [ ] [Heavy] Tune VAD in the proposed ~500–1750 ms range with a non-blocking four-segment queue and `DROP_OLDEST`. Check omitted chunks and ordering under load.
- [ ] [Heavy] Publish accepted STT text immediately, then translate asynchronously via `translateFast(..., fallbackOrchestrator = null)`. Handle staleness after newer captions, pause or stop and preserve the session transcript. Keep the combined cloud API off the critical path when it delays the original caption.
- [ ] [Heavy] Measure audio-to-transcript and audio-to-translation separately during continuous video. Check playback and audio focus via `adb shell dumpsys audio` on the emulator and phone, with mic/media and offline/cloud cases. Acceptance is uninterrupted supported playback with responsive captions.

## Handoff Notes

Start at `startCapturePipeline` and its PCM worker. Keep the 140 ms GTX estimate as an old hypothesis. Record observed latency and whether the player permits capture. The overlays section owns position and restart behavior.

## Preview 1.0.1: explicit live and import modes
Live media capture uses Android's approved playback capture, never silently switches to
mic or cloud. Apps may block it (including protected media and other profiles). On silence,
verify source capture rights or use **Import media** for a file the user can select.
File mode decodes the first supported audio track via Android's MediaExtractor/MediaCodec,
runs approximate timestamped chunks, and exports Unicode SRT without burning into video.
Source options include English, Japanese, Arabic and Auto. For offline, install compatible
multilingual Whisper, then optionally use the Translation GGUF (Whisper released before
the separate file translation pass). API mode is opt-in and depends on the configured
provider accepting audio transcription. Failed translation preserves source text visibly.
File limit is one hour and the job belongs to the foreground studio; this is not true
word-level alignment or a guarantee of real-time throughput on every phone/model.

## Staged: models directly in subtitle setup
The studio has a persistent model card above the actions. Local setup separates speech
(Whisper .bin) from optional text translation (GGUF), with explicit in-place pickers,
document import, and official suggested download pages. Adding a translation file
assigns only the Translation role, never replaces the Chat default. Choosing “transcribe
only” requires no translation model. A selected but unloaded model retains its choice and
loads on demand; the card can preload each relevant model and show its actual memory state.
The API route links to System's cloud settings, without storing a default key or switching
to the cloud automatically. Model/setup readiness is not a guarantee of provider support,
RAM capacity, or transcription accuracy. Run the Honor acceptance checklist: no model,
only speech, both local roles, offload/reload, unreadable file, and explicit online setup.
