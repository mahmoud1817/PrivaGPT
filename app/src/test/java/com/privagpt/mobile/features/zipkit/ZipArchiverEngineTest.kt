package com.privagpt.mobile.features.zipkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipArchiverEngineTest {

    @Test
    fun `creates and inspects safe zip archives and blocks zip slip traversal`() {
        assertNull(ZipArchiverEngine.sanitizeEntryName("../../etc/passwd"))
        assertNull(ZipArchiverEngine.sanitizeEntryName("C:\\Windows\\win.ini"))
        assertEquals("docs/note.txt", ZipArchiverEngine.sanitizeEntryName("/docs\\note.txt"))

        val zipBytes = ZipArchiverEngine.createZip(
            listOf(
                "note.txt" to "Hello Zip World".toByteArray(),
                "note.txt" to "Duplicate Renamed".toByteArray()
            )
        )
        val entries = ZipArchiverEngine.inspectZipBytes(zipBytes).getOrThrow()
        assertEquals(2, entries.size)
        assertEquals("Hello Zip World", entries[0].textPreview)
        assertEquals("note_1.txt", entries[1].path)

        val evilBaos = ByteArrayOutputStream()
        ZipOutputStream(evilBaos).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.sh"))
            zos.write("rm -rf".toByteArray())
            zos.closeEntry()
        }
        assertTrue(ZipArchiverEngine.inspectZipBytes(evilBaos.toByteArray()).isFailure)
    }
}
