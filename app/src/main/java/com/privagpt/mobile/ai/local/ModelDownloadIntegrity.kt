package com.privagpt.mobile.ai.local

import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.Properties

/** A partial is resumable only if both the request and the server representation still match. */
internal object ModelDownloadIntegrity {
    const val MAX_MODEL_BYTES: Long = 40L * 1024L * 1024L * 1024L
    private val SHA = Regex("[0-9a-f]{64}")
    private val ETAG = Regex("\"[!#-~]+\"")
    private val RANGE = Regex("bytes ([0-9]{1,18})-([0-9]{1,18})/([0-9]{1,18})")

    data class Receipt(val sourceId: String, val etag: String, val totalBytes: Long)

    fun sha256(raw: String?): String? = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf(SHA::matches)

    fun strongEtag(raw: String?): String? =
        raw?.trim()?.takeIf { it.length <= 256 && ETAG.matches(it) }

    fun sourceId(url: String, sha256: String): String =
        hex(MessageDigest.getInstance("SHA-256").digest((url + "\n" + sha256).toByteArray(Charsets.UTF_8)))

    fun validByteCount(total: Long): Boolean = total in 1..MAX_MODEL_BYTES

    fun canAppend(receipt: Receipt, offset: Long, contentRange: String?, etag: String?, contentLength: Long): Boolean {
        if (!validByteCount(receipt.totalBytes) || offset !in 1 until receipt.totalBytes) return false
        if (strongEtag(etag) != receipt.etag) return false
        if (contentLength < -1L) return false
        val groups = RANGE.matchEntire(contentRange?.trim().orEmpty())?.groupValues ?: return false
        val start = groups[1].toLongOrNull() ?: return false
        val end = groups[2].toLongOrNull() ?: return false
        val total = groups[3].toLongOrNull() ?: return false
        return start == offset && total == receipt.totalBytes && end == total - 1 &&
            (contentLength == -1L || contentLength == total - offset)
    }

    fun readReceipt(file: File, sourceId: String, expectedBytes: Long?): Receipt? = runCatching {
        if (!file.isFile || file.length() !in 1..4096) return@runCatching null
        val props = Properties()
        file.inputStream().use { props.load(it) }
        if (props.getProperty("source") != sourceId) return@runCatching null
        val etag = strongEtag(props.getProperty("etag")) ?: return@runCatching null
        val size = props.getProperty("size")?.toLongOrNull()?.takeIf(::validByteCount) ?: return@runCatching null
        if (expectedBytes != null && size != expectedBytes) return@runCatching null
        Receipt(sourceId, etag, size)
    }.getOrNull()

    fun writeReceipt(file: File, receipt: Receipt) {
        val temp = File.createTempFile("model-resume-", ".tmp", file.parentFile)
        try {
            val props = Properties().apply {
                setProperty("source", receipt.sourceId)
                setProperty("etag", receipt.etag)
                setProperty("size", receipt.totalBytes.toString())
            }
            temp.outputStream().use { out ->
                props.store(out, null)
                out.fd.sync()
            }
            atomicReplace(temp, file)
        } finally {
            temp.delete()
        }
    }

    fun digestFile(file: File, checkActive: () -> Unit = {}): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(128 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                checkActive()
                val count = input.read(buf)
                if (count < 0) break
                digest.update(buf, 0, count)
            }
        }
        return hex(digest.digest())
    }

    fun atomicReplace(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
