# PrivaGPT engineering plan

PrivaGPT remains a local-first Android graduation project: model-free Files Search, scoped document evidence, and AI/assistant features that make data destinations explicit. No changes to application IDs, tab IDs, or the IME identity are intended in source follow-ups. Native/local failure must not silently send content to cloud or use an old capture.

## Agent protocol

1. Start with this index and the active feature's exact file scope. Follow additional dependencies only as needed and record changed paths.
2. Work through compatible phases in order. The owner approved continuing without waiting between phases; stop and surface a substantive change of project direction, an access blocker, or a release decision.
3. Test each changed policy and integration independently. Separate **Source-fixed**, **JVM-verified**, and **Device-pending**; label SQLite and browser results as host checks. Build/Lint don't establish Android capability.
4. Update this plan, the [25-item Codex audit](codex-audit-2026-12-11.md) and the [release validation record](release-validation.md) with actual commands, outcomes, limitations, and exact source scope. Never reuse an older APK's evidence for newer source.

## Current position

The latest signed private **review** build is **Preview 1.0.10 / versionCode 11 / ARM64**, `com.privagpt.mobile.preview`, with local PDF OCR and no experimental NPU. It passed 510 JVM tests at that checkpoint, with signature and alignment verified. The current source-only `final-polish` branch (`WO-01`..`WO-06c`, no newly signed APK) passes **572/572 JVM tests across 157 suites** (0 failures/errors/skips), `:app:lintDebug`, plus all 4 host Python checks (`check_source_encoding.py`, `check_room_migrations.py`, `check_ranked_fts.py`, `check_chat_placeholder.py`), with Room **`v6`** (`unicode61` + normalized Arabic `searchContent`), CPU-only GGUF (`gpuLayers = 0`), Android 15+ (`API 35`) PDF gate (Android 14 devices such as Infinix Smart 9 support TXT/MD/CSV/JSON/DOCX only), 16 KiB `.so` packaging (`useLegacyPackaging = false`), `SuperToolActivity` internal token boundary, and deferred secondary utility screens per [MASTER_PLAN.md](../work_orders/MASTER_PLAN.md). See [release validation](release-validation.md) and [CHANGELOG_FINAL.md](../work_orders/CHANGELOG_FINAL.md).

| Workstream | Source/host position | Remaining acceptance |
| --- | --- | --- |
| 1 · Build, resources and widgets | Widget resources, language plumbing and source hygiene updated; established zero-error Lint in the phased snapshots. | HONOR Launcher state, widgets, RTL and 200% font. |
| 2 · Security and model integrity | Cleartext denied by default with loopback exceptions in the Android config; signed artifact evidence remains separate. Keystore policy, download integrity, SAF copy and transport policies covered by host tests. | Android Keystore invalidation, permissions during SAF, backup and D2D exclusions, and cross-process capture/network behavior. |
| 3 · Chat, confirmation and Files | Bounded independent session drafts, safeguarded retries, tool confirmations, scoped RAG, and [inline document attachments](chat-document-attachment-ar.md) using isolated file evidence. | Android activity recreation, parallel requests, actual retrieval corpus, and native model-backed grounding. |
| 4 · Architecture and catalog | Split subtitle, model, chat, and orchestrator responsibilities; [user-managed model selection](manual-model-selection-ar.md) removes app recommendations while preserving integrity checks and navigation. | Check old links against a matching installed build and exercise unload/cancel. |
| 5 · Overlays, call UI and accessibility | [Precise lasso and motion](circle-precise-selection-ar.md), Circle bubble, [responsive local microphone](mic-live-latency-ar.md), and [floating-assistant source follow-up](assistant-screen-and-polish-ar.md) for one-shot reading, translation and verified scrolling, and a [clear voice-assistant entry](voice-assistant-entry-ar.md). | Screen protection/revocation, MediaProjection, shortcuts, IME, TalkBack and two Android phones on separate networks. |
| 6 · Privacy and graduation evidence | [Source evidence](phase-6-privacy-pdf.md) and [compatible follow-up](compatibility-followup.md): local-only and audit logging, searchable PDF/page evidence, optional OCR, local memory UI, route explanations, rolling context, benchmarks, and call verification code. | Local-only network experiment, import and citations, OCR real-world Arabic/English samples, native GGUF/LiteRT timing, SAF, and call verification on hardware. |
| 7 · Acceptance and delivery | See [validation](release-validation.md). The signed Preview 1.0.9 record and earlier APK records are artifact-specific; no release from the newest source round. | A clean install and signed upgrade on physical Honor, and the remaining device matrix. |

[صوت القراءة والنطق الموحّد](app-wide-voice-ar.md): اختيار محلي مشترك بين أدوات التطبيق، مع معاينة لكل لغة. تبقى جودة النبرة على الهاتف ضمن اختبار القبول.

## 17 December · Preview 1.0.10 private review

[تسليم التعديلات لأسترا وكاربون](dec17-assistant-handoff-ar.md): استيراد المذكرات الصوتية، لوحات الشاشة الرئيسية، تنسيق البطاقات، Smart Portal، والتنقّل والإعدادات. نسخة معاينة خاصة وليست نشرًا نهائيًا.

## متابعة المصدر بعد Preview 1.0.10 · دون APK

[الإعدادات الشاملة وأول تشغيل](settings-and-first-launch-ar.md)، [العناوين والفقرات الكاملة](readable-headings-ar.md)، و[أيقونات المزايا](feature-icons-ar.md). ينتظر تسليم أي نسخة APK طلبًا صريحًا جديدًا من محمود.

## Source-only follow-up after Preview 1.0.8

[Files evidence window](files-qa.md#evidence-window-follow-up--source-only-not-part-of-preview-108): query-aware excerpt selection and honest abstention, with existing evidence scope and budget unchanged. Focused host JUnit passed; Android/device and build evidence for this source remain pending.

## Preview 1.0.8 review follow-up

Arabic bare stems enter the scoped shortlist, and raw SQL rank contributes a small bonus rather than overriding the final score. Numeric OCR preserves amounts, dates and longer codes; isolated 1–3 digit strings are treated as likely page numbers. Chat prompt history has a hard 16-page/512-row limit plus bounded per-page legacy image checks. These fixes and the preceding post-Astra work ship in 1.0.8; see [exact verification](release-validation.md).

## Source-only candidate follow-up (not in signed 1.0.8)

Exact duplicate FTS hits no longer consume the scoped shortlist, and the evidence-window overlay remains included. Host SQLite and 18 focused JVM tests passed. Android/Room and device acceptance remain pending; see [Files Q&A](files-qa.md).

## Preview 1.0.9 follow-up

See [1.0.9 scope and verification](preview-1.0.9.md) for the evidence, numeric retrieval, OCR cleanup and automatic chat history changes. Physical device and public release acceptance remain separate.

## Source-only graduation polish (after Preview 1.0.9)

See the [Arabic handoff and device matrix](assistant-screen-and-polish-ar.md) for floating screen reading/translation, safe scrolling, local-model unload, and formal Arabic. This section does not describe an APK release.

## Historical post-Astra source snapshot (no APK was built at that checkpoint)

[Findings, host evidence and Honor acceptance matrix](astra-followup.md): rank relevant passages before the FTS cutoff, preserve paragraph links, offer a model-free sample journey, recover sparse PDF body with opt-in OCR, and page Chat context. The signed Preview 1.0.7 remains immutable and has not been retested on Honor.

## Historical pre-1.0.7 source round

**Host gate passed:** 407 default and 407 OCR-enabled JVM tests, final Android Lint 0 errors (123 warnings), SQLite migrations 1–3→4, and signaling/browser loopback. See [the final pre-1.0.7 source report](pre107-verification.md). This is not an APK or a device result.

- Pin the official Gradle **8.14.9 full ZIP** and verify that the wrapper, Kotlin, JVM tests and Lint complete against this source. The digest for the full distribution is `03b5f470430443797780e50294008d7fc61d4a289ae77ef22b1304751da12d14`.
- Treat image attachment history as typed metadata. Room `hasImageAttachment` is a Boolean with a SQLite default of 0 for existing rows; legacy attachment indicators must still be read safely. No image bytes belong in persisted chat messages. Verify the exact schema and each upgrade path without destroying data.
- Keep personal vault use opt-in. Saved facts are eligible only for explicitly enabled, plain local Chat; an opted-in eligible Hybrid turn is pinned to local rather than replayed to cloud if the local path fails. Disallow vault-derived material in other request paths and exclude it, including any affected reply, from history reused outside that boundary. Test opt-out, loss of local model, and route isolation.
- Build flags: `privaStandalone` separates Preview package identity; `privaOfflineOcr` adds optional local OCR; `privaQualcommNpuJniDir` is debug-only for compatible bundled native assets. Do not conflate a build flag with verified Android behavior.
- Source-round command results and SHA-256 are in [the final pre-1.0.7 source report](pre107-verification.md). The 407-test result is historical and does not prove complete runtime integration.

## Integration hardening before any new APK

See [integration hardening](integration-hardening.md) for direct source findings, host integration checks, and separate Honor/device acceptance. The earlier review is not APK evidence. Preview 1.0.7 R8, signature and ELF/ZIP alignment evidence is in [release-validation](release-validation.md); installation and data retention remain device-pending.

## Device priorities

1. Honor Win RT: Arabic paragraph Search without a model, file scope and abstention. Then test restored sessions, draft/Retry, voice and Circle on permission revocation and Power Saver, and explicit Local-only traffic checks.
2. Poco X3 Pro and Infinix Smart 9: test startup without resident models, Android-version-specific feature availability and resource safeguards. Don't assume an accelerator or a fixed memory budget.
3. Keep OCR, app-runtime cold/warm benchmarks, background capture, and two-network calls individually labeled. A loopback runs on one host, a sampled memory maximum is not a true peak, and a call verification code needs an independent channel.
4. For a future owner-authorized APK, record exact source/commit, application ID, versionCode, ABI, APK and signer SHA-256, matching checks, and fresh device results. Keep Preview 1.0.6's record intact.

متابعة المصدر: [إزالة جسر التطبيقات والإبقاء على فتح التطبيق فقط](remove-app-bridge-ar.md).

[متابعة تنقيح المحادثة وإعدادات العرض](graduation-chat-polish-ar.md).

[متابعة كيبورد بريفا: مساحة الأزرار وفصل لغات الكتابة والترجمة](translation-keyboard-ux-ar.md).

[مرفق الملف داخل المحادثة، محليًا أو سحابيًا بموافقة](chat-document-attachment-ar.md).

[مسار الميكروفون المحلي: خفض التأخير وقياس التفريغ والترجمة](mic-live-latency-ar.md).
