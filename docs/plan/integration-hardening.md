# PrivaGPT: integration review before any new Preview

11 December 2026. Last delivered APK: **Preview 1.0.6**. A source correction is not approval to assemble, sign, install or publish Preview 1.0.7. The previous 407-test result is correct for its checked snapshot but did not cover these cross-component paths.

## Findings checked in the source

| Area | Integrated correction |
| --- | --- |
| Speech | Chat now checks local-only policy before any Android speech dispatch, separate from recognizer availability. Both embedded and external paths use a revocable lease; canceled, denied or stale permission/activity results cannot become a transcript. Smart Notes follows the same rule. A third-party activity opened before a toggle cannot be recalled by PrivaGPT. |
| GGUF and LiteRT context | Rolling summaries are separate local-only context, not hidden in the first history turn. Complete quoted blocks are budgeted, including headers, and the recent-turn window is independent. Vault and rolling context stay out of generic cloud/bridge paths. |
| GGUF warmup | Normal decoding parameters and native-session reset run on failure and cancellation. A failed restoration rejects the model load. File prefetch is bounded and checks cancellation between reads; a single synchronous native operation cannot be hard-interrupted here. |
| Transport privacy | A typed policy-denial error is terminal, not a network retry. The confirmed missing-key, connection and HTTP 404 UI paths no longer print the raw configured endpoint. Remote provider diagnostics remain untrusted. |
| Chat persistence | Terminal cleanup removes only an empty assistant placeholder with matching session/message IDs; actual replies and user messages are retained. |
| Motion | Removed the Files theme override. The pulse already contained its own reduced/system-motion guard, so the prior code was a theme-compliance fault and not proof every reduced-motion user saw animation. |
| Hybrid | Tool schemas may expose installed app/capability details; Hybrid intentionally plans tools locally. It now explains that rule instead of labelling every tool request as private user content. Explicit Cloud mode is separate. |
| Audit and handoffs | Local-only denies supported draft/URL/media/WhatsApp handoffs and opaque custom tool commands; Android and independently opened apps are not controlled. The main and :core processes write the bounded local audit; record-only metadata includes origins of actual redirect exchanges. Per-request dispatch policy remains ahead of connection for new calls. Room uses [multi-instance invalidation](https://developer.android.com/reference/androidx/room/RoomDatabase.Builder#enableMultiInstanceInvalidation()) for audit refresh. Android process propagation and in-flight cancellation still need device validation. |
| Benchmarks | Quick and 20-trial modes explicitly differ. Long search repeats each query and reports separately, p95 is omitted below 20 valid samples, metadata is tied to the locked runtime generation, and memory observations are atomic sampled maxima rather than true peaks. |

## Not changed in this round

- Text PDF and optional scanned PDF OCR keep the documented Android 15+ restriction. TXT/DOCX remain supported on older Android.
- No broad UI art/refactor, unrelated Lint sweep, source-history migration, or deletion of any existing Drive caches/release files.
- Google Play package-visibility review, physical Honor/UI/network/RTC testing, signed upgrade, Release R8 and both 16 KiB ELF/ZIP checks remain explicit later gates. An Android platform speech or cross-process audit claim is not considered verified by a JVM fixture.

## Host results
- [Host regression for the production conditional DAO delete](checks/check_chat_placeholder.py): 8 SQLite cases; user messages and nonempty assistant output remain intact.
- JDK 17 / Gradle 8.14.9: final default compile and JVM gate, **423/423 tests** (126 suites), no fails/skips. Lint **0 errors, 124 warnings**.
- Optional OCR compile and JVM gate: **423/423 tests** (126 suites), no fails/skips. Pinned OCR AAR check passed.
- The host checks exercise the local prompt assembly, fake speech dispatch/results, failure recovery, retry denial and synthetic loopback redirect auditing; they do not exercise microphone hardware, real GGUF/LiteRT weights or the Android :core process. 
- Fresh SQLite upgrade checks 1/2/3→4 passed against the KSP export; schema byte-identical. Seven signaling tests and the two-peer local Chromium WSS/SAS check passed. No production server was contacted for those tests.
- [Changed-file SHA-256 manifest](integration-hardening-sha256.txt). No APK, signing, publication or installation.

## Device acceptance after explicit release authorization
1. On Honor, use synthetic speech and verify Chat and Smart Notes cannot open an external recognizer while Local-only is enabled; also change the setting with permission/result pending. Check :core audit and stop during a test download, separate from system traffic.
2. Perform a signed in-place upgrade only after APK identity checks. Verify a local text conversation recalls a synthetic older fact from the rolling context and streams a reply longer than one token after loading a GGUF. Repeat the scoped context check with LiteRT without treating assistant output as a proof of input delivery.
3. Inspect a stopped chat for no blank assistant line, verify manual and system motion preferences, and run the deliberate long benchmark using charge/thermal conditions recorded before the trial.
