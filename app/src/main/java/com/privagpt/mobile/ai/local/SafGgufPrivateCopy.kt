package com.privagpt.mobile.ai.local

import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Private scratch space only; published files are never used as a cache hit. */
internal class SafGgufPrivateCopy(private val directory: File) {
    suspend fun <T> withFreshCopy(
        uriIdentity: String,
        expectedSize: Long?,
        openSource: () -> InputStream,
        validate: (File) -> Unit,
        consume: (File) -> T
    ): T = processMutex.withLock {
        check(directory.mkdirs() || directory.isDirectory) { "Cannot create model scratch storage." }
        RandomAccessFile(File(directory, "copy.lock"), "rw").use { lockFile ->
            val channel = lockFile.channel
            var lease = channel.tryLock()
            while (lease == null) {
                delay(50)
                lease = channel.tryLock()
            }
            lease.use {
                coroutineContext.ensureActive()
                // A previous process may have died before its finally block. The next writer removes
                // abandoned files under the same lock, never by looking up a provider display name.
                directory.listFiles().orEmpty().filter {
                    it.isFile && (it.name.startsWith("saf-") || it.name.startsWith("pending-"))
                }.forEach { Files.deleteIfExists(it.toPath()) }
                val maxBytes = minOf(MAX_COPY_BYTES, (directory.usableSpace - STORAGE_RESERVE).coerceAtLeast(0))
                require(maxBytes >= MIN_BYTES && (expectedSize == null || expectedSize in MIN_BYTES..maxBytes)) {
                    "Insufficient storage, or invalid size, for a private GGUF copy."
                }
                val temp = File.createTempFile("pending-", ".part", directory)
                var published: File? = null
                var keepPublished = false
                try {
                    val hash = MessageDigest.getInstance("SHA-256")
                    var copied = 0L
                    openSource().use { source ->
                        FileOutputStream(temp).use { output ->
                            val buffer = ByteArray(256 * 1024)
                            val limit = expectedSize ?: maxBytes
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = source.read(buffer)
                                if (n < 0) break
                                check(n > 0 && n <= limit - copied) { "GGUF source exceeded its expected size." }
                                output.write(buffer, 0, n)
                                hash.update(buffer, 0, n)
                                copied += n
                            }
                            check(copied >= MIN_BYTES && (expectedSize == null || expectedSize == copied)) {
                                "Incomplete GGUF copy."
                            }
                            output.fd.sync()
                        }
                    }
                    check(temp.length() == copied) { "GGUF copy size changed." }
                    validate(temp)
                    coroutineContext.ensureActive()
                    val uriHash = MessageDigest.getInstance("SHA-256").digest(uriIdentity.toByteArray(Charsets.UTF_8))
                    val dest = File(directory, "saf-${uriHash.toHex()}-${hash.digest().toHex()}.gguf")
                    Files.move(temp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    published = dest
                    coroutineContext.ensureActive()
                    val result = consume(dest)
                    keepPublished = true
                    result
                } finally {
                    temp.delete()
                    if (!keepPublished) published?.delete()
                }
            }
        }
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    private companion object {
        val processMutex = Mutex()
        const val MIN_BYTES = 25L
        const val STORAGE_RESERVE = 64L * 1024 * 1024
        const val MAX_COPY_BYTES = 64L * 1024 * 1024 * 1024
    }
}
