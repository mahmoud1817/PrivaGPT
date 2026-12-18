# Chat startup, model setup and saved conversations

Staged change. Keep Preview 1.0.4 as the latest APK until Mahmoud explicitly approves a release.

- Clean installs ship with no API credential and no selected cloud model ID. Provider shortcuts set the endpoint and restore any model ID already saved for that origin; for first use, enter the model ID manually. Credentials supplied in settings stay in the origin-bound encrypted device storage; no key from a conversation, developer account or local file belongs in source, assets, APK or repository. Cloud settings use an empty input to add/replace and show only whether a credential is present. A blank edit keeps the saved key for that exact origin; **Clear key** is explicit. A newly typed key is not restored in the UI after save or test.
- Chat shows a neutral unconfigured badge and corrective action. Missing local model, or missing cloud setup disables ordinary text generation for the active mode. Hybrid is available with either route. Recognizable local commands can still use the deterministic route without an AI model; an unconfigured request never reaches model inference. The existing native GGUF guard remains authoritative for unreadable or incompatible models.
- On cold startup, Chat starts blank and does not create an empty database row. The **+** button does the same without deleting history. Non-empty text transcripts are saved on the device in the existing Room database and accessible from the **Conversations** side drawer. No schema migration, cloud sync, or automatic selection of the most recent chat. Deleting the selected conversation returns to blank.
- **Conversation context** is a per-active-conversation, in-memory choice: off for a fresh chat, on when explicitly reopening history, changeable in Chat. Up to eight recent nonblank text turns from that one conversation are selected (local runner further caps to four turns, 320 characters per turn). Chat resets the native session before every inference; opt-in recall uses recent saved text, not cross-chat KV cache. Cloud and Hybrid can transmit that recent text to the configured provider. Image and launch-only requests do not include saved chat history. Existing global context preference applies to the standalone assistant/agent, not the Chat toggle.
- Device acceptance: launch clean and with an upgraded history database; check the setup CTA under each route; verify stored keys do not appear in the field; open history explicitly, toggle context, confirm fresh start and delete return blank; choose between two topics and re-open each; check that local context reset does not remove opted-in text. Ship only after authorization. Do not use real API keys in fixtures, transcripts or release notes.

### LiteRT-LM text import

The compact Chat picker imports GGUF or CPU-compatible LiteRT-LM model files.
Import does not replace an existing Chat selection. Whisper remains in its own
speech section. Local images are not enabled for this phase; a local model
load or generation error must not silently reroute to a remote provider.
