# WO-03 — Local AI Concurrency, Memory Safety, Speech Offline Guard & Arabic SQLite FTS4

## 1. Goal & Risk Summary
Fix `LocalLlmEngine.streamGenerate()`'s unreachable `awaitClose` cancellation (preventing `inferenceMutex` native deadlocks), preserve `contextBlock` + `compactLocalToolsBlock` alongside `LocalChatContext` on GGUF and LiteRT, prevent LiteRT CPU cancel timeouts from permanently bricking GGUF models, enable Android 14–16 `onTrimMemory` eviction on 3 GB phones, serialize `HybridRagStore` native embeddings with safe mixed-dimension fallback, fix real SQLite FTS4 Arabic retrieval (`unicode61` + normalized `searchContent` + Room `v5 → v6` migration), block `SpeechToTextEngine` silent cloud audio uploads in `LOCAL_GGUF` mode, and fix `SubtitleFileEngine` passing chat model IDs to `/audio/transcriptions`.
**Primary Risk:** Breaking Room schema validation (`RoomOpenHelper.onValidateSchema`) or existing `check_room_migrations.py` / `check_ranked_fts.py` assertions during the `v5 → v6` FTS4 upgrade. Execute `:app:compileDebugKotlin` first so KSP generates `6.json`, copy the exact `createSql` and 4 trigger definitions from `6.json` into `MIGRATION_5_6`, and verify directly against real Python `sqlite3`.

---

## 2. Exact Files to Modify
1. `app/src/main/java/com/privagpt/mobile/ai/local/LocalLlmEngine.kt` (`L58–L75`, `L175–L238` — `activeGenerationToken`, `streamGenerate`, `cancelGeneration`)
2. `app/src/main/java/com/privagpt/mobile/ai/local/LocalChatContext.kt` (`L32–L48` — `combineLocalAndOrdinaryContext`, `ggufInputContext`)
3. `app/src/main/java/com/privagpt/mobile/ai/local/LiteRtPromptPolicy.kt` (`L9–L18` — `liteRtInput`)
4. `app/src/main/java/com/privagpt/mobile/ai/local/LiteRtLocalRuntime.kt` (`L43–L52`, `L236–L258` — `checkLiteRtHealthy`, cancellation drain timeout)
5. `app/src/main/java/com/privagpt/mobile/ai/local/LocalModelManager.kt` (`L300–L352`, `L485–L500`, `L580–L652`, `L723–L746` — LiteRT-scoped poison check, `newLiteRtInitialized` rollback, `gguf-saf` cleanup, Android 14–16 `onTrimMemory`)
6. `app/src/main/java/com/privagpt/mobile/ai/rag/HybridRagStore.kt` (`L107–L112`, `L276–L356`, `L480–L535`, `L574–L583` — `buildFtsSearchContent`, `rankedFtsTokens`, `embedMutex`, 3 GB guard & n-gram fallback)
7. `app/src/main/java/com/privagpt/mobile/data/db/PrivaEntities.kt` (`L54–L64`, `L82–L87` — `RagChunkEntity.searchContent`, `RagChunkFtsEntity` `TOKENIZER_UNICODE61`)
8. `app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt` (`L39–L59` — `RAG_FTS_RANK` `searchContent` fallback terms)
9. `app/src/main/java/com/privagpt/mobile/data/db/PrivaDatabase.kt` (`L28`, `L116–L135` + KSP-exported `app/schemas/com.privagpt.mobile.data.db.PrivaDatabase/6.json` — `version = 6`, `MIGRATION_5_6`)
10. `app/src/main/java/com/privagpt/mobile/ai/speech/SpeechToTextEngine.kt` (`L65–L108` — `transcribe` offline mode & firewall guard)
11. `app/src/main/java/com/privagpt/mobile/features/livesub/SubtitleFileEngine.kt` (`L79–L90` — `SubtitleInference.transcribe` `SubtitleBackend.API`)

---

## 3. Do-Not-Touch Guardrails
- **Do NOT** bump `versionCode` or `versionName` in `app/build.gradle.kts` (`PrivaDatabase` `version = 6` is internal Room SQLite schema version ONLY).
- **Do NOT** modify or delete historical Room schema files `1.json` through `5.json` under `app/schemas/`.
- **Do NOT** relax `ChatMemoryPolicy.eligible()` in `features/memory/ChatMemoryContext.kt` (Personal Memory Vault must remain isolated from external RAG/web/cloud paths).
- **Do NOT** change canonical lock ordering (`inferenceMutex` → `modelMutex`) enforced by `LocalModelReleaseLocks.kt`.
- **Do NOT** edit `AuditDao` in `PrivaDao.kt` (already updated in **WO-02**; touch only `RAG_FTS_RANK` at `L39–L59`).

---

## 4. Surgical Specification per Fix

### Fix 3.1 — `LocalLlmEngine` Coroutine-Cancellation Hook & Guarded `cancelGeneration()` (`P1-P0-1`, `P1-P1-7`)
- **Before:** `LlamaBridge.generate[Json]StreamWithContext(...)` blocks the `callbackFlow` body synchronously (`L196–L209`), and `finally` (`L215–L218`) zeroes `myGenerationToken` before `awaitClose` (`L226`) is ever reached. Timeout/collector cancellation leaves native C++ burning CPU while holding `inferenceMutex`. Meanwhile, `cancelGeneration()` (`L233`) calls `LlamaBridge.nativeCancelGenerate()` with no token ownership check.
- **After:**
  ```kotlin
  // Field on LocalLlmEngine:
  private val activeGenerationToken = AtomicLong(0L)

  // Inside withInferenceLock { ... }:
  val token = generationGuard.begin()
  myGenerationToken.set(token)
  activeGenerationToken.set(token)
  val completionHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
      if (cause != null && !liteRt) {
          val owned = myGenerationToken.getAndSet(0L)
          activeGenerationToken.compareAndSet(token, 0L)
          generationGuard.cancelIfOwner(owned) {
              runCatching { LlamaBridge.nativeCancelGenerate() }
          }
      }
  }
  try {
      // ... resetContextBeforeRun + LiteRT / LlamaBridge.generate[Json]StreamWithContext ...
      if (doneSignal.compareAndSet(false, true)) emitCompleted()
  } finally {
      completionHandle?.dispose()
      generationGuard.end(token)
      myGenerationToken.compareAndSet(token, 0L)
      activeGenerationToken.compareAndSet(token, 0L)
  }

  fun cancelGeneration() {
      if (modelManager.state.value.loadedFormat == LocalModelFormat.GGUF) {
          generationGuard.cancelIfOwner(activeGenerationToken.getAndSet(0L)) {
              runCatching { LlamaBridge.nativeCancelGenerate() }
          }
      }
  }
  ```

### Fix 3.2 — Shared Budget Assembly in `LocalChatContext` & `LiteRtPromptPolicy` (`P1-P0-2`)
- **Before:** `localChatContext?.render(budget) ?: ordinaryContext.trim().take(budget)` evaluates `LocalChatContext.render()` to a non-null `String` (even `""`), silently discarding `ordinaryContext` (`contextBlock` + `compactLocalToolsBlock`).
- **After:** Add `internal fun combineLocalAndOrdinaryContext(localChatContext: LocalChatContext?, ordinaryContext: String, budget: Int): String` in `LocalChatContext.kt` and call it from both `ggufInputContext()` (`LocalChatContext.kt:L39`) and `liteRtInput()` (`LiteRtPromptPolicy.kt:L12`):
  - If `budget <= 0`, return `""`.
  - Trim `ordinary = ordinaryContext.trim()`. If `localChatContext == null`, return `ordinary.take(budget)`.
  - If `ordinary.isEmpty()`, return `localChatContext.render(budget)`.
  - When **both** are present: render `val privatePart = localChatContext.render((budget * 3) / 5)`. If `privatePart.isEmpty()`, return `ordinary.take(budget)`. Otherwise compute `val rem = (budget - privatePart.length - 2).coerceAtLeast(0)`, take `val ordinaryPart = ordinary.take(rem)`, and if `ordinaryPart.length < rem` re-render `localChatContext.render(budget - ordinaryPart.length - if (ordinaryPart.isEmpty()) 0 else 2)` so zero budget is wasted, joining non-empty parts with `"\n\n"`.

### Fix 3.3 — LiteRT Poison Isolation, Failure Rollback, SAF Temp Cleanup & Android 14–16 `onTrimMemory` (`P1-P1-1`, `P1-P1-2`, `P1-P1-6`)
- **`LiteRtLocalRuntime.kt`:**
  1. Increase cancellation drain `withTimeoutOrNull(5_000L)` (`L242`) to `15_000L`.
  2. Rename `checkCanSwitchRuntime()` to `checkLiteRtHealthy()` (throwing only when a LiteRT load/generation is attempted after `poisonCause != null`) and expose `val isPoisoned: Boolean get() = poisonCause != null`.
- **`LocalModelManager.kt`:**
  1. Only invoke `liteRtRuntime.checkLiteRtHealthy()` inside the `LocalModelFormat.LITERT_LM` branch of `loadModelUnderInferenceLock()` (never block GGUF loads, `resetSessionSynchronously()`, or `unloadInternal()` when LiteRT is poisoned — simply skip touching `liteRtRuntime` if `liteRtRuntime.isPoisoned`).
  2. Track `var newLiteRtInitialized = false` right after `liteRtRuntime.load(...)` (`L339`) and call `if (newLiteRtInitialized) runCatching { liteRtRuntime.unload() }` inside `.onFailure` (`L488–L498`).
  3. Inside `unloadInternal()` (`L623–L652`), after `LlamaBridge.shutdown()`, clean up `File(appContext.cacheDir, "gguf-saf").listFiles()?.filter { it.name.startsWith("saf-") && it.name.endsWith(".gguf") }?.forEach { runCatching { it.delete() } }`.
  4. In `onTrimMemory(level)` (`L723–L746`): replace `if (level < ComponentCallbacks2.TRIM_MEMORY_COMPLETE) return` with:
     ```kotlin
     val minLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
         ComponentCallbacks2.TRIM_MEMORY_BACKGROUND // 40 (highest level dispatched on Android 14–16)
     } else {
         ComponentCallbacks2.TRIM_MEMORY_MODERATE // 60
     }
     if (level < minLevel) return
     ```
     and keep the `availRamMb <= 850` check + non-blocking idle unload (skipping if `activeGenerating.get()`).

### Fix 3.4 — `HybridRagStore` Embedding Mutex, 3 GB Guard & Mixed-Dimension Fallback (`P3-P0-4`)
- **In `HybridRagStore.kt`:**
  1. Add `private val embedMutex = kotlinx.coroutines.sync.Mutex()` and `private fun deviceTotalRamMb(): Long` (or optional constructor parameter `allowNativeEmbeddings: () -> Boolean = { true }`).
  2. Guard `initOptionalEmbeddingModel(modelPath)`, `suspend fun releaseOptionalEmbeddingModel()`, and `private suspend fun embedString(text: String): FloatArray` with `embedMutex.withLock`. Refuse `initOptionalEmbeddingModel` if total device RAM `< 4_000L` MB (protecting 3 GB phones from dual native GGUF heaps).
  3. At `L525`, replace `val vecSim = if (vector.size == qVec.size) RagMath.cosineSimilarity(qVec, vector) else 0.0` with:
     ```kotlin
     val vecSim = when {
         vector.size == qVec.size -> RagMath.cosineSimilarity(qVec, vector)
         vector.size == 128 -> RagMath.cosineSimilarity(qNgramFallback, vector)
         else -> RagMath.cosineSimilarity(qNgramFallback, RagMath.computeNgramEmbedding(row.content))
     }
     ```
     (computing `val qNgramFallback by lazy { RagMath.computeNgramEmbedding(cleaned) }` once per query).

### Fix 3.5 — Real SQLite FTS4 Arabic Tokenizer (`unicode61`), Normalized Shadow Column & Room `v5 → v6` Migration (`P3-P0-2`)
- **Root Cause:** SQLite FTS4 `simple` treats all UTF-8 bytes `>= 0x80` as word characters (fusing `«الضمان»،` and `أشهر؟`), `unicode61` splits Unicode punctuation cleanly, and Arabic tashkeel / Alef-Hamza / Taa-Marbuta / bare-stem (`ضمان` ↔ `الضمان` / `بالضمان`) require a normalized indexed shadow column `searchContent` + definite-article query token expansion.
- **Step 1 (`PrivaEntities.kt`):**
  - On `RagChunkEntity` (`L54–L63`), add `@ColumnInfo(defaultValue = "") val searchContent: String = ""`.
  - Update `RagChunkFtsEntity` (`L82–L86`):
    ```kotlin
    @Fts4(
        contentEntity = RagChunkEntity::class,
        tokenizer = androidx.room.FtsOptions.TOKENIZER_UNICODE61
    )
    @Entity(tableName = "rag_chunks_fts")
    data class RagChunkFtsEntity(
        val content: String,
        val searchContent: String
    )
    ```
- **Step 2 (`HybridRagStore.kt`):**
  - Add `RagMath.buildFtsSearchContent(text: String): String`:
    ```kotlin
    fun buildFtsSearchContent(text: String): String {
        val words = lexicalWords(text)
        if (words.isEmpty()) return ""
        val out = LinkedHashSet<String>(words.size * 2)
        val seq = StringBuilder(text.length + 32)
        for (w in words) {
            if (seq.isNotEmpty()) seq.append(' ')
            seq.append(w)
            val stem = stemToken(w)
            if (stem != w && stem.length >= 2) out.add(stem)
        }
        for (stem in out) {
            seq.append(' ').append(stem)
        }
        return seq.toString()
    }
    ```
  - Populate `searchContent = RagMath.buildFtsSearchContent(chunk)` when constructing `RagChunkEntity` in `indexDocument()`.
  - In `RagMath.rankedFtsTokens(rawWords, normalizedWords)` (`L107–L111`): append definite-article variants `normalizedWords.take(6).map(::stemToken).filter { it.any { c -> c in '\u0600'..'\u06FF' } && !it.startsWith("ال") }.map { "ال$it" }` and cap `.distinct().take(16)`.
- **Step 3 (`PrivaDao.kt:L39–L59`):**
  - In `RAG_FTS_RANK`, update `:phrase` and `:term1`..`:term6` `instr(...)` checks to also match `candidate.searchContent` (e.g., `(instr(lower(candidate.content), :term1) > 0 OR instr(candidate.searchContent, :term1) > 0 OR (:alt1 != '' AND (instr(lower(candidate.content), :alt1) > 0 OR instr(candidate.searchContent, :alt1) > 0)))`) so vocalized/hamza-folded hits score identical rank bonuses before `LIMIT 32` while rows with `searchContent = ''` keep unchanged scores.
- **Step 4 (`PrivaDatabase.kt` & `6.json`):**
  - Bump `@Database(..., version = 6)` and register `MIGRATION_5_6` in `addMigrations(..., MIGRATION_5_6)`:
    1. `db.execSQL("ALTER TABLE `rag_chunks` ADD COLUMN `searchContent` TEXT NOT NULL DEFAULT ''")`
    2. Backfill `searchContent` for existing rows via SQLite `UPDATE `rag_chunks` SET `searchContent` = lower(...)` chaining `replace(...)` over Arabic tashkeel (`\u064B`..`\u0652`, `\u0670`), tatweel (`\u0640`), `أ`/`إ`/`آ` → `ا`, `ة` → `ه`, `ى` → `ي`, digits `٠`–`٩` & `۰`–`۹` → `0`–`9`, and punctuation `،؛؟«»` → `' '`.
    3. Drop all 4 `room_fts_content_sync_rag_chunks_fts_*` triggers and `DROP TABLE IF EXISTS `rag_chunks_fts``.
    4. Run `:app:compileDebugKotlin` once to inspect `app/schemas/com.privagpt.mobile.data.db.PrivaDatabase/6.json`, copy the **exact** `createSql` (`USING FTS4(..., tokenize=unicode61, content=\`rag_chunks\`)`) and 4 `contentSyncTriggers` from `6.json` into `MIGRATION_5_6`, and finish with `db.execSQL("INSERT INTO `rag_chunks_fts`(`rag_chunks_fts`) VALUES ('rebuild')")`.

### Fix 3.6 — `SpeechToTextEngine` Offline Mode Guard & `SubtitleFileEngine` Audio Model Fix (`P4-P0-4`, `P4-P0-5`)
1. **`SpeechToTextEngine.kt:L78`:** Change `keyStore.apiKey.isNotBlank() ->` to:
   `keyStore.activeAiMode != com.privagpt.mobile.core.hardware.PreferredAiMode.LOCAL_GGUF && !com.privagpt.mobile.core.privacy.PrivacyFirewall.isBlocked() && keyStore.apiKey.isNotBlank() ->`
   so `LOCAL_GGUF` offline mode never silently transmits WAV audio to Cloud Whisper when no local Whisper `.bin` is installed.
2. **`SubtitleFileEngine.kt:L82–L88` (`SubtitleInference.transcribe`):** Omit `model = keys.apiModel` when calling `container.cloudClient.transcribeWavAudio(baseUrl = keys.apiBaseUrl, apiKey = keys.apiKey, wavFile = wav, languageHint = sourceCode)` so `OpenAiCompatibleClient.transcribeWavAudio` selects its endpoint-compatible audio STT model (`whisper-1` / `whisper-large-v3-turbo` / Gemini audio) instead of failing with HTTP 400/404 on chat LLM IDs.

---

## 5. Required Regression Tests
1. **Update `docs/plan/checks/check_room_migrations.py` & `docs/plan/checks/check_ranked_fts.py` (Real SQLite Verification):**
   - Extend `check_room_migrations.py` to test migrations `(1, 2, 3, 4, 5) -> 6` against `6.json`, asserting vocalized Arabic legacy chunks survive `MIGRATION_5_6` and immediately match unvocalized FTS4 `MATCH` after `'rebuild'`.
   - Extend `check_ranked_fts.py` (loading `6.json`) with 4 real Python `sqlite3` FTS4 cases behind 100 decoys (`position = 100`):
     - `«الضمان»،` & `أشهر؟` (Arabic guillemets/punctuation tokenized via `unicode61`),
     - `مُدَّةُ الضَّمَانِ سَبْعَةُ أَشْهُرٍ.` (full tashkeel matched by unvocalized query `"مدة الضمان"`),
     - `إعلان الصيانة` matched by hamza/taa-marbuta-unfolded query `"اعلان الصيانه"`,
     - Bare noun query `"ما مدة ضمان الجهاز؟"` matching document `"مدة بالضمان سبعة أشهر."` and `"مدة الضمان سبعة أشهر."`.
2. **Update `app/src/test/java/com/privagpt/mobile/ai/local/LiteRtPromptPolicyTest.kt` & add `LocalChatContextAndCancelTest.kt`:**
   - `ggufAndLiteRtPreserveContextAndToolsWhenLocalChatContextPresent()` — verifies non-empty (and empty-section) `LocalChatContext` does NOT drop `compactLocalToolsBlock` or `contextBlock`.
   - `streamGenerateCoroutineTimeoutInvokesNativeCancelBeforeAwaitClose()` — verifies cancelling collector/timeout triggers `NativeGenerationGuard` cancel callback while blocking generation is in flight.
   - `liteRtPoisonDoesNotBlockGgufRuntimeSwitch()` — verifies `LiteRtLocalRuntime.isPoisoned == true` blocks LiteRT loads while allowing GGUF path resolution.
3. **Add `app/src/test/java/com/privagpt/mobile/ai/speech/SpeechOfflineBoundaryTest.kt`:**
   - `speechToTextNeverCallsCloudInLocalGgufModeEvenWhenApiKeySaved()`
   - `subtitleInferenceApiBackendDoesNotPassChatModelToAudioTranscriptions()`

---

## 6. Verification Commands
Run in Windows PowerShell from `c:\Users\mahmoud\Desktop\study\AI\PrivaGPT`:
```powershell
.\gradlew.bat --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
python docs/plan/checks/check_room_migrations.py
python docs/plan/checks/check_ranked_fts.py
python docs/plan/checks/check_source_encoding.py
```

---

## 7. Changelog Entry Template
Append this exact 4-line block to `docs/work_orders/CHANGELOG_FINAL.md` upon completion:
```markdown
### WO-03 — Local AI Concurrency, Memory Safety, Speech Offline Guard & Arabic SQLite FTS4
- **Fixed:** Wired `Job.invokeOnCompletion` cancellation & token-guarded `cancelGeneration()` in `LocalLlmEngine`, preserved `contextBlock`/tools alongside `LocalChatContext` on GGUF & LiteRT, isolated LiteRT cancel-drain poison from GGUF + added Android 14–16 `TRIM_MEMORY_BACKGROUND` eviction & SAF `gguf-saf` cleanup in `LocalModelManager`, serialized `HybridRagStore` embeddings with 3 GB guard & n-gram dimension fallback, upgraded `rag_chunks_fts` to `unicode61` + normalized Arabic `searchContent` (`PrivaDatabase` `v5 → v6`), blocked `SpeechToTextEngine` cloud leaks in `LOCAL_GGUF` mode, and removed chat `apiModel` from `SubtitleFileEngine` `/audio/transcriptions` calls.
- **Tests:** Verified real SQLite migrations (`1..5 → 6`) and Arabic punctuation/tashkeel/hamza/stem FTS4 recall via `check_room_migrations.py` & `check_ranked_fts.py`, plus `LiteRtPromptPolicyTest`, `LocalChatContextAndCancelTest`, and `SpeechOfflineBoundaryTest` (all green).
- **Device-Pending:** Physical Room `v5 → v6` upgrade retention test on Honor Win RT and Android 14 `TRIM_MEMORY_BACKGROUND` pressure eviction on 3 GB Infinix Smart 9.
```
