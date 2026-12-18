# Pass 3 Audit Map — Chat, Files Q&A / OCR, Hybrid RAG, Memory, Privacy Center, Room DB & App Entrypoints

- **Audit Pass:** 3 of 5 (`reviewPlan.md` §5-Pass Audit Table)
- **Mode:** Strict Read-Only Audit (zero production or test files modified)
- **Snapshot:** Post-Preview `1.0.10` source tree (`c:\Users\mahmoud\Desktop\study\AI\PrivaGPT`)
- **Files Audited:** **76 total** — 43 production Kotlin files, 5 Room schema JSON snapshots (`1.json`–`5.json`), and 28 JVM unit test files (`0` instrumented tests exist for Pass 3 packages under `app/src/androidTest/`).
- **Finding Totals:** **4 P0 (Blocker)** · **10 P1 (High)** · **9 P2 (Medium / Polish)**

---

## 1. File Inventory & Responsibility Map

### 1.1 Production Files (`43` Kotlin files + `5` Room schemas)

| Package / Path | File | Lines | Size | Primary Responsibility |
|---|---|---:|---:|---|
| `features/chat/` | `AiAppLauncher.kt` | 31 | 1.8 KB | Launches installed ChatGPT (`com.openai.chatgpt`) or Gemini (`com.google.android.apps.bard`) via launcher intent; zero prompt handoff. |
| `features/chat/` | `AiAppLaunchOnly.kt` | 52 | 2.7 KB | Regex parser separating bare open-app commands (`Open`) from prompt-handoff attempts (`NoHandoff`) and ordinary chat (`null`). |
| `features/chat/` | `ChatController.kt` (**>20 KB**) | 1,375 | 79.0 KB | Main Chat state machine: sessions, drafts, attachments (image/document/screen/web/RAG), Personal Memory, Rolling History, streaming, retries, and tool approvals. |
| `features/chat/` | `ChatDocument.kt` | 184 | 8.9 KB | `ChatDocument`, `ChatDocumentPrompt` JSON evidence packer, `chatDocumentMode`, `chatDocumentCloudApproved`, and filename sanitizer. |
| `features/chat/` | `ChatDocumentReader.kt` | 71 | 4.7 KB | Reads a user-picked chat document (`PDF`, `DOCX`, text) into `ChatDocument` using `LocalPdfTextReader` or `FilesQaDocumentParser`. |
| `features/chat/` | `ChatErrorFormatter.kt` | 138 | 7.5 KB | Bilingual user-friendly error formatting (HTTP 401/403/404/429, timeouts, local OOM) while redacting configured endpoints. |
| `features/chat/` | `ChatImageAttachment.kt` | 34 | 1.4 KB | Downscales picked `Uri` to bounded JPEG temp file in `cacheDir` (`maxEdge = 1024`, JPEG Q85) for Vision requests. |
| `features/chat/` | `ChatMessageComponents.kt` | 354 | 14.7 KB | Compose UI components for chat bubbles, Markdown/code rendering, attachment chips, and action buttons. |
| `features/chat/` | `ChatRetryCheckpoint.kt` | 73 | 3.7 KB | `ChatRetryCheckpoint`, `ChatRetryGate`, SHA-256 `chatRouteIdentity`, and `retryGate()` safety policy for retrying the latest turn. |
| `features/chat/` | `ChatSessionState.kt` | 84 | 3.7 KB | `SavedStateHandle` persistence for active session ID, bounded per-session drafts (`12 × 8,000 chars`), and retry checkpoints (`12`). |
| `features/chat/` | `ChatSessionStore.kt` | 29 | 1.5 KB | Small Room helper (`appendApprovalOutcome`) appending approval execution notes to an existing assistant message. |
| `features/chat/` | `ChatSetupPolicy.kt` | 30 | 1.4 KB | Pure helpers: `cloudChatReady`, `chatModelReady`, `retryExchange`, and `conversationHistory` (`last 8` non-empty turns). |
| `features/chat/` | `ChatUserHandoff.kt` | 55 | 2.9 KB | Narrow local-draft parsers (`telegramSavedDraft`, `whatsappDraft`) rejecting scheduled sends and preserving Arabic recipients. |
| `features/chat/` | `ChatWebEvidence.kt` | 33 | 1.4 KB | `ChatWebEvidence.prepare()` gating live web search behind `PrivacyFirewall::isBlocked` and rejecting browser-fallback/non-HTTP hits. |
| `features/chat/` | `LocalRollingHistory.kt` | 45 | 2.2 KB | Opt-in local-only rolling digest builder (`allowed`, `section`) summarizing older non-private turns outside the recent 8-turn window. |
| `features/chat/` | `StoredChatAttachment.kt` | 125 | 6.1 KB | Attachment markers (typed + legacy paperclip/mojibake), `cloudEligibleHistory`, `withoutImageTurns`, and paged `boundedChatHistory` (cap 512 rows). |
| `features/filesqa/` | `FilesImportCoordinator.kt` | 160 | 9.6 KB | Concurrent URI import coordinator (`addNote`, `importUri`, `cancelImports`, `importOcrModel`), filename resolution, and PDF/doc routing. |
| `features/filesqa/` | `FilesQaController.kt` (**>20 KB**) | 598 | 28.2 KB | Files Q&A state machine: document scope selection, Instant keyset text search, Offline/Online verified-quote Q&A, document & source previews. |
| `features/filesqa/` | `FilesQaDocumentParser.kt` | 308 | 13.5 KB | Bounded stream parser (`4 MiB` limit) for TXT/MD/CSV/JSON/HTML/DOCX (`8 MiB` zip-bomb cap), binary rejection, and direct-sentence extraction. |
| `features/filesqa/` | `FilesQaEvidence.kt` | 22 | 1.2 KB | Strict verbatim quote verifier (`[S1] exact quote`) ensuring word-boundary match against the exact offered excerpt. |
| `features/filesqa/` | `FilesQaExcerptWindow.kt` | 39 | 2.1 KB | Sliding char-budget window (`320` local / `550` cloud) centering matched query terms so late evidence survives within small LLM context. |
| `features/filesqa/` | `LocalPdfTextReader.kt` | 136 | 6.7 KB | Android 15+ (`API 35`) `PdfRenderer.Page.textContents` extractor (`16 MiB` max) with optional on-device Tesseract OCR fallback for sparse/scanned pages. |
| `features/filesqa/` | `PdfOcrLimits.kt` | 20 | 0.7 KB | Hard caps for PDF OCR: `30` PDF pages, `12` rasterized pages, `45 s` soft deadline, `2000 px` long edge, `2.6M` pixel budget (`ocrRasterSize`). |
| `features/filesqa/` | `PdfOcrModels.kt` | 91 | 3.8 KB | SHA-256 + exact byte-size pinned installer/verifier for `ara.traineddata` (`1,432,056 B`) and `eng.traineddata` (`4,113,088 B`) in `noBackupFilesDir`. |
| `features/filesqa/` | `PdfOcrTextPolicy.kt` | 41 | 1.8 KB | Decides when a PDF page needs body OCR (`needsPdfBodyOcr`) and merges new OCR lines without duplicating native headers (`newPdfOcrBody`). |
| `features/filesqa/` | `PdfTextIndex.kt` | 46 | 1.9 KB | Bounded PDF paragraph/page accumulator (`150` pages max, `65,536` chars/page, `500,000` total chars) failing closed on empty/oversized PDFs. |
| `ocr-enabled/.../filesqa/` | `BuildPdfOcrEngine.kt` | 37 | 1.2 KB | Tesseract (`TessBaseAPI`) wrapper compiled into OCR-enabled build variant (`ocr-enabled/assets/ocr-third-party-notices.txt` accompanies it). |
| `ocr-disabled/.../filesqa/` | `BuildPdfOcrEngine.kt` | 8 | 0.2 KB | Compile-time no-op stub returning `null` for `ocr-disabled` variant. |
| `ai/rag/` | `HybridRagStore.kt` (**>20 KB**) | 583 | 26.8 KB | Multilingual chunker, 128-dim hashed char n-gram + optional native `LlamaBridge` embedder, FTS4 + vector reranker, and keyset full-text search. |
| `ai/rag/` | `RagSourceParagraphs.kt` | 19 | 0.9 KB | Splits full paragraphs into `<= 16,384`-char `RagSourcePartEntity` chunks to stay under Android SQLite `CursorWindow` limits. |
| `features/memory/` | `ChatMemoryContext.kt` | 53 | 2.3 KB | `ChatMemoryPolicy` (`eligible`, `snapshot`, `retainedInAutomaticHistory`, `TAINTED_REPLY_MODE`) & `ChatMemorySnapshot` (max 6 facts / 1,200 chars, SHA-256 fingerprint). |
| `features/memory/` | `PersonalMemoryDao.kt` | 47 | 1.7 KB | Room DAO for `personal_memory_facts` with `@Transaction saveFact` enforcing 100-fact capacity & 280-char limit. |
| `features/memory/` | `PersonalMemoryPolicy.kt` | 13 | 0.4 KB | Validation constants (`MAX_FACTS = 100`, `MAX_FACT_CHARS = 280`, `validText`). |
| `features/memory/` | `PersonalMemoryVaultScreen.kt` | 169 | 8.4 KB | Compose UI for enabling/disabling `personal_memory_vault` `SharedPreferences` flag and adding/editing/deleting individual facts. |
| `features/privacy/` | `PrivacyCenterScreen.kt` | 97 | 5.8 KB | Compose UI rendering recent `privacy_events` (from `PrivacyEventDao`), summary counters, and a Clear Log button. |
| `features/privacy/` | `PrivacyEventDao.kt` | 42 | 1.2 KB | Room entity + DAO for `privacy_events` with `@Transaction append()` auto-trimming table to `1,000` newest rows. |
| `data/db/` | `PrivaDao.kt` | 288 | 12.7 KB | `ToolDao`, `RagDao` (with `RAG_FTS_RANK` SQL + FTS4 queries + keyset helpers), `AuditDao`, and `ChatDao`. |
| `data/db/` | `PrivaDatabase.kt` | 136 | 5.8 KB | Room DB `v5` (`privagpt_db`), 10 entities, `MIGRATION_1_2`..`MIGRATION_4_5`, `enableMultiInstanceInvalidation()`, singleton builder. |
| `data/db/` | `PrivaEntities.kt` | 135 | 3.9 KB | Room `@Entity` definitions: `tools`, `rag_documents`, `rag_chunks`, `rag_source_parts`, `rag_chunks_fts` (`@Fts4`), `audit_logs`, `chat_sessions`, `chat_messages`. |
| `app/schemas/.../` | `1.json` – `5.json` | 297–605 | ~110 KB | Exported Room schema JSON snapshots across versions `1` → `5`. |
| `mobile/` | `PrivaGptApplication.kt` | 150 | 7.0 KB | `AppContainer` manual DI graph + `PrivaGptApplication.onCreate()` multi-process `PrivacyFirewall` audit pipeline & locale widget refresh. |
| `mobile/` | `MainActivity.kt` | 356 | 19.7 KB | Single-activity Compose shell: FirstRun gate, 5-tab navigation (`SaveableStateHolder`), external Intent routing, overlay/settings modal hosts. |
| `ui/` | `PrivaViewModel.kt` | 247 | 16.7 KB | `AndroidViewModel` facade delegating `SavedStateHandle` + `AppContainer` to `ChatController`, `AgentController`, `EngineController`, and `FilesQaController`. |
| `mobile/` | `AppTabPolicy.kt` | 21 | 0.7 KB | Tab IDs (`PRIVA_CHAT_TAB=0`..`PRIVA_SETTINGS_TAB=7`), display order `[4, 0, 1, 2, 7]`, and legacy tab `3` → Assistant migration. |

### 1.2 Detailed Line-Range Maps for Large / Complex Files

#### `ChatController.kt` (`1,375` lines)
- **L1–L90:** State data classes (`ChatRouteBadge`, `LiveStreamPreview`, `PendingApproval`, `ChatActionConfirmation`, `ChatUiState`).
- **L91–L240:** StateFlows, `SavedStateHandle` integration (`ChatSessionState`), session switching (`selectChatSession`, `createNewChat`, `assignSession`), local rolling history & memory toggles (`L223–L240`).
- **L241–L365:** Session deletion (`deleteChatSession` L294–L303), clearing messages (`clearCurrentChatMessages` L310–L325), `attachChatDocument` / `removeChatDocument`, `attachChatImage`.
- **L366–L479:** `sendChatMessage()` entry validation: AI app launch-only check (`AiAppLaunchOnly`), local handoff draft check (`ChatUserHandoff`), document mode/target resolution (`L472–L477`).
- **L480–L560:** Coroutine launch (`Dispatchers.IO`), `isActionPrompt` classification (`L491–L492`), rolling history eligibility (`L496–L497`), atomic Room transaction inserting `USER` + empty `ASSISTANT` rows (`L505–L544`).
- **L561–L794:** Pre-dispatch guards: `AiAppLaunchOnly` execution, document evidence prep & cloud target approval (`L585–L628`), image JPEG creation & vision base-URL check (`L635–L655`), screen capture attachment, model readiness & keystore availability check (`L770–L793`).
- **L795–L875:** Personal Memory eligibility (`L795–L812`), live web search + PII redaction (`L815–L845`), pre-dispatch memory recheck & `markLocalMemoryReply` taint write (`L850–L873`).
- **L876–L904:** Provider dispatch: `documentEvidence.request(...)` (`L876–L881`) vs `orchestrator.runPrompt(...)` (`L882–L903`).
- **L905–L1075:** Stream collection: token streaming & 900 ms DB flush (`L907–L926`), tool-call auto-execution vs approval queueing (`L942–L976`), final DB write (`L980–L989`), error/cancellation handling (`L991–L1065`), temp JPEG cleanup (`L1071`).
- **L1076–L1375:** Approval confirmation/rejection (`confirmApproval`, `rejectApproval`), retry checkpointing & `retryLastExchange` / `prepareRetry` (`L1240–L1345`), history loader (`readRequestHistory` L1346–L1375).

#### `FilesQaController.kt` (`598` lines)
- **L1–L105:** `FilesQaMode` (`INSTANT`, `OFFLINE`, `ONLINE`), `FilesQaHistoryEntry`, `FilesQaUiState` (`allowedIds`, `toggleDocument`, `beginChatDocumentImport`, `selectImportedChatDocument`).
- **L106–L235:** Scope management, history reload, `openDocumentPreview(docId)` (`L194–L211`), `openSourcePreview(source)` (`L213–L235`).
- **L236–L345:** `askQuestion()` routing (`INSTANT` keyset search `L275–L335` vs AI modes).
- **L346–L448:** AI retrieval (`ragStore.query` + `hasStrongGrounding`), local model path resolution (`L387–L393`), excerpt windowing (`L411–L419`), verbatim-quote system prompt (`L436–L441`).
- **L449–L545:** Provider dispatch (`L449–L463`), `FilesQaEvidence.verify` post-check (`L468–L492`), provider error & outer catch formatting (`L493–L545`).
- **L546–L598:** Pagination (`loadNextTextPage`, `loadPreviousTextPage`) and document deletion.

#### `HybridRagStore.kt` (`583` lines)
- **L1–L270:** `RagMatch`, `RagTextCursor`, `RagTextPage`, `RagMath` (Arabic/Latin normalization, stop words, stemmer, 128-dim hashed char n-gram vector, cosine similarity, numeric script handling, `rankedFtsTokens`, `hasStrongGrounding`, `orderMatches`).
- **L271–L356:** `HybridRagStore`: `initOptionalEmbeddingModel` (`L283–L288`), `indexDocument` (`L290–L356`, legacy in-place restore check `L306`, chunking, `RagSourceParagraphs.split`, transactional Room insert).
- **L357–L427:** `searchDocumentPage` keyset full-text pagination (`L358–L421`) and `readSourceParagraphs` (`L423–L426`).
- **L428–L554:** `query()` hybrid FTS4 + sample fallback + vector/overlap/phrase/title/overview reranking.
- **L555–L583:** `safeFts` SQLiteException guard (`L555–L561`), `chunkText`, and `embedString` (`L574–L582` calling `LlamaBridge.embed`).

#### `PrivaDao.kt` (`288` lines) & `PrivaDatabase.kt` (`136` lines)
- `PrivaDao.kt`: `ToolDao` (`L12–L35`), `RAG_FTS_RANK` SQL expression (`L37–L59`), `RagDao` (`L66–L203` including `attachOriginalParagraphsIfUnchanged` `L83–L99`, `insertIndexedDocument` `L113–L121`, `searchRankedFts`/`InDocuments` `L146–L196`), `AuditDao` (`L205–L215`), `ChatDao` (`L217–L288` including `markLocalMemoryReply` `L256–L259` and taint-preserving `updateMessage` `L261–L272`).
- `PrivaDatabase.kt`: Entity list & `version = 5` (`L14–L29`), `MIGRATION_1_2` (`L42–L78`), `MIGRATION_2_3` (`L80–L95`), `MIGRATION_3_4` (`L97–L114`), `MIGRATION_4_5` (`L116–L120`), `getInstance` with `enableMultiInstanceInvalidation()` (`L122–L134`).

#### `PrivaGptApplication.kt` (`150` lines), `MainActivity.kt` (`356` lines), `PrivaViewModel.kt` (`247` lines)
- `PrivaGptApplication.kt`: `AppContainer` lazy components (`L30–L91`), eager `_hardwareProfile` (`L93`) & `initScope` bootstrap (`L96–L106`), `PrivaGptApplication.onCreate()` multi-process `PrivacyFirewall` `Channel(64, DROP_OLDEST)` consumer (`L119–L142`).
- `MainActivity.kt`: Intent extras & `pendingExternalTab` (`L53–L92`, `L341–L355`), FirstRun gate (`L111–L119`), `SaveableStateHolder` tab routing (`L149–L156`, `L280–L335`).
- `PrivaViewModel.kt`: Eager construction of all 4 feature controllers (`L41–L98`) and thin UI delegation methods (`L99–L247`).

---

## 2. Data, State & Lifecycle Flow

### 2.1 Chat Pipeline, History Boundaries & Pass 1/2 Intersections
1. **Prompt Intake & Pre-Guards (`ChatController.kt:L400–L560`):**
   - `sendChatMessage()` increments `chatRunSeq`, cancels any prior `activeChatJob`, and computes `isActionPrompt` (`L491–L492`).
   - Inside `database.withTransaction` (`L505–L544`), it reads request history (`readRequestHistory`) **before** inserting the new `USER` + empty `ASSISTANT` rows, rolling back both rows if the user switched sessions mid-write.
2. **Cloud vs. Local History Boundary (`StoredChatAttachment.kt`, `LocalRollingHistory.kt`, `ChatMemoryContext.kt`):**
   - **Cloud route (`externalRoute = true`):** `boundedChatHistory()` pages backwards (`32` rows/page, hard cap `512` rows / 16 pages) and applies `cloudEligibleHistory()`, which **strictly drops** any row whose `modeLabel != CLOUD_OPENAI.title` (excluding local, hybrid, and `Local · Personal memory` rows), any row with `hasScreenContext`, `hasRagContext`, `hasImageAttachment`, `documentAttachmentName != null`, legacy paperclip markers, and any assistant reply whose preceding user row was private/non-cloud.
   - **Local route (`externalRoute = false`):** Keeps non-image, non-document, non-`TAINTED_REPLY_MODE` turns (`last 8` recent turns via `conversationHistory()`). When opt-in `LocalRollingHistory` is allowed (`LOCAL_GGUF` only, no external attachments, `!isActionPrompt`), older turns beyond the 8-turn window (scanned up to 64 rows, max 8 entries) are rendered into `LocalChatContext` (`rollingContext`).
   - **Personal Memory Vault (`ChatMemoryPolicy`):** Eligible ONLY for `LOCAL_GGUF` or `HYBRID_LOCAL_CLOUD` with `!isActionPrompt` and no external context (`document/web/rag/screen/image`). Before dispatching, `ChatController.kt:L862` stamps the assistant row with `markLocalMemoryReply()` (`modeLabel = 'Local · Personal memory'`), and `ChatDao.updateMessage()` (`PrivaDao.kt:L264`) uses `CASE WHEN modeLabel = 'Local · Personal memory' THEN modeLabel ELSE :modeLabel END` so subsequent streaming flushes cannot overwrite the taint.
3. **Document Q&A inside Chat (`ChatDocument.kt` + `ChatController.kt:L585–L628, L876–L881`):**
   - Forces `HYBRID_LOCAL_CLOUD` → `LOCAL_GGUF` (`chatDocumentMode`).
   - Packs passages as quoted JSON (`{"question": ..., "document_evidence": [...]}`) with `tools = emptyList()`, `history = emptyList()`, `localChatContext = null`.
   - For `CLOUD_OPENAI`, requires explicit `approvedDocumentCloud` matching **both** normalized `baseUrl` and `modelId`, pinning `expectedCloudBaseUrl` and `expectedCloudModel` on `ProviderRequest`.

### 2.2 Files Q&A, PDF/OCR Import & Hybrid RAG Pipeline
1. **Import (`FilesImportCoordinator.kt` → `LocalPdfTextReader.kt` / `FilesQaDocumentParser.kt` → `HybridRagStore.indexDocument`):**
   - Text/MD/CSV/JSON/HTML/DOCX bounded at `4 MiB` input (`8 MiB` uncompressed DOCX XML).
   - PDF bounded at `16 MiB`, copied to `cacheDir/filesqa-*.pdf`, unlinked immediately after `ParcelFileDescriptor.open` (`LocalPdfTextReader.kt:L70`), requiring **Android 15+ (API 35)** for `PdfRenderer.Page.textContents`.
   - When `needsPdfBodyOcr()` triggers and `ocr-enabled` + pinned `ara`/`eng` `.traineddata` exist, pages are rasterized into a recycled `ARGB_8888` bitmap (`<= 2000 px`, `<= 2.6M px` ≈ `10.4 MB`) and recognized via `TessBaseAPI` up to `12` pages / `45 s`.
   - `HybridRagStore.indexDocument()` splits text into `380`-char overlapping chunks (`80`-char overlap), computes 128-dim char n-gram vectors (or `LlamaBridge.embed` if optional embedding model loaded), splits full source paragraphs into `<= 16,384`-char `rag_source_parts`, and commits atomically via `RagDao.insertIndexedDocument()`.
2. **Query (`FilesQaController.kt`):**
   - `INSTANT` mode: Model-free keyset pagination over `rag_source_parts` (or legacy `rag_chunks`) using `RagMath.lexicalNeedle()` (Unicode/Arabic normalization + numeric-script matching).
   - `OFFLINE` / `ONLINE` modes: `HybridRagStore.query()` runs FTS4 `MATCH` (in `800`-doc batches when scoped) + bounded `sampleChunks` fallback → reranks by `vecSim + ftsBoost + exactOverlap + phraseBoost + titleBoost + overviewBoost` → gates with `hasStrongGrounding()` → windows top `2` (`320` chars) or `3` (`550` chars) excerpts via `FilesQaExcerptWindow` → dispatches to provider → strictly verifies output with `FilesQaEvidence.verify()` before displaying.

### 2.3 Multi-Process Room DB & App Startup Lifecycle
- `PrivaGptApplication.onCreate()` (`L119–L142`) branches by `getProcessName()`:
  - **Main process (`packageName`)** and **`:core` process (`$packageName:core`)**: attach a `Channel<Pair<Long, PrivacyTrace>>(64, DROP_OLDEST)` listener to `PrivacyFirewall.initialize()` that persists every trace into `PrivaDatabase.getInstance(this).privacyEventDao().append(...)` (auto-trimmed to `1,000` rows).
  - **`:npu` worker process**: initializes `PrivacyFirewall` without touching Room.
  - `PrivaDatabase` enables `enableMultiInstanceInvalidation()` (`L130`) so `PrivacyCenterScreen` in the main process observes `:core` writes.
- **Concurrency Primitives:** `ChatController` (`chatRunSeq` + `activeChatJob` + `approvalJobs`), `FilesQaController` (`querySeq` + `queryJob` + `previewJob`), `FilesImportCoordinator` (`uriJobs` map), `PrivaDatabase.INSTANCE` (`@Volatile` + `synchronized`), `LocalModelManager.inferenceMutex` (NOT acquired by `HybridRagStore.embedString`).

---

## 3. Deep Defect & Gap Findings

### P0 — Blockers / Severe Security, Privacy, or Core-Feature Breakage

#### `[P0-1]` `FilesQaMode.ONLINE` transmits private document excerpts to Cloud without Cloud Disclosure, without `expectedCloudBaseUrl`, and without `expectedCloudModel` pinning
- **Location:** [FilesQaController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt#L449-L463) (contrast with [ChatController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L600-L603) and [L876-L881](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L876-L881))
- **What actually happens:** When `mode == FilesQaMode.ONLINE`, `FilesQaController` sends `evidenceBlock` (verbatim excerpts from the user's local PDF/DOCX/notes) directly to `orchestrator.activeProvider(PreferredAiMode.CLOUD_OPENAI).streamGenerate(ProviderRequest(...))` with `expectedCloudBaseUrl = null` and `expectedCloudModel = null`, and without checking `PrivacyRedactor` or per-destination Cloud Disclosure approval.
- **Failure scenario / Risk:** Directly intersects Pass 1's `CloudOpenAiProvider.resolveEffectiveEndpoint()` silent origin rerouting: if the user has a stale/unapproved preset or switches endpoint/model concurrently, private document excerpts leave the device to an unpinned origin/model with zero confirmation—violating the exact privacy invariant enforced for `ChatDocument` in Chat.
- **Minimal safe fix direction:** Require explicit destination (`baseUrl` + `modelId`) confirmation before `FilesQaMode.ONLINE` dispatch (reusing `ChatDocumentCloudTarget` / `chatDocumentCloudApproved` semantics) and pass both `expectedCloudBaseUrl` and `expectedCloudModel` in `ProviderRequest`.

#### `[P0-2]` Room `rag_chunks_fts` uses SQLite FTS4 `simple` tokenizer, breaking Arabic punctuated/diacritized/prefixed retrieval on real Android devices (masked by `InMemoryRagDao`)
- **Location:** [PrivaEntities.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/data/db/PrivaEntities.kt#L68-L72), [5.json](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/schemas/com.privagpt.mobile.data.db.PrivaDatabase/5.json#L271-L295), [PrivaDao.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt#L146-L196), [HybridRagStore.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/ai/rag/HybridRagStore.kt#L480-L513); masked by [BilingualFilesQaEvaluationTest.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/test/java/com/privagpt/mobile/features/filesqa/BilingualFilesQaEvaluationTest.kt#L91-L105)
- **What actually happens:** `RagChunkFtsEntity` declares `@Fts4(contentEntity = RagChunkEntity::class)` with the default `simple` tokenizer. In SQLite's `simple` tokenizer, every non-ASCII byte (`>= 0x80`) is treated as a word character, not a delimiter, and diacritics/Unicode case are not normalized. Consequently, Arabic punctuation (`،`, `؟`, `؛`, `«»`, `—`, NBSP) and tashkeel (`عُقُودِ`) are fused into the indexed token; furthermore, FTS4 `"ضمان*"` is prefix-only and cannot match `الضمان`, `بالضمان`, or `«الضمان»`. Because `InMemoryRagDao.matchingFts()` implements matching via Kotlin substring `ch.content.contains(term, ignoreCase = true)`, all 40 JVM bilingual tests falsely pass while real Android SQLite misses those chunks once a corpus exceeds the first `32–96` fallback `sampleChunks` rows.
- **Failure scenario / Risk:** On real Android phones, Arabic Files Q&A (`OFFLINE`/`ONLINE`) silently fails to retrieve relevant paragraphs late in a PDF/DOCX whenever terms are adjacent to Arabic punctuation, carry tashkeel, or carry `ال`/`ب`/`و` prefixes—returning false "no match in selected files" abstentions.
- **Minimal safe fix direction:** Migrate `rag_chunks_fts` to `@Fts4(..., tokenizer = FtsOptions.TOKENIZER_UNICODE61)` (with a Room migration rebuilding the virtual table and its sync triggers) or index a normalized shadow column (`alef/hamza/taa-marbuta/tashkeel`-folded), and add an instrumented Android SQLite FTS4 test covering Arabic punctuation, tashkeel, and `ال` prefixes.

#### `[P0-3]` `ChatController` auto-executes `ToolKind.SHELL_TEMPLATE` and `ToolKind.INTENT_URI` tools without confirmation when `autoExecuteSafeTools = true`
- **Location:** [ChatController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L942-L968)
- **What actually happens:** `needsConfirm` is computed as `!keyStore.autoExecuteSafeTools || reg == null || reg.requiresConfirmation || call.tool == "whatsapp_message"`. Unlike `PrivaAgentOrchestrator.runAutonomousAgent()` (Pass 2), `ChatController` does **not** force confirmation when `reg.kind == ToolKind.SHELL_TEMPLATE` or `ToolKind.INTENT_URI`.
- **Failure scenario / Risk:** If a user creates or edits a custom Shizuku `SHELL_TEMPLATE` or `INTENT_URI` tool with `requiresConfirmation = false` and enables `autoExecuteSafeTools`, a single LLM hallucination or prompt injection in Chat executes arbitrary templated shell commands or intents immediately without user approval.
- **Minimal safe fix direction:** Add `reg.kind == ToolKind.SHELL_TEMPLATE || reg.kind == ToolKind.INTENT_URI` (or unify with a shared `ToolSafetyPolicy.requiresExplicitApproval(reg, call, keyStore)`) to `needsConfirm` in `ChatController.kt:L946-L947`.

#### `[P0-4]` `HybridRagStore.initOptionalEmbeddingModel()` / `LlamaBridge.embed()` loads a separate native model at startup, runs unsynchronized outside `LocalModelManager.inferenceMutex`, and silently zeroes mixed-dimension vectors
- **Location:** [PrivaGptApplication.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/PrivaGptApplication.kt#L101-L104), [HybridRagStore.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/ai/rag/HybridRagStore.kt#L283-L288) and [L525, L574-L582](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/ai/rag/HybridRagStore.kt#L574-L582)
- **What actually happens:** On app startup, if `keyStore.selectedEmbeddingModelPath` is set, `AppContainer.init` eagerly loads a native GGUF embedding model via `LlamaBridge.initEmbedding(path)` with no RAM budget check, no `ComponentCallbacks2` trim/eviction hook, and no synchronization against `LocalModelManager.inferenceMutex`. At query/index time, `embedString()` calls `LlamaBridge.embed(text)` concurrently from `Dispatchers.IO`. Furthermore, if old chunks were indexed with 128-dim hashed n-grams and new queries use e.g. 384/768-dim GGUF embeddings, `if (vector.size == qVec.size)` (`L525`) silently sets `vecSim = 0.0`.
- **Failure scenario / Risk:** Native heap OOM on 3 GB RAM devices (two GGUF models loaded simultaneously), potential native JNI race/crash if `LlamaBridge` global state is accessed concurrently with chat inference, and silent degradation of vector retrieval on previously indexed documents.
- **Minimal safe fix direction:** Gate `LlamaBridge.initEmbedding` / `embed` behind a dedicated mutex (or `LocalModelManager.inferenceMutex`), evict on `onTrimMemory`, and either disable the optional embedding path until re-index migration exists or store embedding dimensionality/model ID per chunk and fall back to n-gram similarity when dimensions differ.

---

### P1 — High-Priority Functional, Privacy, RAM/OOM & Lifecycle Defects

#### `[P1-1]` Over-broad `ActionIntentClassifier.looksLikeActionRequest(prompt)` in `ChatController` silently disables Rolling History, Personal Memory Vault, and live token streaming on normal Q&A
- **Location:** [ChatController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L491-L497), [L795-L800](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L795-L800), [L909](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L909), [L1001, L1034](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L1001-L1035)
- **What actually happens:** Because `ActionIntentClassifier.looksLikeActionRequest(prompt)` (audited in Pass 2) omits `QUESTION_BLOCKERS`, ordinary questions containing words like `"wifi"`, `"battery"`, `"settings"`, `"google"`, `"screen"`, or `"واي فاي"` / `"بطارية"` set `isActionPrompt = true`. That cascades into 4 bugs in `ChatController`: (1) `LocalRollingHistory.allowed` becomes `false`, (2) `ChatMemoryPolicy.eligible` becomes `false` (silently ignoring the user's enabled Personal Memory Vault), (3) `L909` suppresses all `_liveStreamPreview` UI updates and 900 ms DB flushes (appearing frozen until completion), and (4) `L1001`/`L1034` discard partial streamed text on error/cancellation.
- **Failure scenario / Risk:** User asks `"ما سبب استهلاك البطارية؟"` or `"What is Wi-Fi 6?"` with Personal Memory enabled; UI hangs with no streaming output, personal memory is silently omitted, and local rolling context is dropped.
- **Minimal safe fix direction:** Apply `QUESTION_BLOCKERS` in `ActionIntentClassifier.looksLikeActionRequest()` (Pass 2 fix) and surface a visible hint in Chat when memory/rolling history is intentionally suppressed for an action command.

#### `[P1-2]` Non-document Cloud Chat and Retry omit `expectedCloudModel` pinning
- **Location:** [ChatController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L882-L903) and [L1319-L1327](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L1319-L1327)
- **What actually happens:** `documentEvidence.request(...)` (`L877-L881`) pins both `expectedCloudBaseUrl` and `expectedCloudModel`, whereas normal `orchestrator.runPrompt(...)` (`L895`) and `prepareRetry(...)` (`L1324`) pass only `expectedCloudBaseUrl` (leaving `expectedCloudModel = null`).
- **Failure scenario / Risk:** If the user switches cloud model mid-flight or during a retry, or if a provider preset resolves a different model ID than shown in the UI badge (`responseModel()`), the request proceeds silently against the mismatched model.
- **Minimal safe fix direction:** Capture `expectedCloudModel` at request start (using `keyStore.cloudModelForRole(...)` / `keyStore.apiModel`) and pass it to `orchestrator.runPrompt()` on both initial sends and retries.

#### `[P1-3]` `FilesQaController.openDocumentPreview()` materializes up to 500,000 characters into a single unpaged `String` in Compose state (OOM / UI freeze on 3 GB RAM devices)
- **Location:** [FilesQaController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt#L194-L211), [HybridRagStore.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/ai/rag/HybridRagStore.kt#L423-L426)
- **What actually happens:** `openDocumentPreview(docId)` loads every `rag_source_parts` row for the document via `readSourceParagraphs(docId)` (up to `500,000` chars per `PdfTextIndex.MAX_TOTAL_CHARS`), concatenates them into a single ~1 MB UTF-16 `String`, and emits it into `FilesQaUiState.previewDocContent` for Compose to lay out as one giant text block.
- **Failure scenario / Risk:** On 3 GB RAM target devices (e.g., Infinix Smart 9), especially when a local GGUF/LiteRT model is resident in RAM, opening preview on a large Arabic/UTF-8 PDF causes multi-second Compose `TextLayout` ANR or heap OOM.
- **Minimal safe fix direction:** Page `rag_source_parts` by paragraph/page (`LazyColumn` backed by `paragraphIndices`/`paragraphParts`) or cap preview chunks with "Load more" pagination.

#### `[P1-4]` `FilesQaController` silently auto-selects the first discovered local model (ignoring user-managed model policy and RAM fit)
- **Location:** [FilesQaController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt#L387-L393) (contrast with [ChatController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L474))
- **What actually happens:** When `localModelForRole(FILES_QA)` and `selectedLocalModelPath` are both blank, `FilesQaController` falls back to `modelManager.state.value.discoveredModels.firstOrNull(fileRole::acceptsLocalModel)` instead of asking the user to choose a model (whereas `ChatController.kt:L474` refuses to auto-pick).
- **Failure scenario / Risk:** Contradicts `PLAN.md` ("user-managed model selection removes app recommendations") and can silently load an arbitrary `WONT_FIT` multi-GB model discovered in Downloads on a 3 GB RAM device, crashing the app with OOM.
- **Minimal safe fix direction:** Remove the `discoveredModels.firstOrNull(...)` fallback at `FilesQaController.kt:L390-L392` so blank selection cleanly hits the existing `filesLocalPath.isBlank()` guidance at `L394-L409`.

#### `[P1-5]` On-device PDF OCR allocates Tesseract LSTM heap concurrently with resident local LLMs, cannot abort mid-page on Cancel, and Android 10–14 devices are blocked from all PDF reading
- **Location:** [LocalPdfTextReader.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/LocalPdfTextReader.kt#L31) & [L90-L128](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/LocalPdfTextReader.kt#L90-L128), [ocr-enabled/BuildPdfOcrEngine.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/ocr-enabled/java/com/privagpt/mobile/features/filesqa/BuildPdfOcrEngine.kt#L9-L35), [PdfOcrLimits.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/PdfOcrLimits.kt#L1-L20)
- **What actually happens:**
  1. `BuildPdfOcrEngine.open()` initializes `TessBaseAPI` (`ara+eng`, ~30–60 MB native heap) plus a `10.4 MB` `ARGB_8888` bitmap (`2.6M px`) without checking/unloading a currently loaded local GGUF/LiteRT model in `LocalModelManager`.
  2. `api.getUTF8Text()` (`L25`) is a blocking JNI call with no `api.stop()` cancellation hook; tapping Cancel (`FilesImportCoordinator.cancelImports()`) blocks until the current page finishes OCR (up to several seconds per page on Helio G81).
  3. `LocalPdfTextReader.kt:L31` hard-fails with `REQUIRES_ANDROID_15` whenever `Build.VERSION.SDK_INT < 35`, preventing Android 10–14 devices (including the documented Infinix Smart 9 Android 14 test target!) from importing even image-only PDFs via `PdfRenderer` + OCR (`PdfRenderer.render()` itself works since API 21!).
- **Failure scenario / Risk:** OOM kill on 3 GB phones when importing a scanned PDF right after a local chat; unresponsive Cancel button during heavy OCR; total PDF feature unavailability on Android 10–14.
- **Minimal safe fix direction:** Evict idle local models (or warn/unload via `LocalModelManager`) before starting Tesseract OCR, wire `coroutineContext.job.invokeOnCompletion { api.stop() }` inside `BuildPdfOcrEngine`, and optionally allow `PdfRenderer` raster+OCR on API 21–34 (or document the Android 15+ gate explicitly in all Arabic/English user docs).

#### `[P1-6]` `PrivaGptApplication.onCreate()` eagerly initializes `AppContainer` on the Main thread (even for background broadcasts/widgets), and `PrivaViewModel` constructs all 4 controllers eagerly on Main
- **Location:** [PrivaGptApplication.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/PrivaGptApplication.kt#L93-L106), [L117, L127](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/PrivaGptApplication.kt#L117-L128), [PrivaViewModel.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/ui/PrivaViewModel.kt#L41-L98)
- **What actually happens:** `PrivaGptApplication.container` is declared `by lazy`, **but `onCreate()` immediately accesses `container.appScope` at `L127`**, defeating laziness completely. Instantiating `AppContainer` synchronously executes `HardwareProfiler.profile(appContext)` on the Main thread (`L93`, reading `/proc/cpuinfo`, sticky battery intent, PowerManager) and fires `initScope` (`L97-L105`, opening Room DB, seeding tools, forcing a full `getInstalledApps(forceRefresh = true)` scan, and loading any optional embedding model) even when the OS wakes the app for a widget refresh or broadcast. Then `PrivaViewModel` eagerly constructs `ChatController`, `AgentController`, `EngineController` (which reads 6 Tink Keystore origins on Main per Pass 1/2), and `FilesQaController` on first Activity frame.
- **Failure scenario / Risk:** Slow cold start (`>1–2 s` Main-thread stalls on Helio G81), unnecessary background RAM/battery churn when widgets trigger `Application.onCreate()`, and strict-mode disk-read violations on Main.
- **Minimal safe fix direction:** Use a lightweight standalone `CoroutineScope(SupervisorJob() + Dispatchers.IO)` for the `PrivacyFirewall` audit channel in `PrivaGptApplication.onCreate()` (matching the `:core` branch at `L128`) so `AppContainer` stays truly lazy, and move `HardwareProfiler.profile()` + `EngineController.loadEngineConfig()` off the Main thread.

#### `[P1-7]` `ChatSessionState` persists up to `12 × 8,000` chars (`~192 KB` UTF-16) of drafts plus `12` retry checkpoints inside `SavedStateHandle` (Binder `TransactionTooLargeException` risk)
- **Location:** [ChatSessionState.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatSessionState.kt#L12-L83), [ChatController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L100-L101)
- **What actually happens:** `MAX_CHAT_DRAFT_COUNT = 12` and `MAX_CHAT_DRAFT_LENGTH = 8_000` allow ~192 KB of UTF-16 draft strings plus 12 serialized `ChatRetryCheckpoint` `Bundle` entries inside `SavedStateHandle`, sharing Android's ~500 KB–1 MB Binder transaction limit with all Compose `rememberSaveable` states across tabs (`MainActivity.kt:L149`).
- **Failure scenario / Risk:** Backgrounding the Activity after pasting long prompts across several chats can trigger fatal `android.os.TransactionTooLargeException` in `Activity.onSaveInstanceState()`.
- **Minimal safe fix direction:** Reduce `SavedStateHandle` draft budget (e.g., active session draft only or cap total serialized bytes `<= 32 KB`) and persist multi-session drafts in a Room column on `chat_sessions` instead of Binder state.

#### `[P1-8]` `audit_logs` grows unboundedly with zero pruning/retention policy and stores unredacted tool output & foreground package names in plaintext SQLite
- **Location:** [PrivaDao.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt#L205-L215), [PrivaEntities.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/data/db/PrivaEntities.kt#L75-L84), [PrivaDatabase.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/data/db/PrivaDatabase.kt#L122-L134)
- **What actually happens:** Unlike `PrivacyEventDao.append()` (`PrivacyEventDao.kt:L31-L38`, which atomically trims to `1,000` rows), `AuditDao.insert()` never trims old rows. `observeRecent()` returns only `LIMIT 80`, leaving all older entries permanently hidden on disk unless the user clears the entire log. Meanwhile `AuditLogEntity.detail` persists up to 260 chars of foreground package names and raw tool outputs (including Pass 2's unredacted Shizuku `tap_text` screen text) in unencrypted SQLite.
- **Failure scenario / Risk:** Unbounded SQLite growth over months and silent retention of sensitive user-screen fragments in invisible historical rows beyond row 80.
- **Minimal safe fix direction:** Convert `AuditDao.insert()` into a `@Transaction append()` trimming to a fixed cap (e.g., `500` rows, mirroring `PrivacyEventDao`), and run `PrivacyRedactor.redactText()` on `AuditLogEntity.detail` before persistence.

#### `[P1-9]` `FilesQaDocumentParser` silently truncates JSON after 400 leaf values, allocates ~40–60 MB peak transient heap on 4 MiB DOCX files, and fails to decode `&nbsp;` / uppercase `&#X...` in DOCX source paragraphs
- **Location:** [FilesQaDocumentParser.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaDocumentParser.kt#L36-L40), [L106](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaDocumentParser.kt#L106), [L121-L143](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaDocumentParser.kt#L121-L143), [L151-L179](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaDocumentParser.kt#L151-L179), [L229](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaDocumentParser.kt#L229)
- **What actually happens:**
  1. `flattenJson()` (`L229`) returns early once `out.size >= 400` without throwing or warning the user—silently dropping the tail of any JSON file with >400 fields (contradicting the fail-closed principle enforced for PDFs in `PdfTextIndexTest`).
  2. `readDocumentForIndex()` holds raw ZIP bytes (`<= 4 MiB`) + extracted `word/document.xml` string (`<= 8 MiB` UTF-8 / `16 MiB` UTF-16) + 8 chained full-string `.replace(Regex(...))` passes in `extractDocxXmlText()` + `extractDocxSourceParagraphs()`, spiking ~40–60 MB transient heap.
  3. `extractDocxSourceParagraphs()` (`L151, L161-L174`) omits `&nbsp;` decoding (leaving literal `&nbsp;` in Instant search/preview text) and checks `name.startsWith("#x")` case-sensitively with a lowercase-only regex, leaving uppercase `&#X0627;` unescaped.
- **Failure scenario / Risk:** False "not found" answers on medium JSON files; GC thrashing/OOM on 3 GB phones for large `.docx` files; mangled HTML entities in DOCX source previews and exact-quote verification.
- **Minimal safe fix direction:** Surface a truncation warning or fail closed above the JSON leaf cap; parse `word/document.xml` with `XmlPullParser` in a single streaming pass (eliminating full-string regex copies and fixing entity decoding automatically).

#### `[P1-10]` Re-importing an unchanged PDF always creates a duplicate `rag_documents` entry, and `FilesImportCoordinator.cancelImports()` does not cancel `addNote()` jobs
- **Location:** [FilesImportCoordinator.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesImportCoordinator.kt#L30-L32) & [L91-L93](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesImportCoordinator.kt#L91-L93), [HybridRagStore.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/ai/rag/HybridRagStore.kt#L306)
- **What actually happens:** `FilesImportCoordinator.importUri()` passes `restoreLegacyInPlace = true` to `ragStore.indexDocument()`, but `HybridRagStore.kt:L306` checks `if (restoreLegacyInPlace && sourcePages == null)`. Because PDFs always supply non-null `sourcePages`, re-importing the same PDF never deduplicates and always inserts a duplicate `rag_documents` row (and duplicates all chunks/source parts). Separately, `addNote()` launches on `scope` without tracking the `Job` in `uriJobs`, so `cancelImports()` cannot cancel in-flight note indexing.
- **Failure scenario / Risk:** Users who re-pick a PDF (e.g., after installing OCR models) accumulate duplicate documents and double SQLite storage; duplicate citations clutter the Files library.
- **Minimal safe fix direction:** Deduplicate by `(sourceUri, expectedChunks, sourceParts)` even when `sourcePages != null` (or prompt to replace existing `sourceUri`), and track `addNote` jobs alongside `uriJobs` in `cancelImports()`.

---

### P2 — Medium / Polish / Maintainability / Edge Cases

#### `[P2-1]` Personal Memory turns taint only the `ASSISTANT` row, leaving the preceding `USER` prompt orphaned in local automatic history
- **Location:** [ChatController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L514-L539) & [L862](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L862), [StoredChatAttachment.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/StoredChatAttachment.kt#L115-L119)
- **What actually happens:** `markLocalMemoryReply()` updates `modeLabel = 'Local · Personal memory'` on `assistantMsgId` only. On subsequent local turns (`externalRoute = false`), `boundedChatHistory()` skips the tainted assistant row (`L118`) but retains its preceding `userMsgId`, producing consecutive `USER` turns with a missing assistant answer. (Cloud routes are unaffected because `cloudEligibleHistory` filters non-cloud `modeLabel`s.)
- **Failure scenario / Risk:** Degraded local conversation coherence (unanswered user prompts sent to small 1.5B–3B local LLMs).
- **Minimal safe fix direction:** Either stamp `userMsgId` alongside `assistantMsgId` or skip a `USER` turn in `boundedChatHistory` when its immediately following `ASSISTANT` row is `TAINTED_REPLY_MODE`.

#### `[P2-2]` `clearCurrentChatMessages()` leaves orphaned empty `chat_sessions` rows, and `ChatSessionStore.appendApprovalOutcome()` loads the entire session into RAM
- **Location:** [PrivaDao.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt#L219), [ChatController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L310-L325), [ChatSessionStore.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatSessionStore.kt#L19)
- **What actually happens:** `observeSessions()` hides empty sessions (`WHERE EXISTS (SELECT 1 FROM chat_messages ...)`), so `clearCurrentChatMessages()` leaves an unreachable `chat_sessions` row in SQLite forever. Meanwhile, `ChatSessionStore.appendApprovalOutcome()` calls `dao.getMessagesOnce(sessionId).firstOrNull { it.id == messageId ... }`, loading every message of a long session into RAM to look up one row by primary key.
- **Failure scenario / Risk:** Gradual orphaned-session accumulation and unnecessary memory allocation on approval clicks in long chats.
- **Minimal safe fix direction:** Delete empty sessions on clear/startup sweep, and add `@Query("SELECT * FROM chat_messages WHERE id = :id AND sessionId = :sessionId LIMIT 1")` to `ChatDao`.

#### `[P2-3]` Deleting a non-active chat session leaves pending tool approval jobs/cards alive, and local-only Chat toggle states can appear stale after Engine mode switches
- **Location:** [ChatController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L223-L240) & [L294-L303](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L294-L303)
- **What actually happens:** `deleteChatSession(sessionId)` deletes the DB row without cancelling `approvalJobs` or pruning `_pendingApprovals` for that `sessionId` when it wasn't the active session. Also, `_useLocalRollingHistory` and `_useLocalChatMemory` only check `keyStore.activeAiMode` when toggled; switching `activeAiMode` later in Settings leaves the toggle visually `true` (execution is still safely blocked by `LocalRollingHistory.allowed` / `ChatMemoryPolicy.eligible`).
- **Failure scenario / Risk:** Stale approval UI or misleading active toggle chips in Chat.
- **Minimal safe fix direction:** Cancel/remove approvals matching `sessionId` in `deleteChatSession`, and derive effective toggle display from `(optIn && modeAllows)`.

#### `[P2-4]` `FilesQaController` outer catch block reports `keyStore.apiModel` even during `FilesQaMode.OFFLINE` failures
- **Location:** [FilesQaController.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt#L521-L530)
- **What actually happens:** Line `528` unconditionally passes `model = keyStore.apiModel` to `ChatErrorFormatter.formatProviderError(...)` even when `mode == FilesQaMode.OFFLINE` (unlike `AiStreamEvent.Error` at `L494-L498` which properly distinguishes local vs cloud model labels).
- **Failure scenario / Risk:** Confusing error banner showing a cloud model name (e.g., `gpt-4o-mini` / `gemini`) during an offline local failure, making users suspect an unintended cloud call.
- **Minimal safe fix direction:** Reuse the `activeModelLabel` ternary from `L494-L498` in the outer `catch` block at `L528`.

#### `[P2-5]` Privacy audit & vault UX/reliability gaps: `DROP_OLDEST` channel drops bursts, `PrivacyCenterScreen` omits timestamps & clear confirmation, `PersonalMemoryVaultScreen` lacks Clear All
- **Location:** [PrivaGptApplication.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/PrivaGptApplication.kt#L125-L138), [PrivacyCenterScreen.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/privacy/PrivacyCenterScreen.kt#L74) & [L87-L93](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/privacy/PrivacyCenterScreen.kt#L87-L93), [PersonalMemoryVaultScreen.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/memory/PersonalMemoryVaultScreen.kt#L36-L169)
- **What actually happens:** (1) `Channel(64, DROP_OLDEST)` drops privacy traces silently if >64 events fire before Room initializes; (2) `PrivacyCenterScreen` clears all privacy events immediately on single tap without a confirmation dialog and never formats/renders `row.timestampMs`; (3) `PersonalMemoryVaultScreen` forces users to delete up to 100 facts one by one with no "Delete All" action.
- **Failure scenario / Risk:** Lost audit records under bursty network/firewall activity, accidental one-tap audit log wipe, and tedious vault teardown.
- **Minimal safe fix direction:** Increase channel capacity (e.g., `256`), display formatted `timestampMs` + confirm dialog on `PrivacyCenterScreen`, and add a confirmed "Clear all" button + `@Query("DELETE FROM personal_memory_facts")` in `PersonalMemoryDao`.

#### `[P2-6]` `ToolDao.getEnabledOnce()` SQL sort order (`ORDER BY kind ASC, id ASC`) confirms Pass 2's Entry-tier tool starvation
- **Location:** [PrivaDao.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt#L17-L18)
- **What actually happens:** `"BUILTIN"` sorts alphabetically before `"INTENT_URI"` and `"SHELL_TEMPLATE"`, and `id ASC` fixes the order to seed insertion order—so `getEnabledOnce().take(profile.maxActiveTools)` on Entry-tier devices always returns only the first seeded built-ins (`tap_text`, `browser_search`), starving all other tools.
- **Failure scenario / Risk:** Confirmed cross-pass root cause for Pass 2's Entry-tier tool truncation.
- **Minimal safe fix direction:** Rank tools by relevance to the user prompt before applying `take(profile.maxActiveTools)` rather than taking raw SQL `id ASC` order.

#### `[P2-7]` `MainActivity` Dashboard tab omits `SaveableStateProvider`, mixes `tr()` vs `stringResource()` on nav labels, and hardcodes tab indices `0` and `2`
- **Location:** [MainActivity.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/MainActivity.kt#L149-L156), [L288, L304](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/MainActivity.kt#L288-L304), [L328-L332](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/MainActivity.kt#L328-L332)
- **What actually happens:** `PrivaOverviewScreen` (`else ->` branch at `L328`) is the only tab not wrapped in `tabState.SaveableStateProvider("dashboard")`, resetting scroll position on every tab switch. Navigation labels mix `tr("الرئيسية", "Home")` / `tr("الإعدادات", "Settings")` with `stringResource(R.string.nav_*)` for the other 3 tabs. Callbacks hardcode `selectedTab = 0` (`L288`) and `selectedTab = 2` (`L304`) instead of `PRIVA_CHAT_TAB` / `PRIVA_FILES_TAB`.
- **Failure scenario / Risk:** Lost Dashboard scroll state; potential bilingual label mismatch if `AppLocale` and Android `Configuration` drift; fragile tab IDs.
- **Minimal safe fix direction:** Wrap `PrivaOverviewScreen` in `tabState.SaveableStateProvider("dashboard")`, unify all 5 tab labels on `stringResource(...)` (or `tr(...)`), and use `PRIVA_CHAT_TAB`/`PRIVA_FILES_TAB` constants.

#### `[P2-8]` `PdfOcrModels.installedLanguageString()` re-hashes 5.5 MB of `.traineddata` files via SHA-256 on every OCR-eligible PDF import
- **Location:** [PdfOcrModels.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/PdfOcrModels.kt#L66-L88), [LocalPdfTextReader.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/LocalPdfTextReader.kt#L103)
- **What actually happens:** Every time a PDF hits `needsPdfBodyOcr()`, `installedLanguageString()` reads and SHA-256-hashes both `ara.traineddata` (`1.43 MB`) and `eng.traineddata` (`4.11 MB`) from disk synchronously inside the import coroutine.
- **Failure scenario / Risk:** Minor extra flash I/O and ~150–300 ms latency per scanned PDF import on eMMC budget phones (good integrity check, just uncached across imports in the same process).
- **Minimal safe fix direction:** Cache verified `(lastModified, length, sha256)` in memory per process and re-hash only if file metadata changes.

#### `[P2-9]` Room migrations `1→2→3→4→5` match exported `app/schemas/` statically, but have zero automated `MigrationTestHelper` instrumented tests
- **Location:** [PrivaDatabase.kt](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/data/db/PrivaDatabase.kt#L42-L120), [1.json](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/schemas/com.privagpt.mobile.data.db.PrivaDatabase/1.json)–[5.json](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/schemas/com.privagpt.mobile.data.db.PrivaDatabase/5.json)
- **What actually happens:** Static line-by-line verification confirms `MIGRATION_1_2` (`chat_sessions`, `chat_messages`, index), `MIGRATION_2_3` (`rag_source_parts`), `MIGRATION_3_4` (`hasImageAttachment DEFAULT 0`, `sourcePage`, `sourceParagraphIndex`, `privacy_events`, `personal_memory_facts`), and `MIGRATION_4_5` (`documentAttachmentName`) match `1.json`–`5.json` accurately, and `fallbackToDestructiveMigration()` is rightly omitted. However, zero Room migration tests exist to execute these SQL paths on real Android SQLite.
- **Failure scenario / Risk:** Any future schema change (`v6`) or subtle SQLite PRAGMA/trigger interaction on older Android versions would crash upgrading users with `IllegalStateException: Migration didn't properly handle...`.
- **Minimal safe fix direction:** Add `PrivaDatabaseMigrationTest` using Room's `MigrationTestHelper` under `app/src/androidTest/` testing `1→5` stepwise and direct jumps.

---

## 4. Test Coverage Gaps

### Existing Tests Audited (`28` JVM unit tests; `0` instrumented Android tests)
- **`features/chat/` (`11` tests):** `AiAppLaunchOnlyTest`, `ChatDocumentTest`, `ChatErrorFormatterTest`, `ChatSessionPolicyTest`, `ChatSetupPolicyTest`, `ChatSourceEncodingTest`, `ChatUserHandoffTest`, `ChatWebEvidenceTest`, `CloudHistoryBoundaryTest`, `LocalRollingHistoryTest`, `StoredChatAttachmentTest`. Strong pure-policy coverage for history boundaries, retry gates, document JSON quoting, and UTF-8 mojibake guards.
- **`features/filesqa/` (`11` tests):** `BilingualFilesQaEvaluationTest` (40 EN/AR cases via `InMemoryRagDao`), `ChatDocumentScopeTest`, `FilesQaDocumentParserTest`, `FilesQaDuplicateEvidenceTest`, `FilesQaEvidenceTest`, `FilesQaExcerptWindowTest`, `FilesQaNumericSearchTest`, `PdfOcrPolicyTest`, `PdfOcrTextPolicyTest`, `PdfTextIndexTest`, `RagEvaluationHarnessTest`.
- **`ai/rag/` (`2` tests):** `HybridRagMathAndExtractionTest`, `RagOverviewAndStopWordsTest`.
- **`features/memory/` (`3` tests):** `ChatMemoryPolicyTest`, `PersonalMemoryDaoPolicyTest` (in-memory fake), `PersonalMemoryPolicyTest`.
- **Root (`1` test):** `AppLandingTest`.

### Critical Untested Production Paths
1. **Zero tests for `ChatController.kt` (1,375 lines):** Streaming flushes, `isActionPrompt` suppression of memory/rolling/streaming, tool-approval execution path (`SHELL_TEMPLATE` bypass `[P0-3]`), session-switch rollback, and `markLocalMemoryReply` race guards are completely untested.
2. **Zero tests for `FilesQaController.kt` (598 lines) & `FilesImportCoordinator.kt` (160 lines):** `FilesQaMode.ONLINE` missing cloud pin (`[P0-1]`), silent unselected-model auto-pick (`[P1-4]`), `openDocumentPreview` memory profile (`[P1-3]`), and PDF duplicate re-import (`[P1-10]`) have zero test coverage.
3. **Zero real SQLite / Room FTS4 tests (`PrivaDatabase`, `PrivaDao`, `PrivacyEventDao`):** Every RAG test uses `InMemoryRagDao` with Kotlin `String.contains()`, hiding `[P0-2]` (FTS4 `simple` tokenizer Arabic breakage) and leaving `MIGRATION_1_2`..`MIGRATION_4_5` (`[P2-9]`), `enableMultiInstanceInvalidation()`, `RAG_FTS_RANK` `GLOB` SQL, and `ChatDao.updateMessage()` taint-preservation `CASE` SQL untested against real SQLite.
4. **Zero tests for `LocalPdfTextReader.kt`, `BuildPdfOcrEngine.kt`, `ChatDocumentReader.kt`, `ChatImageAttachment.kt`:** Android 15 `PdfRenderer`, Tesseract OCR cancellation/OOM behavior, and JPEG downscaling have no instrumented tests.
5. **Zero tests for `PrivaGptApplication.kt`, `MainActivity.kt`, `PrivaViewModel.kt`, `PrivacyCenterScreen.kt`, `PersonalMemoryVaultScreen.kt`:** Multi-process `PrivacyFirewall` audit channel, cold-start main-thread work, `SavedStateHandle` size under large drafts, and external `onNewIntent` tab routing are untested.

---

## 5. Top "Must-Read" Excerpts for Deep Review

1. **[FilesQaController.kt:L443-L464](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt#L443-L464)** — `FilesQaMode.ONLINE` dispatching local file excerpts to `CloudOpenAiProvider` with no `expectedCloudBaseUrl`, `expectedCloudModel`, or Cloud Disclosure (`[P0-1]`).
2. **[PrivaDao.kt:L146-L196](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt#L146-L196)** & **[5.json:L271-L295](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/schemas/com.privagpt.mobile.data.db.PrivaDatabase/5.json#L271-L295)** — Real FTS4 `simple` tokenizer SQL vs. `InMemoryRagDao` substring fake (`[P0-2]`).
3. **[ChatController.kt:L942-L976](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L942-L976)** — Chat tool auto-execution gate missing `ToolKind.SHELL_TEMPLATE` / `INTENT_URI` protection (`[P0-3]`).
4. **[ChatController.kt:L491-L498, L795-L812, L876-L915](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt#L491-L498)** — `isActionPrompt` cascade suppressing Personal Memory, Rolling History, and live token streaming, plus missing `expectedCloudModel` on non-document cloud chat (`[P1-1]`, `[P1-2]`).
5. **[HybridRagStore.kt:L283-L288, L522-L526, L574-L582](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/ai/rag/HybridRagStore.kt#L574-L582)** — Optional `LlamaBridge` embedding lifecycle outside `inferenceMutex` and silent dimension-mismatch zeroing (`[P0-4]`).
6. **[FilesQaController.kt:L194-L211, L387-L394](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt#L194-L211)** — Unbounded 500k-char full-document preview and silent unselected-model auto-pick (`[P1-3]`, `[P1-4]`).
7. **[LocalPdfTextReader.kt:L28-L35, L90-L128](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/features/filesqa/LocalPdfTextReader.kt#L90-L128)** & **[BuildPdfOcrEngine.kt:L9-L35](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/ocr-enabled/java/com/privagpt/mobile/features/filesqa/BuildPdfOcrEngine.kt#L9-L35)** — Android 15 hard gate (`SDK_INT < 35`), Tesseract heap coexistence, and non-cancellable `getUTF8Text()` (`[P1-5]`).
8. **[PrivaGptApplication.kt:L93-L142](file:///c:/Users/mahmoud/Desktop/study/AI/PrivaGPT/app/src/main/java/com/privagpt/mobile/PrivaGptApplication.kt#L93-L142)** — Defeated `lazy AppContainer` in `onCreate()`, Main-thread `HardwareProfiler`, and `Channel(64, DROP_OLDEST)` privacy trace persistence (`[P1-6]`, `[P2-5]`).

---

## 6. Documentation & Changelog Delta Notes (`PLAN.md`, `README.md`, `START-HERE-AR.md`)

- **User-Managed Model Selection (`PLAN.md:21`, `README.md:39`):** Docs state model selection is strictly user-managed with no app auto-picks. `ChatController.kt:L474` honors this, **but `FilesQaController.kt:L388-L393` still auto-picks the first discovered model (`[P1-4]`)**.
- **Cloud Disclosure & Destination Pinning (`PLAN.md:31`, `README.md:36`):** Docs emphasize explicit Cloud Disclosure before sending data externally. `ChatController` enforces destination+model pinning for `ChatDocument`, **but `FilesQaMode.ONLINE` (`FilesQaController.kt:L449-L463`) sends local file excerpts with neither disclosure check nor origin/model pins (`[P0-1]`)**.
- **PDF Reading & OCR Requirements (`README.md:11`, `PLAN.md:47-51`):** `README.md:11` accurately notes PDF reading requires **Android 15+ (API 35)** (`LocalPdfTextReader.kt:L31`), and `ocr-enabled` vs `ocr-disabled` matches `PLAN.md`. However, `START-HERE-AR.md` and graduation-defense device notes targeting **Android 14 (Infinix Smart 9)** should explicitly flag that PDF import (even scanned OCR PDFs) is completely disabled on Android 14 (`REQUIRES_ANDROID_15`).
- **Offline Bilingual Files Q&A Claim (`README.md:38`, `PLAN.md:45-46`):** While `BilingualFilesQaEvaluationTest` passes 40 EN/AR cases against `InMemoryRagDao`, real Android Room uses FTS4 `simple` (`[P0-2]`), so Arabic punctuation/diacritics/prefix recall in live SQLite is weaker than the JVM benchmark implies.
- **Exact Arabic UI Labels Preserved (per `AGENTS.md` Rule 10):**
  - Navigation tabs (`MainActivity.kt:L150-L156`): `"الرئيسية"` (Home), `"الإعدادات"` (Settings), plus `R.string.nav_*` for Chat, Assistant, Files.
  - Chat memory/status banners (`ChatController.kt`): `"جارٍ تجهيز السياق..."`, `"🌐 جارٍ البحث في الويب..."`, `"جارٍ التوليد..."`, `"فعّل خزنة الذاكرة من الإعدادات أو أوقف استخدامها في المحادثة. لم يُرسل الطلب."`, `"لم يُرسل الطلب لأن إعداد الذاكرة أو وضع المحرك تغيّر. أرسله مجددًا."`.
  - Files Q&A abstention (`FilesQaController.kt:L474`): `"لم أقدر أوثّق إجابة من المقاطع المحددة. راجع المصادر أو جرّب البحث في النص."`.
  - AI App Launch-Only triggers (`AiAppLaunchOnlyTest.kt`): `"افتح شات جي بي تي"`, `"افتح تطبيق شات جي بي تي"`, `"افتح جيميناي"`, `"ممكن افتح جيميني؟"`.
