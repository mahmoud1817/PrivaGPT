# Phase 6 — privacy, local documents and graduation evidence

## Source-fixed
- Dashboard → Privacy transparency: local-only mode with a cross-process persistent flag, an in-app OkHttp gate, cancellation of known active clients in the enabling process, and separate guards for calls, network diagnostics, platform speech and known explicit assistant handoffs. The log records attempts, not successful deliveries; it retains up to 1,000 rows. It never inspects bodies, auth headers, URL paths or query strings. Main-process audit metadata can drop under backpressure and is not a packet capture. This is not device-wide network isolation or a guarantee about another process's already-running transport.
- Android 15+ local text PDF indexing: up to 16 MiB, 150 pages and bounded extracted text, cancellable with no silent cloud/OCR. Use the PDF text layer only. Scanned/no-text and pre-Android 15 are recognized, not silently mis-indexed. Page + complete indexed paragraph citations open a local text preview, not a rendered PDF page. Old records keep null page references.
- User-added notes in a local memory vault; disabled by default, explicit per-fact edit/delete. No automatic prompt insertion, harvesting, or rolling transcript summary.
- AI Engine → Benchmark lab: loaded local backend only, three warm trials with time-to-first-token and end-to-end p50/p95, host-engine token rate where available, a post-run own-process PSS sample, and user-triggered SAF JSON/CSV. PSS is not peak RAM. No cold loading, runtime comparison automation, RAG or accelerator timing in this pass.
- Experimental calls show a short session-bound code derived from both DTLS fingerprints to compare through an independent trusted channel. If that comparison is skipped, it doesn't verify the other party's identity. The call flow remains optional.
- Explicit 3→4 Room migration adds nullable PDF location columns and separate audit/memory tables. No destructive fallback. No change to package IDs or release identity.

## Verification
- Fresh `compileDebugKotlin` and `testDebugUnitTest` on the standalone Preview configuration, JDK 17 and Gradle 8.14.3: 384/384 tests (117 classes), including the transport blocking fixture. [53 changed files and their SHA-256](phase-6-source-sha256.txt).
- `python docs/plan/checks/check_room_migrations.py`: real host SQLite schemas 1/2/3 → 4 by reading committed Room JSON and executing Kotlin migration SQL, matching schema and exercising retained rows, foreign keys and cascades. This is not Android Room instrumentation.
- `npm test`: 7 signaling server tests passed using the locked server dependencies. `node voice-client.e2e.mjs`: isolated Chromium peers exchanged fake audio over localhost WSS; matching call-bound code, independent digest vector, validation, revocation, locale/direction, reflow and cleanup tested. No physical mic, external service, TURN or network deployment.
- Android Gradle results are recorded in [release validation](release-validation.md).

## Open
- No blanket claim of zero Android network bytes: validate in a controlled lab on Honor (including :core, WebView/RTC, already-running sessions and providers). Android third-party apps and OS traffic are outside this switch.
- Add a short in-chat route explanation, and verify private requests never go remote implicitly. The existing conservative Hybrid preflight and the new transport gate are distinct safeguards. Do not automatically memorize or share inferred facts.
- Offline OCR, exact raster document navigation, rolling summaries, and cold/peak/RAG benchmarks remain open, not implied by existing buttons.
- PDF parser/Arabic layout, SAF, capture surfaces, TalkBack, native GGUF/LiteRT/NPU and signed in-place update require the device acceptance checks.
