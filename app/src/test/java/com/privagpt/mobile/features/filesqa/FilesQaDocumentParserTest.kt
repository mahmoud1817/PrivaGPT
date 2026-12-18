package com.privagpt.mobile.features.filesqa

import com.privagpt.mobile.ai.rag.RagMath
import com.privagpt.mobile.ai.rag.RagMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FilesQaDocumentParserTest {
    @Test
    fun `only an explicit All selection can include unrelated or newly imported files`() {
        val all = FilesQaUiState()
        val one = all.toggleDocument(1L)
        val library = setOf(1L, 2L)
        assertEquals(library, all.allowedIds(library))
        assertEquals(setOf(1L), one.allowedIds(library))
        assertTrue(one.allowedIds(setOf(2L)).isEmpty())
        assertTrue(one.toggleDocument(1L).allowedIds(library).isEmpty())
        assertEquals(library, one.toggleDocument(2L).allowedIds(library + 3L))
    }

    @Test
    fun `import rejects binary invalid archives and oversized streams before indexing`() {
        val invalid = listOf("%PDF-1.7".toByteArray(), byteArrayOf(0, 1), "PKbroken".toByteArray(),
            ByteArray(4 * 1024 * 1024 + 1))
        for (bytes in invalid) {
            assertThrows(IllegalArgumentException::class.java) {
                FilesQaDocumentParser.readDocument("notes.txt", bytes.inputStream())
            }
        }
        assertEquals("موعد التسليم", FilesQaDocumentParser.readDocument("notes.md",
            "موعد التسليم".byteInputStream()))
    }


    @Test
    fun `cleanImportedText formats CSV rows with headers into searchable lines`() {
        val csv = """
            Item,Owner,Cost
            Server Hosting,Ahmed,1200 EGP
            Domain Renewal,Omar,450 EGP
        """.trimIndent()
        val cleaned = FilesQaDocumentParser.cleanImportedText("expenses.csv", csv)
        assertTrue(cleaned.contains("Item: Server Hosting | Owner: Ahmed | Cost: 1200 EGP."))
        assertTrue(cleaned.contains("Item: Domain Renewal | Owner: Omar | Cost: 450 EGP."))
    }

    @Test
    fun `cleanImportedText flattens JSON and strips HTML script tags`() {
        val json = """{"project":{"name":"PrivaGPT","budget":"45000 EGP"}}"""
        val flat = FilesQaDocumentParser.cleanImportedText("config.json", json)
        assertTrue(flat.contains("project.name: PrivaGPT."))
        assertTrue(flat.contains("project.budget: 45000 EGP."))

        val html = "<html><head><style>.a{}</style><script>alert(1)</script></head><body><h1>Plan &amp; Specs</h1><p>Deadline is Dec 15.</p></body></html>"
        val stripped = FilesQaDocumentParser.cleanImportedText("notes.html", html)
        assertFalse(stripped.contains("alert"))
        assertTrue(stripped.contains("Plan & Specs"))
        assertTrue(stripped.contains("Deadline is Dec 15."))
    }

    @Test
    fun `extractDirectAnswerSentences spotlights exact English and Arabic answers`() {
        val chunk = "Welcome to the annual handbook. Project deadline: December 15, 2026. Office opens at 9 AM. Budget limit: 45,000 EGP."
        assertEquals("Budget limit: 45,000 EGP.", FilesQaDocumentParser.extractDirectAnswerSentences(chunk, "budget"))
        val deadlineLine = FilesQaDocumentParser.extractDirectAnswerSentences(chunk, "when is the deadline?", maxSentences = 1)
        assertTrue("Expected deadline sentence, got: $deadlineLine", deadlineLine.contains("December 15, 2026"))

        val arabicChunk = "جدول العمل الأسبوعي. موعد تسليم المشروع يوم الثلاثاء القادم. مكان الاجتماع القاعة الرئيسية."
        val arabicLine = FilesQaDocumentParser.extractDirectAnswerSentences(arabicChunk, "ما هو الموعد الخاص بتسليم المشروع؟", maxSentences = 1)
        assertTrue("Expected Arabic deadline sentence, got: $arabicLine", arabicLine.contains("موعد تسليم المشروع"))

        // Verify RagMath.hasStrongGrounding matches Arabic 'الموعد' against 'موعد'
        val match = RagMatch(chunkId = 1L, docId = 1L, content = arabicChunk, score = 0.22, docTitle = "work.txt")
        assertTrue(RagMath.hasStrongGrounding(listOf(match), "كم الموعد؟"))
    }

    @Test
    fun `Word paragraphs preserve soft line breaks and styled runs`() {
        val xml = """
            <w:p><w:r><w:t>فاتحة </w:t></w:r><w:r><w:t>الفقرة</w:t><w:br/><w:t>تكملة &amp; ختامها</w:t></w:r></w:p>
            <w:p><w:r><w:t>فقرة مستقلة &#x1F680;</w:t></w:r></w:p>
        """.trimIndent()
        assertEquals(listOf("فاتحة الفقرة\nتكملة & ختامها", "فقرة مستقلة 🚀"),
            FilesQaDocumentParser.extractDocxSourceParagraphs(xml))
    }

    @Test
    fun `extractTextFromDocxBytes reads word document xml paragraphs and tables in Arabic and English`() {
        val docXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p><w:r><w:t>PrivaGPT Mobile Specs</w:t></w:r></w:p>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>الميزانية المعتمدة</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>85,000 EGP</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(docXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val extracted = FilesQaDocumentParser.extractTextFromDocxBytes(baos.toByteArray())
        assertNotNull(extracted)
        assertTrue(extracted!!.contains("PrivaGPT Mobile Specs"))
        assertTrue(extracted.contains("الميزانية المعتمدة | 85,000 EGP"))

        val direct = FilesQaDocumentParser.extractDirectAnswerSentences(extracted, "كم الميزانية؟", maxSentences = 1)
        assertTrue(direct.contains("85,000 EGP"))

        assertNull(FilesQaDocumentParser.extractTextFromDocxBytes("plain text".toByteArray()))
    }
}
