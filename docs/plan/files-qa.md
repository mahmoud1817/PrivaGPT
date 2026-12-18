# Files Q&A and retrieval

## Current State & Verified Issues

- `ملفاتي` offers Search (`بحث في النص`), Offline AI (`ذكاء محلي`) and Online AI (`ذكاء سحابي`). Search extracts text without a model. Generated modes show the answer first with expandable excerpts and a files-only citation prompt. Weak or absent evidence short-circuits generation with `المعلومة غير موجودة في الملفات المحددة.`
- `مصادر الإجابة` supports filename search, preview, confirmed removal and explicit scope. All files includes future imports. Empty or stale selection never widens to All. In-memory answer history captures mode, scope, excerpts and timing, deduplicates by question/mode/scope, and restores the prior layout without changing the next-question mode. Removal invalidates history using that source.
- UTF-8 text (including Markdown, delimited text and markup) and readable DOCX import through a bounded 4 MiB parser with bounded archive expansion. The index is an app-private copy. Room writes the document/chunks in a transaction. Controller indexing uses a shared mutex. Text PDF and optional scanned/mixed OCR are supported on Android 15+; see [OCR bounds](offline-pdf-ocr.md).
- The [post-Astra source](astra-followup.md) ranks scoped FTS4 hits by phrase and word overlap before limiting candidate IDs, then loads only shortlisted vectors. Preview 1.0.8 adds Arabic bare stems to shortlist queries and uses SQL rank as a capped 0.13 bonus in the final ordering alongside cosine and normalized whole-word content/title signals, not as a priority tier. The shortlist is still approximate. Newly indexed text/DOCX/PDF records retain an original-paragraph pointer. Direct text search remains separate. Ranking filters scores at >0.08. The separate grounding check accepts overview hits, term matches or high scores (0.28 without meaningful terms, 0.34 otherwise). Default hashed embeddings are 128-dimensional with Arabic normalization. Optional native embeddings exist. 380-character chunks overlap by 60. Conversation/temporal filler such as `هنا`, `ايه`, `اليوم`, `الآن` and `current` is excluded from lexical grounding. Numeric extraction needs a matching term.
- The saved JVM run includes the 40-question (20 AR/20 EN) scoped conflict and abstention corpus. Live model answer and citation quality still need evaluation. Offline can discover a GGUF when no path is selected.

## Exact File Scope

- `app/src/main/java/com/privagpt/mobile/ui/screens/FilesQaScreen.kt`
- `app/src/main/java/com/privagpt/mobile/ui/screens/FileLibrarySheet.kt`
- `app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt`
- `app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaDocumentParser.kt`
- `app/src/main/java/com/privagpt/mobile/ai/rag/HybridRagStore.kt`
- `app/src/main/java/com/privagpt/mobile/ai/orchestrator/PrivaAgentOrchestrator.kt`
- `app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt`
- `app/src/main/java/com/privagpt/mobile/data/db/PrivaDatabase.kt`
- `app/src/main/java/com/privagpt/mobile/data/db/PrivaEntities.kt`
- `app/schemas/com.privagpt.mobile.data.db.PrivaDatabase/1.json`
- `app/schemas/com.privagpt.mobile.data.db.PrivaDatabase/2.json`
- `app/src/test/java/com/privagpt/mobile/features/filesqa/FilesQaDocumentParserTest.kt`
- `app/src/test/java/com/privagpt/mobile/features/filesqa/BilingualFilesQaEvaluationTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/rag/HybridRagMathAndExtractionTest.kt`
- `app/src/test/java/com/privagpt/mobile/ai/rag/RagOverviewAndStopWordsTest.kt`

## Execution Checklist

- [x] Dedicated scoped Search and explicit provider modes with excerpts, abstention and scoped answer history.
- [x] Bounded transactional import and cached retrieval, with stored bilingual JVM evidence.
- [ ] [Heavy] On device score Offline/Online answers against a pinned bilingual corpus. Report correct answers, correct abstentions and supported citations separately. Require zero out-of-scope excerpts and inspect every unsupported claim.
- [ ] [Heavy] Exercise interrupted imports, storage exhaustion, v1-to-v2 data migration and simultaneous Chat/Files/voice model use. Check that a failed import leaves no partial index.
- [ ] [Fast] Record cold/warm retrieval timing and confirm source selection, empty/stale scopes, All, preview, removal cancellation and history in RTL and LTR.

## Handoff Notes

Start model-free with the sample budget (45,000 EGP) and a second note `Travel.txt` with `Travel budget is 900 EGP.`. Ask the same budget question under each scope, reopen history, then ask for an absent fact such as `ما هي عاصمة البرازيل؟`. The 7 Dec Arabic screenshots are in [evidence](../evidence/). The old <5 ms retrieval / <10 ms Search and <1 s Cloud figures were proposed targets.

## Stabilization handoff, 8 Dec 2026

- [x] Overview requests tell the model to infer a bounded topic from actual selected excerpts. An exact abstention or empty answer is no longer marked grounded in the result/history. Retrieval scope and explicit offline/cloud separation are unchanged.
- [x] Files displays the active model. In Offline AI the chooser changes the shared local model; Online AI links to the configured engine/model controls rather than inventing a provider model list.
- [ ] Verify Arabic and English overview, genuinely absent facts, selected-document scoping, app-global model selection and cloud setup on a device. Do not claim the original private course document was tested.

## Preview 1.0.2: separate text search from AI retrieval
Text Search runs scoped word/phrase search without model or network, reports the
total matching excerpts, and allows paging (12 per page). Results are excerpts,
not raw occurrence counts. AI modes still separately use the best four references
as a context budget.

## Full-paragraph text results (pending explicit release)

- Plain text search returns each matching source paragraph once, with its original
  start and end and any internal line breaks. DOCX uses Word paragraph boundaries
  rather than splitting on a soft line break. The count is matching paragraphs,
  not word occurrences. Paging remains separate from the AI modes' four-reference budget.
- Room v3 adds a local, cascading source-parts table without replacing v2 documents,
  messages, or AI excerpts. Storage parts are rejoined without clipping when displayed.
- Older imports contain only excerpts. Re-select the original from Import. When
  the source URI and legacy chunk contents both match, attach the full paragraphs
  to the existing document; a changed or unrecognized source imports as a new
  document without deleting the old one. The UI labels legacy excerpts honestly.
- Verify a Word paragraph longer than 380 characters with Arabic text and a soft
  break, both fresh and after an upgrade/re-import. Check both ends of the result,
  an adjacent nonmatching paragraph, source scoping, and an unchanged AI answer
  evidence budget. Test with synthetic text, not the private course document.

Verification on 9 Dec 2026: Debug Kotlin compiled and all 281 JVM tests passed
(90 suites). KSP exported Room schema v3; the prior table definitions are unchanged.
The SQLite migration fixture preserved indexed records and verified cascading
deletion of paragraph parts. Honor installation and on-device upgrade were not
tested. No APK was assembled or released.

## Review follow-up — 10 Dec 2026
The auxiliary FTS candidate budget for selected-file AI queries is now applied after filtering by document ID, rather than globally. Unselected matches no longer consume that budget. The offline paragraph browser is unchanged. Added a bilingual-suite regression with unrelated matching documents; checked the actual FTS4 SQL against exported schema fixtures. The next scaling step is to avoid loading all vectors and sorting all paragraphs before displaying the first page; no measured Android timings are claimed.

## Codex audit follow-up — 11 Dec 2026 (source only)

- [x] Replace the previous nonempty-answer heuristic. Local/cloud file Q&A offers
  numbered excerpts from the scoped candidates. The response must be one verbatim
  quote under the correct source ID; only present the verified quote and its actual
  source when it matches. Otherwise show **مفيش إجابة موثّقة من المقاطع المحددة** and
  keep candidate excerpts available for review. No unverified token stream or
  unsupported answer is rendered. A label confirms a text match, not semantic truth.
- The safeguard intentionally favors source-faithful quotes over generated
  summaries. For overview questions the model selects a representative quote.
  Existing **بحث في النص** is unchanged and still supports full paragraphs.
- Exact scope added: `features/filesqa/FilesQaController.kt`,
  `features/filesqa/FilesQaEvidence.kt`, `ui/screens/FilesQaScreen.kt`,
  and `FilesQaEvidenceTest.kt`.
- [ ] On the demo phone, import two small Arabic/English synthetic documents with
  conflicting marker values. Test selected-document scope, a matching quote, a
  question with no answer, original paragraph navigation, and live local/cloud
  engines. No model accuracy or phone inference is inferred from JVM tests.

### إيقاف السؤال دون إيقاف الشات
إيقاف Files Q&A يلغي عمل الملف الحالي فقط ولا يرسل native cancel عام لمحرك GGUF. القبول على الجهاز: ابدأ توليدًا محليًا في الشات، شغّل سؤال ملفات ينتظر المحرك، أوقف سؤال الملفات وتحقق أن الشات يكمل. كرر مع Files Q&A وهو مالك المحرك للتحقق من إنهاء البث وعدم كتابة نتيجة قديمة.

## Evidence window follow-up — source only, not part of Preview 1.0.8

- Reproduced loss at the fixed 320-character prefix on the exact 1.0.8 archive. Select an original contiguous excerpt by query-term coverage and proximity, keep the original route caps (2×320 local, 3×550 cloud), and show the number actually offered. Keep source indexes stable and retain the strict literal-quote check.
- Host: 7 JUnit tests across FilesQaExcerptWindowTest and FilesQaEvidenceTest, including Arabic late evidence and source identity. Existing FTS4 host regression also passed. Android compilation, full provider request, live model, and Honor acceptance not run. No APK.
- Separate unresolved failure: the actual FTS4 shortlist excludes the answer at position 41 behind 40 repeated tied passages; ranks 3–4 are still not offered locally when the two-excerpt cap applies. The next scoped action is a bounded duplicate/diversity shortlist regression without widening file scope.

### Source-only Astra 6.3 follow-up: duplicate candidate starvation

- The 32-row cap used by Files Q&A (`topK=4`) applied to rows, not distinct text. Forty equally ranked copies could exclude an answer before Kotlin saw it.
- FTS4 now applies the same scope first, groups exact text (binary comparison), and keeps the lowest matching chunk ID as a real citation. Across query batches the Kotlin merge keeps one copy, and a final AI Q&A guard prevents fallback samples from repeating it. Similar but non-identical passages are not merged. Stored rows, source paragraphs, the Instant text browser and request budgets are unchanged. No schema migration or re-import.
- Host SQLite checked first, middle and last answers, all 2,049 candidate-set rows in a large duplicate fixture, excluded conflicts and citation changes on deselection. Focused JVM suite: 18 tests across five classes. In a separate host bridge, two rows returned by actual production FTS SQL fed the Kotlin reranker and capped Local-style excerpts; the correct Arabic quote after character 320 retained the paragraph 41/page 14 reference. This used synthetic text and an injected DAO response, not a running Android controller, provider or Room database.
- Next: run Android/Room with old indexes and realistic collections. Cross-script digits, close-but-not-identical duplicates, and Local-to-cloud isolation are separate issues. No APK was built.
