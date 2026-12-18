# PrivaGPT Keyboard: direct input and private translation

## Daily keyboard
Enable and select **PrivaGPT Keyboard** in Android through **Dashboard/System → PrivaGPT keyboard**.
The Android IME identity is unchanged, so existing enablement can carry over.
Typing is direct by default: ordinary taps commit into the current Android editor, not a PrivaGPT buffer.
Arabic/English toggle, alternate Arabic letters and diacritics, one-shot English Shift and Caps Lock,
two symbol pages, a compact basic emoji page, repeat Backspace, and editor-aware Search/Next/Done/Send/New line are provided.
The language key long press or toolbar picker switches to another installed system keyboard.
Number, PIN, phone, date/time, email, and URL editors keep direct typing with applicable keypad or shortcut.
The keyboard does not depend on an AI model for ordinary typing.

## Explicit translation
Tap **Translate** to open an in-memory draft. Type in that panel, choose the destination, translate,
review the result, and tap **Insert**. Insert never triggers the host's Send action. The regular Android
editor action remains available only when the user explicitly taps the keyboard's action key in direct mode.
Typing mode comes back after insertion or closing translation. The target and keyboard layout preferences are stored,
not the text. The private draft and results are cleared on editor or cursor change, keyboard dismissal, or mode exit.
Draft revisions plus live input-connection identity protect against late asynchronous results.
No translation panel in password/PIN, URI/email-address, non-text, or NO_PERSONALIZED_LEARNING fields.
No host/clipboard text reads, predictive learning, cloud fallback, or keystroke logging.
Translation uses the existing on-device GGUF translation role; ordinary typing works offline with no configured model.

## QA and remaining scope
- JVM regression coverage: editor classes; privacy policy; custom/no-enter action; number/PIN, phone and URL;
  complete Arabic/English alphabets; punctuation; existing asynchronous draft invalidation rules.
- Device acceptance is still required: native text editor, Chrome search and URL bars, WhatsApp and Telegram drafts,
  PIN/password (use synthetic data), RTL, landscape and larger font, switch keyboard, focus changes and long-delete.
- Airplane mode test with and without a configured translation model, including moving the cursor while translating.
- This is not claimed to have Gboard parity. No gesture typing, autocorrection, voice input, or full emoji search.
- Do not issue a final version without Mahmoud's explicit approval; source/internal validation only.

[متابعة كيبورد بريفا: مساحة الأزرار وفصل لغات الكتابة والترجمة](translation-keyboard-ux-ar.md).
