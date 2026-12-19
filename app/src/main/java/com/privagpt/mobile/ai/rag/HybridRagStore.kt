package com.privagpt.mobile.ai.rag

import com.llamatik.library.platform.LlamaBridge
import com.privagpt.mobile.data.db.RagChunkEntity
import com.privagpt.mobile.data.db.RagDao
import com.privagpt.mobile.data.db.RankedRagChunk
import com.privagpt.mobile.data.db.RagDocumentEntity
import com.privagpt.mobile.data.db.RagSourcePartEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.sqrt

data class RagMatch(
    val chunkId: Long,
    val docId: Long,
    val content: String,
    val score: Double,
    val docTitle: String = "",
    val sourceParagraph: Boolean? = null,
    val sourcePage: Int? = null,
    val sourceParagraphIndex: Int? = null
)

data class RagTextCursor(val docId: Long, val key: Long, val sourceParagraph: Boolean)
data class RagTextPage(val matches: List<RagMatch>, val next: RagTextCursor?, val throughDocId: Long)

/**
 * Pure Kotlin + Room Hybrid Offline RAG Engine.
 * Combines SQLite FTS4 keyword retrieval + L2-normalized dense vector Cosine Similarity
 * with a bounded candidate shortlist for vector ranking.
 */
object RagMath {
    const val DEFAULT_EMBED_DIM = 128

    private val STOP_WORDS = setOf(
        "في", "من", "على", "الى", "إلى", "عن", "مع", "هذا", "هذه", "ما", "هو", "هي", "هل",
        "كم", "متى", "اين", "أين", "كيف", "لماذا", "ايه", "إيه", "فين", "امتى", "ازاي", "إزاي",
        "هنا", "هناك", "عايز", "عاوز", "ممكن", "قولي", "تقولي", "اعرف", "بخصوص", "حول", "عبارة", "عباره",
        "ده", "دي", "دا", "اللي", "عنه", "عنها", "اليوم", "الحالي", "الحالية", "الحاليه", "الان", "الآن", "حاليا", "حالياً",
        "the", "is", "are", "was", "were", "what", "which", "who", "where", "when", "how", "why",
        "in", "on", "at", "to", "for", "of", "and", "or", "an", "a", "my", "do", "does", "did",
        "here", "there", "please", "tell", "me", "about", "this", "that", "want", "know",
        "current", "today", "latest", "now", "present"
    )

    private val OVERVIEW_HINTS = listOf(
        "موضوع", "ملخص", "تلخيص", "فكره", "فكرة", "يتحدث", "يتكلم", "بيتكلم", "محتوي", "محتوى",
        "خلاصه", "خلاصة", "نبذه", "نبذة", "اهداف", "أهداف",
        "summary", "summarize", "overview", "topic", "main idea", "about"
    )

    fun chunkText(text: String, chunkSize: Int = 380, overlap: Int = 60): List<String> {
        val cleaned = text
            .replace("\r\n", "\n")
            .replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
            .replace(Regex("\\n{2,}"), "\n")
            .trim()
        if (cleaned.isEmpty()) return emptyList()
        if (cleaned.length <= chunkSize) return listOf(cleaned)

        val chunks = mutableListOf<String>()
        var start = 0
        while (start < cleaned.length) {
            val end = (start + chunkSize).coerceAtMost(cleaned.length)
            chunks.add(cleaned.substring(start, end).trim())
            if (end == cleaned.length) break
            start = (end - overlap).coerceAtLeast(start + 1)
        }
        return chunks
    }

    fun normalizeMultilingual(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text.lowercase(Locale.ROOT).trim()) {
            when (ch) {
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
                'أ', 'إ', 'آ' -> sb.append('ا')
                'ة' -> sb.append('ه')
                'ى' -> sb.append('ي')
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** Strips common Arabic proclitics/definite articles when token length permits. */
    fun stemToken(token: String): String {
        if (token.length < 4) return token
        val isArabic = token.any { it in '\u0600'..'\u06FF' }
        if (!isArabic) return token
        val prefixes = listOf("وال", "بال", "كال", "فال", "ال", "لل")
        for (p in prefixes) {
            if (token.startsWith(p) && token.length - p.length >= 2) {
                return token.substring(p.length)
            }
        }
        return token
    }

    internal fun rankedFtsTokens(rawWords: List<String>, normalizedWords: List<String>): List<String> =
        (rawWords.take(6) + normalizedWords.take(6) +
            normalizedWords.take(6).map(::stemToken) +
            normalizedWords.take(6).map(::stemToken)
                .filter { it.any { c -> c in '\u0600'..'\u06FF' } && !it.startsWith("ال") }
                .map { "ال$it" })
            .filter { it.length <= 80 && (it.length >= 2 || asciiDigits(normalizeMultilingual(it))) && it.all(Char::isLetterOrDigit) }
            .distinct()
            .take(16)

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

    internal fun asciiDigits(word: String): Boolean = word.isNotEmpty() && word.all { it in '0'..'9' }

    // The original FTS index stays usable on upgrade. Each first-digit prefix covers
    // any subsequent mixture of scripts; the bound SQL GLOB then scores the exact code.
    internal fun numericPrefixes(code: String): List<String> {
        require(asciiDigits(code))
        val offset = code[0] - '0'
        return listOf(code[0], '٠' + offset, '۰' + offset).map(Char::toString)
    }

    internal fun numericGlob(code: String): String {
        require(asciiDigits(code))
        val boundary = "[^0-9٠-٩۰-۹]"
        return "*$boundary" + code.map { digit ->
            val offset = digit - '0'
            "[$digit${'٠' + offset}${'۰' + offset}]"
        }.joinToString("") + "$boundary*"
    }

    internal fun orderMatches(
        matches: List<RagMatch>, shortlistedRanks: Map<Long, Int>, overview: Boolean
    ): List<RagMatch> = matches.sortedWith(compareByDescending<RagMatch> { match ->
        val shortlistBonus = if (overview) 0.0
            else (shortlistedRanks[match.chunkId] ?: 0).coerceIn(0, 13) * 0.01
        match.score + shortlistBonus
    }.thenBy { it.docId }.thenBy { it.chunkId })

    fun extractMeaningfulTokens(text: String): List<String> {
        return normalizeMultilingual(text)
            .split(Regex("[\\s\\p{P}\\p{S}]+"))
            .filter { (it.length >= 2 || asciiDigits(it)) && it !in STOP_WORDS }
            .distinct()
    }

    private val SEARCH_WORDS = Regex("[\\p{L}\\p{N}]+")
    private val NORMALIZED_STOP_WORDS = STOP_WORDS.map(::normalizeMultilingual).toSet()

    fun lexicalWords(text: String): List<String> = SEARCH_WORDS.findAll(normalizeMultilingual(text))
        .map { it.value }.toList()

    data class LexicalNeedle(val phrase: String, val terms: Set<String>, val minimumCoverage: Int) {
        fun score(text: String): Double? {
            val words = lexicalWords(text)
            if (words.isEmpty()) return null
            val searchable = " ${words.joinToString(" ")} "
            val exact = searchable.contains(" $phrase ")
            val stems = words.asSequence().map(::stemToken).toSet()
            val hits = terms.count { it in stems }
            if (!exact && hits < minimumCoverage) return null
            return (if (exact) 3.0 else 0.0) + hits.toDouble() / terms.size
        }
    }

    /** Finds actual words (not vector resemblance or English substrings) in document text. */
    fun lexicalNeedle(query: String): LexicalNeedle? {
        val words = lexicalWords(query)
        if (words.isEmpty()) return null
        val meaningful = words.filter { it !in NORMALIZED_STOP_WORDS }.ifEmpty { words }
        val terms = meaningful.map(::stemToken).toSet()
        return LexicalNeedle(words.joinToString(" "), terms, if (terms.size > 2) 2 else 1)
    }

    fun isOverviewQuery(queryText: String): Boolean {
        val norm = normalizeMultilingual(queryText)
        return OVERVIEW_HINTS.any { norm.contains(normalizeMultilingual(it)) }
    }

    /**
     * Checks whether retrieved file chunks contain real lexical or high-confidence semantic
     * grounding for the user's question so Files-Only Q&A never hallucinates on unrelated questions.
     */
    fun hasStrongGrounding(matches: List<RagMatch>, queryText: String): Boolean {
        if (matches.isEmpty()) return false
        if (isOverviewQuery(queryText)) return true
        val tokens = extractMeaningfulTokens(queryText)
        val topScore = matches.first().score
        if (tokens.isEmpty()) return topScore >= 0.28
        val stemmed = tokens.map { stemToken(it) }
        val anyTokenMatch = matches.any { m ->
            val normChunk = normalizeMultilingual(m.content)
            val normTitle = normalizeMultilingual(m.docTitle)
            stemmed.any { tok -> normChunk.contains(tok) || normTitle.contains(tok) }
        }
        return anyTokenMatch || topScore >= 0.34
    }

    /**
     * Deterministic multilingual (Arabic + English) character-trigram & token dense projection.
     * Zero extra model RAM required on 3GB Entry-Tier devices.
     */
    fun computeNgramEmbedding(text: String, dim: Int = DEFAULT_EMBED_DIM): FloatArray {
        val vec = FloatArray(dim)
        val norm = normalizeMultilingual(text)
        if (norm.isEmpty()) return vec

        val words = norm.split(Regex("[\\s\\p{P}\\p{S}]+")).filter { it.length >= 2 && it !in STOP_WORDS }
        for (w in words) {
            val h = fnv1a32(w)
            val idx = ((h ushr 1) % dim)
            val sign = if ((h and 1) == 0) 1f else -1f
            vec[idx] += 1.5f * sign
        }

        val padded = " $norm "
        for (i in 0..(padded.length - 3)) {
            val tri = padded.substring(i, i + 3)
            val h = fnv1a32(tri)
            val idx = ((h ushr 1) % dim)
            val sign = if ((h and 1) == 0) 1f else -1f
            vec[idx] += sign
        }

        return l2Normalize(vec)
    }

    fun l2Normalize(vec: FloatArray): FloatArray {
        var sumSq = 0.0
        for (v in vec) sumSq += v * v
        val norm = sqrt(sumSq).toFloat()
        if (norm <= 1e-6f) return vec
        return FloatArray(vec.size) { i -> vec[i] / norm }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Double {
        val len = minOf(a.size, b.size)
        if (len == 0) return 0.0
        var dot = 0.0
        var magA = 0.0
        var magB = 0.0
        for (i in 0 until len) {
            val x = a[i].toDouble()
            val y = b[i].toDouble()
            dot += x * y
            magA += x * x
            magB += y * y
        }
        val denom = sqrt(magA) * sqrt(magB)
        return if (denom <= 1e-9) 0.0 else (dot / denom).coerceIn(-1.0, 1.0)
    }

    fun floatsToBytes(arr: FloatArray): ByteArray {
        val bb = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (f in arr) bb.putFloat(f)
        return bb.array()
    }

    fun bytesToFloats(bytes: ByteArray): FloatArray {
        if (bytes.isEmpty()) return FloatArray(0)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val count = bytes.size / 4
        return FloatArray(count) { bb.getFloat() }
    }

    private fun fnv1a32(s: String): Int {
        var h = -0x7ee3623b
        for (ch in s) {
            h = h xor ch.code
            h *= 0x01000193
        }
        return h
    }
}

class HybridRagStore(
    private val ragDao: RagDao,
    private val allowNativeEmbeddings: () -> Boolean = { deviceTotalRamMb() >= 4_000L }
) {
    private val embedMutex = Mutex()

    @Volatile
    private var embedModelLoadedPath: String? = null

    val documentsFlow: Flow<List<RagDocumentEntity>> = ragDao.observeDocuments()

    suspend fun initOptionalEmbeddingModel(modelPath: String): Boolean = withContext(Dispatchers.IO) {
        if (modelPath.isBlank() || !allowNativeEmbeddings()) return@withContext false
        embedMutex.withLock {
            val ok = runCatching { LlamaBridge.initEmbedModel(modelPath) }.getOrDefault(false)
            if (ok) embedModelLoadedPath = modelPath
            ok
        }
    }

    suspend fun releaseOptionalEmbeddingModel() = withContext(Dispatchers.IO) {
        embedMutex.withLock {
            embedModelLoadedPath = null
        }
    }

    suspend fun indexDocument(
        title: String, sourceUri: String, content: String,
        sourceParagraphs: List<String> = splitSourceParagraphs(content),
        restoreLegacyInPlace: Boolean = false,
        sourcePages: List<Int>? = null
    ): Long = withContext(Dispatchers.IO) {
        require(sourcePages == null || (sourcePages.size == sourceParagraphs.size && sourcePages.all { it > 0 }))
        val source = sourceParagraphs.flatMapIndexed { index, paragraph ->
            sourceParts(index, paragraph, sourcePages?.get(index))
        }
        // Fresh TXT/DOCX/PDF evidence can jump back to the exact original paragraph.
        val chunks: List<Pair<String, Int?>> = if (sourceParagraphs.isEmpty()) {
            RagMath.chunkText(content).map { it to null }
        } else sourceParagraphs.flatMapIndexed { index, paragraph ->
            RagMath.chunkText(paragraph).map { it to index }
        }
        if (restoreLegacyInPlace && sourcePages == null) {
            val fresh = chunks.map { it.first }
            val legacy = RagMath.chunkText(content)
            // Compare both layouts so neither re-importing today's file nor restoring an
            // unchanged old index creates a duplicate. Never infer links for legacy chunks.
            for (layout in listOf(fresh, legacy).distinct()) {
                val restoredId = ragDao.attachOriginalParagraphsIfUnchanged(sourceUri, layout, source)
                if (restoredId != null) return@withContext restoredId
            }
        }
        val document = RagDocumentEntity(
            title = title.trim().ifBlank { "Untitled Note" },
            sourceUri = sourceUri,
            charCount = content.length,
            chunkCount = chunks.size
        )
        val entities = chunks.mapIndexed { idx, (chunk, paragraph) ->
            coroutineContext.ensureActive()
            val vec = embedString(chunk)
            RagChunkEntity(
                docId = 0L,
                chunkIndex = idx,
                content = chunk,
                embeddingBytes = RagMath.floatsToBytes(vec),
                tokenCount = chunk.split(Regex("\\s+")).size,
                sourcePage = paragraph?.let { sourcePages?.get(it) },
                sourceParagraphIndex = paragraph,
                searchContent = RagMath.buildFtsSearchContent(chunk)
            )
        }
        ragDao.insertIndexedDocument(document, entities, source)
    }

    /**
     * Scan selected original paragraphs in stable (document, ordinal) order. Keyset paging
     * holds at most one page and reads at most one full paragraph outside the page.
     */
    suspend fun searchDocumentPage(
        queryText: String,
        allowedDocIds: Set<Long>?,
        after: RagTextCursor? = null,
        throughDocId: Long? = null,
        pageSize: Int = 12
    ): RagTextPage = withContext(Dispatchers.IO) {
        val through = throughDocId ?: ragDao.latestDocumentId() ?: 0L
        val result = ArrayList<RagMatch>(pageSize.coerceIn(1, 24))
        val limit = pageSize.coerceIn(1, 24)
        val needle = RagMath.lexicalNeedle(queryText)
        if (needle == null || allowedDocIds?.isEmpty() == true) {
            return@withContext RagTextPage(emptyList(), null, through)
        }
        var last: RagTextCursor? = null
        var chars = 0L
        fun append(doc: RagDocumentEntity, key: Long, text: String, source: Boolean, page: Int? = null): Boolean {
            val score = needle.score(text) ?: return true
            if (result.size == limit || (result.isNotEmpty() && chars + text.length > 524_288L)) return false
            result += RagMatch(key, doc.id, text, score, doc.title, source, page, key.toInt().takeIf { source })
            chars += text.length
            last = RagTextCursor(doc.id, key, source)
            return true
        }

        var docId = after?.docId ?: 0L
        val scoped = allowedDocIds?.asSequence()?.filter { it in docId..through }?.sorted()?.iterator()
        suspend fun nextDoc(): RagDocumentEntity? {
            if (scoped == null) return ragDao.nextDocument(docId, through)
            while (scoped.hasNext()) {
                val next = ragDao.getDocumentById(scoped.next())
                if (next != null) return next
            }
            return null
        }
        var doc = if (after != null && after.docId <= through && scoped == null) {
            ragDao.getDocumentById(after.docId) ?: nextDoc()
        } else nextDoc()
        while (doc != null) {
            coroutineContext.ensureActive()
            val current = doc
            docId = current.id
            val isContinuation = after?.docId == docId
            val hasParagraphs = ragDao.paragraphIndices(docId, -1L, 1).isNotEmpty()
            // If this legacy document acquired source paragraphs mid-page, do not mix
            // old chunk and new paragraph cursor coordinates unexpectedly.
            if (!isContinuation || after?.sourceParagraph == hasParagraphs) {
                var key = if (isContinuation) after?.key ?: -1L else -1L
                if (hasParagraphs) {
                    while (true) {
                        val partIndices = ragDao.paragraphIndices(docId, key, 32)
                        if (partIndices.isEmpty()) break
                        for (ordinal in partIndices) {
                            coroutineContext.ensureActive()
                            val parts = ragDao.paragraphParts(docId, ordinal)
                            val text = parts.joinToString("") { it.text }
                            if (!append(current, ordinal.toLong(), text, true, parts.firstOrNull()?.sourcePage)) {
                                return@withContext RagTextPage(result, last, through)
                            }
                            key = ordinal.toLong()
                        }
                    }
                } else {
                    while (true) {
                        val excerpts = ragDao.nextLegacyChunks(docId, key, 32)
                        if (excerpts.isEmpty()) break
                        for (excerpt in excerpts) {
                            coroutineContext.ensureActive()
                            if (!append(current, excerpt.id, excerpt.content, false)) {
                                return@withContext RagTextPage(result, last, through)
                            }
                            key = excerpt.id
                        }
                    }
                }
            }
            doc = nextDoc()
        }
        RagTextPage(result, null, through)
    }

    suspend fun readSourceParagraphs(docId: Long): List<Pair<Int, String>> =
        ragDao.getSourceParts(docId).groupBy { it.paragraphIndex }.map { (ordinal, parts) ->
            ordinal to parts.joinToString("") { it.text }
        }

    suspend fun query(
        queryText: String,
        topK: Int = 3,
        allowedDocIds: Set<Long>? = null
    ): List<RagMatch> = withContext(Dispatchers.IO) {
        val cleaned = queryText.trim()
        if (cleaned.isEmpty() || allowedDocIds?.isEmpty() == true) return@withContext emptyList()

        val qVec = embedString(cleaned)
        val normalizedTerms = RagMath.extractMeaningfulTokens(cleaned)
        val stemmedTerms = normalizedTerms.map(RagMath::stemToken).distinct()
        val normalizedQuery = RagMath.normalizeMultilingual(cleaned)
        val isOverview = RagMath.isOverviewQuery(cleaned)

        val maxResults = topK.coerceIn(1, 16)
        val candidateLimit = (maxResults * 8).coerceIn(24, 96)
        // Include original spelling as well as normalized terms; SQLite FTS may
        // retain Arabic alef/hamza distinctions that the reranker intentionally folds.
        val rawWords = Regex("[\\p{L}\\p{N}]+").findAll(cleaned)
            .map { it.value }.filter { RagMath.extractMeaningfulTokens(it).isNotEmpty() }.take(8).toList()
        val tokens = RagMath.rankedFtsTokens(rawWords, normalizedTerms)
        val groups = allowedDocIds?.sorted()?.chunked(800)
        suspend fun scoped(
            limit: Int,
            any: suspend () -> List<RagChunkEntity>,
            exact: suspend (List<Long>) -> List<RagChunkEntity>
        ): List<RagChunkEntity> {
            if (groups == null) return any()
            var best = emptyList<RagChunkEntity>()
            for (group in groups) {
                coroutineContext.ensureActive()
                best = (best + exact(group)).sortedBy { it.id }.take(limit)
            }
            return best
        }
        val wordsForRanking = Regex("[\\p{L}\\p{N}]+").findAll(cleaned)
            .map { it.value.lowercase(Locale.ROOT) }
            .filter { it.length <= 80 && RagMath.extractMeaningfulTokens(it).isNotEmpty() }
            .take(12).toList()
        val rankTerms = wordsForRanking.distinctBy(RagMath::normalizeMultilingual)
            .map { raw ->
                val normalized = RagMath.normalizeMultilingual(raw)
                val symbolic = if (RagMath.asciiDigits(normalized)) RagMath.numericGlob(normalized)
                    else RagMath.stemToken(normalized).takeUnless { it == raw }.orEmpty()
                raw to symbolic
            }
            .take(6)
        val weights = List(6) { rankTerms.getOrElse(it) { "" to "" } }
        val (w1, w2, w3, w4, w5) = weights
        val w6 = weights[5]
        val phrase = wordsForRanking.take(6).takeIf { it.size >= 2 }
            ?.joinToString(" ").orEmpty()
        val fts = if (tokens.isEmpty()) emptyList() else {
            val prefixes = tokens.flatMap { token ->
                val normalized = RagMath.normalizeMultilingual(token)
                if (RagMath.asciiDigits(normalized)) RagMath.numericPrefixes(normalized) else listOf(token)
            }
            val expression = prefixes.distinct().joinToString(" OR ") { token -> "\"${token}*\"" }
            if (expression.isEmpty()) emptyList() else if (groups == null) {
                safeFts { ragDao.searchRankedFts(expression, candidateLimit, phrase,
                    w1.first, w1.second, w2.first, w2.second, w3.first, w3.second,
                    w4.first, w4.second, w5.first, w5.second, w6.first, w6.second) }
            } else {
                var best = emptyList<RankedRagChunk>()
                for (group in groups) {
                    coroutineContext.ensureActive()
                    val ranked = safeFts { ragDao.searchRankedFtsInDocuments(expression, group, candidateLimit, phrase,
                        w1.first, w1.second, w2.first, w2.second, w3.first, w3.second,
                        w4.first, w4.second, w5.first, w5.second, w6.first, w6.second) }
                    best = (best + ranked).sortedWith(compareByDescending<RankedRagChunk> { it.lexicalRank }
                        .thenBy { it.chunk.id })
                        .distinctBy { it.chunk.content }.take(candidateLimit)
                }
                best
            }
        }
        val lexicalRanks = fts.associate { it.chunk.id to it.lexicalRank }
        val sampleLimit = when {
            isOverview || fts.isEmpty() -> candidateLimit
            fts.size < maxResults -> minOf(12, candidateLimit - fts.size)
            else -> 0
        }
        val initial = if (sampleLimit == 0) emptyList() else scoped(sampleLimit,
            { ragDao.sampleChunks(sampleLimit) },
            { group -> ragDao.sampleChunksInDocuments(group, sampleLimit) })
        val candidates = (fts.map { it.chunk } + initial).distinctBy { it.id }.take(candidateLimit)
        val titles = mutableMapOf<Long, String>()
        val qNgramFallback by lazy { RagMath.computeNgramEmbedding(cleaned) }
        // An adjacent code such as ٧ cannot answer a query for ٠٠٧.
        val requestedCodes = RagMath.lexicalWords(cleaned).filter(RagMath::asciiDigits).toSet()
        val matches = candidates.filter { row ->
            requestedCodes.isEmpty() || RagMath.lexicalWords(row.content).toSet().containsAll(requestedCodes)
        }.map { row ->
            coroutineContext.ensureActive()
            val docTitle = titles.getOrPut(row.docId) { ragDao.getDocumentById(row.docId)?.title.orEmpty() }
            val vector = RagMath.bytesToFloats(row.embeddingBytes)
            val normalizedContent = RagMath.normalizeMultilingual(row.content)
            val docTitleStems = RagMath.lexicalWords(docTitle).map(RagMath::stemToken).toSet()
            val vecSim = when {
                vector.size == qVec.size -> RagMath.cosineSimilarity(qVec, vector)
                vector.size == RagMath.DEFAULT_EMBED_DIM -> RagMath.cosineSimilarity(qNgramFallback, vector)
                else -> RagMath.cosineSimilarity(qNgramFallback, RagMath.computeNgramEmbedding(row.content))
            }
            val ftsBoost = if (row.id in lexicalRanks) 0.28 else 0.0
            val exactOverlap = if (stemmedTerms.isEmpty()) 0.0 else {
                val contentStems = RagMath.lexicalWords(row.content).map(RagMath::stemToken).toSet()
                stemmedTerms.count { it in contentStems }.toDouble() / stemmedTerms.size * 0.32
            }
            val phraseBoost = if (normalizedQuery.length >= 4 && normalizedContent.contains(normalizedQuery)) 0.25 else 0.0
            val titleBoost = if (stemmedTerms.any { it in docTitleStems }) 0.22 else 0.0
            val overviewBoost = if (isOverview) {
                when (row.chunkIndex) {
                    0 -> 0.35
                    1 -> 0.20
                    else -> 0.0
                }
            } else 0.0
            RagMatch(
                chunkId = row.id,
                docId = row.docId,
                content = row.content,
                score = vecSim + ftsBoost + exactOverlap + phraseBoost + titleBoost + overviewBoost,
                docTitle = docTitle,
                sourcePage = row.sourcePage,
                sourceParagraphIndex = row.sourceParagraphIndex
            )
        }
        val ordered = RagMath.orderMatches(matches.filter { it.score > 0.08 }, lexicalRanks, isOverview)
        // The bounded fallback can still return copies of a shortlisted passage.
        (if (isOverview) ordered else ordered.distinctBy { it.content }).take(maxResults)
    }

    private suspend fun <T> safeFts(block: suspend () -> List<T>): List<T> = try {
        block()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: android.database.sqlite.SQLiteException) {
        emptyList()
    }

    fun hasStrongGrounding(matches: List<RagMatch>, queryText: String): Boolean =
        RagMath.hasStrongGrounding(matches, queryText)

    suspend fun deleteDocument(docId: Long) = withContext(Dispatchers.IO) {
        ragDao.deleteDocument(docId)
    }

    suspend fun totalChunkCount(): Int = withContext(Dispatchers.IO) {
        ragDao.chunkCount()
    }

    private suspend fun embedString(text: String): FloatArray {
        val native = embedMutex.withLock {
            if (embedModelLoadedPath != null) {
                runCatching { LlamaBridge.embed(text) }.getOrNull()
            } else {
                null
            }
        }
        if (native != null && native.isNotEmpty()) {
            return RagMath.l2Normalize(native)
        }
        return RagMath.computeNgramEmbedding(text)
    }

    companion object {
        private fun deviceTotalRamMb(): Long = runCatching {
            val line = File("/proc/meminfo").useLines { lines ->
                lines.firstOrNull { it.startsWith("MemTotal:") }
            } ?: return@runCatching 0L
            val kb = Regex("\\d+").find(line)?.value?.toLongOrNull() ?: return@runCatching 0L
            kb / 1024L
        }.getOrDefault(0L)
    }
}
