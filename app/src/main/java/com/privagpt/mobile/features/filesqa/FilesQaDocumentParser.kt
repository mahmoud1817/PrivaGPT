package com.privagpt.mobile.features.filesqa

import com.privagpt.mobile.ai.rag.RagMath
import com.privagpt.mobile.ai.rag.splitSourceParagraphs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.InputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Pure Kotlin document cleaner and sentence-level answer extractor for the Files Q&A feature.
 * Runs cleanly on JVM unit tests with zero Android framework dependencies.
 */
object FilesQaDocumentParser {

    private const val IMPORT_LIMIT = 4 * 1024 * 1024

    data class IndexedDocument(
        val text: String,
        val sourceParagraphs: List<String>,
        val sourcePages: List<Int>? = null,
        val skippedPdfPages: Int = 0,
        val ocrPdfPages: Int = 0,
        val uncertainPdfPages: Int = 0,
    )

    fun readDocument(title: String, stream: InputStream): String = readDocumentForIndex(title, stream).text

    fun readDocumentForIndex(title: String, stream: InputStream): IndexedDocument {
        val bytes = readBounded(stream, IMPORT_LIMIT)
        val isArchive = bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        val result = if (isArchive || title.endsWith(".docx", ignoreCase = true)) {
            val xml = requireNotNull(readDocxXml(bytes)) { "Unreadable DOCX or unsupported archive" }
            IndexedDocument(extractDocxXmlText(xml), extractDocxSourceParagraphs(xml))
        } else {
            val raw = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
            require(!raw.startsWith("%PDF-") && raw.none { it.isISOControl() && !it.isWhitespace() }) {
                "Choose a UTF-8 text document or a DOCX file"
            }
            val clean = cleanImportedText(title, raw)
            val structured = title.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("csv", "tsv", "json", "html", "htm", "xml")
            IndexedDocument(clean, if (structured) clean.lines().filter(String::isNotBlank) else splitSourceParagraphs(clean))
        }
        require(result.text.isNotBlank()) { "The document contains no readable text" }
        return result
    }

    private fun readBounded(stream: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            require(n <= limit - out.size()) { "Document exceeds the 4 MiB import limit" }
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private val NUMERIC_QUERY_HINTS = setOf(
        "budget", "price", "cost", "total", "deadline", "date", "when", "how much", "how many", "number", "phone", "code",
        "سعر", "تكلفه", "تكلفة", "ميزانيه", "ميزانية", "موعد", "تاريخ", "متى", "كم", "رقم", "كود"
    )

    private val ENTITY_MARKER_REGEX = Regex("""(\d+[.,:/-]\d+|\d{4}|\b\d+\b|PRIVAGPT|EGP|USD|EUR|SAR)""", RegexOption.IGNORE_CASE)

    /**
     * Converts raw imported text (.txt, .md, .csv, .tsv, .json, .html, .xml) into clean,
     * human-readable lines that retrieve accurately in FTS + vector search.
     */
    fun cleanImportedText(fileName: String, rawText: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return ""

        return when (ext) {
            "csv", "tsv" -> formatTabularText(normalized, delimiter = if (ext == "tsv") '\t' else ',')
            "json" -> formatJsonText(normalized)
            "html", "htm", "xml" -> stripMarkupTags(normalized)
            else -> normalized.replace(Regex("\n{3,}"), "\n\n").trim()
        }
    }

    /**
     * Extracts readable plain text from `.docx` OpenXML ZIP bytes (`word/document.xml`)
     * in pure JVM Kotlin with zero extra APK bloat. Returns null if [bytes] is not a valid `.docx`.
     */
    fun extractTextFromDocxBytes(bytes: ByteArray): String? =
        readDocxXml(bytes)?.let(::extractDocxXmlText)?.takeIf(String::isNotBlank)

    private fun readDocxXml(bytes: ByteArray): String? {
        if (bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) return null
        return runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                val buffer = ByteArray(8192)
                var remaining = IMPORT_LIMIT * 2
                for (index in 0 until 1024) {
                    val entry = zis.nextEntry ?: break
                    if (entry.name.trimStart('/').equals("word/document.xml", ignoreCase = true)) {
                        return@use readBounded(zis, minOf(IMPORT_LIMIT, remaining)).toString(Charsets.UTF_8)
                    }
                    while (true) {
                        val n = zis.read(buffer)
                        if (n < 0) break
                        remaining -= n
                        if (remaining < 0) return@use null
                    }
                }
                null
            }
        }.getOrNull()
    }

    /** Parses paragraphs, table cells, tabs, and line breaks inside `word/document.xml`. */
    fun extractDocxXmlText(documentXml: String): String {
        if (documentXml.isBlank()) return ""
        val structured = documentXml
            .replace("\r", "")
            .replace("\n", " ")
            .replace(Regex("(?is)<w:tab[^>]*/?>"), " ")
            .replace(Regex("(?is)</w:p>\\s*</w:tc>"), " | ")
            .replace(Regex("(?is)</w:tc>"), " | ")
            .replace(Regex("(?is)<w:br[^>]*/?>|</w:p>|</w:tr>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
        return structured
            .lines()
            .map { line -> line.replace(Regex("[ \\t]+"), " ").trim().trim('|').trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    // Read the same bounded OpenXML entry without changing the extraction used to generate AI chunks.
    // A soft line break stays inside its Word paragraph, and each table-cell paragraph is independent.
    private val docxParagraph = Regex("""(?is)<w:p(?=[\s>])[^>]*>(.*?)</w:p>""")
    private val docxTextOrControl = Regex(
        """(?is)<w:t(?=[\s>])[^>]*>([^<]*)</w:t>|<w:(tab|br|cr)(?=[\s/>])[^>]*/?>"""
    )
    private val xmlEntity = Regex("""&(#(?:x[0-9a-fA-F]{1,6}|[0-9]{1,7})|amp|lt|gt|quot|apos);""")

    internal fun extractDocxSourceParagraphs(xml: String): List<String> = docxParagraph.findAll(xml).map { paragraph ->
        buildString {
            for (item in docxTextOrControl.findAll(paragraph.groupValues[1])) {
                val breakTag = item.groupValues[2].lowercase(Locale.ROOT)
                if (breakTag.isNotEmpty()) {
                    append(if (breakTag == "tab") '\t' else '\n')
                } else {
                    append(xmlEntity.replace(item.groupValues[1]) { entity ->
                        when (val name = entity.groupValues[1]) {
                            "amp" -> "&"
                            "lt" -> "<"
                            "gt" -> ">"
                            "quot" -> "\""
                            "apos" -> "'"
                            else -> {
                                val hex = name.startsWith("#x")
                                val codePoint = name.drop(if (hex) 2 else 1).toIntOrNull(if (hex) 16 else 10)
                                if (codePoint != null && codePoint in 1..0x10FFFF && codePoint !in 0xD800..0xDFFF)
                                    String(Character.toChars(codePoint))
                                else entity.value
                            }
                        }
                    })
                }
            }
        }.trim()
    }.filter(String::isNotEmpty).toList()

    private fun formatTabularText(text: String, delimiter: Char): String {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2) return text
        val headers = splitCsvLine(lines.first(), delimiter)
        if (headers.size < 2) return text

        return buildString {
            for (i in 1 until lines.size) {
                val cols = splitCsvLine(lines[i], delimiter)
                val pairs = headers.indices.mapNotNull { idx ->
                    val h = headers[idx].trim()
                    val v = cols.getOrNull(idx)?.trim().orEmpty()
                    if (h.isNotEmpty() && v.isNotEmpty()) "$h: $v" else null
                }
                if (pairs.isNotEmpty()) {
                    append(pairs.joinToString(" | ")).append('.')
                    if (i < lines.lastIndex) append('\n')
                }
            }
        }.ifBlank { text }
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == delimiter && !inQuotes -> {
                    out.add(cur.toString().trim())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
        }
        out.add(cur.toString().trim())
        return out
    }

    private fun formatJsonText(rawJson: String): String {
        val element = runCatching { Json.parseToJsonElement(rawJson) }.getOrNull() ?: return rawJson
        val lines = mutableListOf<String>()
        flattenJson("", element, lines)
        return lines.joinToString("\n").ifBlank { rawJson }
    }

    private fun flattenJson(prefix: String, el: JsonElement, out: MutableList<String>) {
        if (out.size >= 400) return
        when (el) {
            is JsonObject -> {
                for ((k, v) in el) {
                    val keyPath = if (prefix.isEmpty()) k else "$prefix.$k"
                    flattenJson(keyPath, v, out)
                }
            }
            is JsonArray -> {
                el.forEachIndexed { idx, item ->
                    val itemPrefix = if (prefix.isEmpty()) "#${idx + 1}" else "$prefix[${idx + 1}]"
                    flattenJson(itemPrefix, item, out)
                }
            }
            is JsonPrimitive -> {
                val value = el.content.trim()
                if (value.isNotEmpty()) {
                    if (prefix.isEmpty()) out.add("$value.") else out.add("$prefix: $value.")
                }
            }
        }
    }

    private fun stripMarkupTags(html: String): String {
        return html
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?is)<br\\s*/?>|</(p|div|li|tr|h[1-6])>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /**
     * Picks the exact sentences/lines inside a matched chunk that best answer [query],
     * returning excerpts without invoking an LLM.
     */
    fun extractDirectAnswerSentences(content: String, query: String, maxSentences: Int = 2): String {
        val rawSentences = content
            .split(Regex("(?<=[.!?؟])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (rawSentences.isEmpty()) return content.trim()
        if (rawSentences.size == 1) return rawSentences.first()

        val normQuery = RagMath.normalizeMultilingual(query)
        val stems = RagMath.extractMeaningfulTokens(query).map { RagMath.stemToken(it) }
        val wantsFactOrNumber = NUMERIC_QUERY_HINTS.any { normQuery.contains(it) }

        val scored = rawSentences.mapIndexed { index, sentence ->
            val normSentence = RagMath.normalizeMultilingual(sentence)
            var score = 0.0
            for (tok in stems) {
                if (normSentence.contains(tok)) {
                    score += 1.0
                }
            }
            if (normQuery.length >= 4 && normSentence.contains(normQuery)) {
                score += 1.5
            }
            if (score > 0.0 && wantsFactOrNumber && ENTITY_MARKER_REGEX.containsMatchIn(sentence)) {
                score += 0.65
            }
            Triple(score, index, sentence)
        }

        val best = scored
            .sortedWith(compareByDescending<Triple<Double, Int, String>> { it.first }.thenBy { it.second })
        val positive = best.filter { it.first > 0.0 }.take(maxSentences.coerceAtLeast(1))
        val selected = if (positive.isNotEmpty()) positive else listOf(best.first())
        return selected.sortedBy { it.second }.joinToString("\n") { it.third }
    }
}
