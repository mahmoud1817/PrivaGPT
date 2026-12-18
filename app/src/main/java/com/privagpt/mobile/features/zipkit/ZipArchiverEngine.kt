package com.privagpt.mobile.features.zipkit

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ZipEntryInfo(
    val path: String,
    val uncompressedBytes: Long,
    val isDirectory: Boolean,
    val textPreview: String = ""
)

/**
 * Pure Kotlin native ZIP inspector & safe archive builder with Zip-Slip path traversal defense.
 */
object ZipArchiverEngine {

    private val TEXT_EXTENSIONS = setOf("txt", "md", "json", "csv", "xml", "html", "kt", "java", "py", "log", "yaml", "yml")

    fun sanitizeEntryName(rawPath: String): String? {
        val norm = rawPath.replace('\\', '/').trim().trimStart('/')
        if (norm.isEmpty() || norm.contains('\u0000')) return null
        val segments = norm.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty() || segments.any { it == ".." || it.contains(':') }) return null
        return segments.joinToString("/")
    }

    fun createZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        val usedNames = HashSet<String>()
        ZipOutputStream(baos).use { zos ->
            entries.forEachIndexed { idx, (rawName, data) ->
                val cleanBase = sanitizeEntryName(rawName) ?: "file_$idx.bin"
                var uniqueName = cleanBase
                var suffix = 1
                while (!usedNames.add(uniqueName)) {
                    val dot = cleanBase.lastIndexOf('.')
                    uniqueName = if (dot > 0) {
                        "${cleanBase.substring(0, dot)}_$suffix${cleanBase.substring(dot)}"
                    } else {
                        "${cleanBase}_$suffix"
                    }
                    suffix++
                }
                zos.putNextEntry(ZipEntry(uniqueName))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    fun inspectZipBytes(zipBytes: ByteArray, maxEntries: Int = 150): Result<List<ZipEntryInfo>> = runCatching {
        val out = mutableListOf<ZipEntryInfo>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null && out.size < maxEntries) {
                val safeName = sanitizeEntryName(entry.name)
                requireNotNull(safeName) { "تحذير أمني: ملف غير آمن (Zip-Slip): ${entry.name}" }
                if (entry.isDirectory) {
                    out += ZipEntryInfo(safeName, 0L, isDirectory = true)
                } else {
                    val buf = ByteArray(4096)
                    var totalRead = 0L
                    val previewBuf = ByteArrayOutputStream()
                    while (true) {
                        val n = zis.read(buf)
                        if (n <= 0) break
                        totalRead += n
                        if (previewBuf.size() < 2048) {
                            previewBuf.write(buf, 0, minOf(n, 2048 - previewBuf.size()))
                        }
                        if (totalRead > 25L * 1024L * 1024L) break
                    }
                    val ext = safeName.substringAfterLast('.', "").lowercase()
                    val preview = if (ext in TEXT_EXTENSIONS || totalRead in 1..4096) {
                        val s = previewBuf.toByteArray().toString(Charsets.UTF_8)
                        if (s.any { it.code < 9 || (it.code in 14..31) }) "" else s.take(300)
                    } else ""
                    out += ZipEntryInfo(safeName, totalRead, isDirectory = false, textPreview = preview)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        out
    }
}
