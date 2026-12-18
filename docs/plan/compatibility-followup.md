# Compatible follow-up after Phase 7

Keep PrivaGPT local-first. This work does not change application IDs, publish any artifact, enable cloud fallback on local failures, or deploy services.

## Hybrid decision badge
- Show a short Arabic/English reason on the corresponding reply. The reason is metadata, not an extra copy of the prompt, address, credential, or filename. Only the most recent matching badge is kept in UI memory.
- A recognized private input, attached screen or RAG excerpts, or available tool definitions prevent implicit cloud routing. Local-only mode now overrides the Hybrid preference before provider dispatch. Cloud-required retry fails closed if local-only is on. An explicit image handoff remains separate.
- The label reports provider selection, not successful delivery. The privacy classifier is intentionally conservative where it has proof, not a guarantee that every secret format can be recognized.
- Focused/host verification and device evidence are recorded separately.

## Local rolling context
- Opt-in for the currently open chat, off initially. Clears on changing chats or turning context off. Uses an extractive digest, not a second language-model call or a new memory store.
- Explicit on-device plain text only. Bounded history: keep the existing eight recent turns and add at most eight short excerpts from up to 64 older turns. No image, screen, Files, web or action request gets the digest. Exclude previously attached screen/Files/image material from the older excerpts. No Hybrid handoff, no implicit long-term personal notes.
- Retry recomputes the same request history and refuses to replay if the history fingerprint changes.

## Benchmarks
- User-triggered app-runtime cold load with an explicitly unloaded model, same-model warm streaming, and maximum of sampled app-process PSS/RSS (not actual peak). The cold trial does not flush operating system caches or change the selected model.
- Time text search and retrieval independently against a throwaway 48-document synthetic corpus and three fixed queries. This is retrieval latency, not end-to-end RAG generation. No user files or external providers are used.
- Compare runs across runtimes with exported JSON/CSV. Android device timing, SAF and memory accuracy remain to be checked independently.

## Optional scanned PDF OCR
See [setup, model digests, limits and evidence](offline-pdf-ocr.md). OCR is disabled in the default build. In the opt-in build, Android 15+ can extract Arabic and English from scanned pages locally with manually imported pinned models. A blocked or failed OCR never routes the document to cloud. Empty scans provide a clear error rather than a fabricated citation.

## What still requires the device
- Confirm the Hybrid badge follows the exact reply and the local history opt-in resets when expected. Check Arabic direction and TalkBack.
- Test OCR's cancellation between pages, distorted and low-contrast scans, Arabic/English mixed layout, and local SAF imports on Honor. Check that citations point to the correct indexed page. Exact raster page preview, native latency/peak and packaging are not proven by host tests.
- Compare actual cold and warm samples across GGUF/LiteRT and validate the memory sampling interval and SAF exports. Do not report a sampled maximum as the true process peak.
- Keep the [physical release matrix](release-validation.md#physical-device-acceptance--not-yet-run), optional OCR dependency notices, and final signature checks separate from source acceptance.

## Evidence
- [SHA-256 list of the 36 changed source/build files](compatibility-followup-sha256.txt).
- Real host OCR over an image-only synthetic PDF with pinned Arabic/English weights passed the body-line checks; the title was missed.
- Host SQLite retention/cascade passed from schemas 1, 2 and 3; schema 4 remained byte-identical. Seven locked Node signaling tests and the two-peer Chromium WSS/SAS loopback passed on the current restored server assets. These are not production calls.
- Gradle 8.14.3 / JDK 17 / SDK 36: both default and OCR-enabled Preview compiled and passed **395/395 JVM tests (119 suites)**. The enabled profile ran the AAR checksum task before compiling. No APK was assembled or signed. Final default-profile Android Lint on this same source: **0 errors, 128 warnings**.
