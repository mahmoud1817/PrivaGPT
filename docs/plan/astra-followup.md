# Post-Astra follow-up — source only

Compared Astra's final Codex Cloud response and four-page review with signed Preview 1.0.7's exact 527-file source archive (`309d52734983c0fdd9f9d8fe9ee1f3c42bc869c27410b02eb2c4a26d66e56813`). Changes below have not been assembled, signed, or published; the delivered APK and clean archive are unchanged.

| Finding | Change | Evidence |
| --- | --- | --- |
| Relevant passages were cut by row ID before ranking | Score the scoped FTS4 matches by contiguous phrase and six distinct, bounded term variants before LIMIT. Read IDs and lexical rank first; materialize only shortlisted embedding rows. Merge document groups by the same relevance key. Cosine and existing score signals separate the results inside a coverage tier. | Real SQLite/FTS4 with production schema and query text, not mocked SQL: answer at first/middle/last of 41 passages, last of 2,049, non-contiguous terms, and one excluded conflict. The baseline misses a late answer; ranked places it in top four with source metadata. |
| Original evidence link lacks paragraph for fresh plain files | Fresh TXT/DOCX/PDF indexing retains source paragraph numbers (PDF page number unchanged). The model-free sample is clearly labeled, seeds a local Search prompt, and suggests a query with no answer. | SQLite verifies stored metadata returned through the same shortlist query. JVM checks the answer's exact source paragraph for a freshly indexed synthetic TXT. Direct text search remains separate. Previously indexed chunks with missing pointers are not backfilled silently; a legacy restore still verifies old chunk bytes. |
| Small digital header or page number suppressed OCR | Opt-in OCR now detects sparse digital text; preserves the native layer and adds unique recognized lines, under existing limits. Warns when sparse OCR contributes no readable text. Android 15 requirement and language-data requirement are visible. | Host mixed PDF has only a searchable header and page number. Pinned Tesseract recognized one Arabic and one English body phrase but missed the Arabic warranty sentence. This tests the host fixture and demonstrates a recognition limitation, not Android recognition quality. |
| Sending / committing Retry materialized entire session | Read only the terminal pair for retry validation and, when context is enabled, scan descending page-sized batches until the 8/72-turn window fills. Legacy image guards span page boundaries and private-memory replies stay out. Session transaction, retry checkpoint, and old reply retention remain. | JVM fixture checks the actual bounded window and the legacy-image branch spanning pages. SQLite placeholder/Room checks are separate. Mobile time to first token, native memory, and separately observed UI performance are not known. |
| Browser voice results differed between environments | The harness now gives Chromium version and stage; failures record ICE and candidate types only, not SDP, IPs or invitations. No production call code changed. | Node signaling 7/7; Chromium 159.0.8154.59 loopback proved audio both directions with fake mics. Astra's Chromium 156 run timed out before voice verification. The difference remains unresolved; calls stay experimental. |

## Commands and timing

- `python docs/plan/checks/check_ranked_fts.py` extracts both production DAO queries and tests them against Room v4's SQLite schema. On a 2,049‑paragraph selected corpus, one host run took **7.656 ms baseline vs 2.007 ms ranked p50** (30 runs each, 32 vector rows returned in each), not Android or model latency. No Android RSS measurement; SQL does inspect candidate text before limiting vectors, so broad or large corpora still merit on-device testing. Term scoring is approximate substring overlap for a bounded set of terms, not answer validation or a guarantee of full retrieval recall.
- `python docs/plan/checks/check_room_migrations.py`, `check_chat_placeholder.py`, `check_source_encoding.py`; `npm test`; `node voice-client.e2e.mjs` using the reported Chromium with fake devices.
- `python docs/plan/ocr-synthetic-check.py <pinned-tessdata-dir> --mixed`: detects recognized body text despite sparse native header, but the sparse-layer heuristic does not guarantee OCR for pages already containing substantial digital body text. Keep a balanced Arabic/English device corpus and verify page links.

Android host gate on JDK 17 / Gradle Wrapper 8.14.9:

```sh
./gradlew --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug
```

**427/427 tests in 127 suites**, no failures or skips; Android Lint **0 errors and 127 warnings**. Pinned OCR AAR check passed. Room schema v4 export is byte-identical to 1.0.7. No Release reassembly, signer changes, APK or physical runtime claim. [Changed-source SHA-256](astra-followup-sha256.txt).

## Acceptance still needed on Honor and for wider distribution

1. On the signed 1.0.7 itself, verify an in-place upgrade from 1.0.6 with synthetic chat, files and settings, and record APK hash and phone/Android build. Verify file lookup, no-evidence text and direct source links without network. New source changes above need a separate explicitly authorized artifact and separate device evidence.
2. On a matching future build, compare hit@4, answer correctness, citation match and correct abstention separately on held-out Arabic/Egyptian/English cases. Include cross-file contradictory values, numbers/dates, and mutually excluded sources. Verify Arabic OCR with pinned language data and fresh TXT/DOCX exact source jumps.
3. Run the five privacy modes with synthetic data and a team test endpoint. Include revocation during screen attachment, Local-only during voice/download/share, Hybrid with local memory and failed local load, confirmed external send boundaries, and denied permissions with local search still usable. No Android runtime privacy grant has been inferred from host tests.
4. Compare short vs long Chat cold/warm on the same model/device with CPU or memory samples and first-token delay. Two-phone call acceptance includes separate networks, independent SAS, TURN when needed, mute, interruption and stopping the mic. RTL/TalkBack/200% fonts and permission/Play review are open.
