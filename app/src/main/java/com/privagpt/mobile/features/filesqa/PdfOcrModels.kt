package com.privagpt.mobile.features.filesqa

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.Closeable
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal interface PdfOcrSession : Closeable {
    fun recognize(bitmap: Bitmap): String
}

internal data class OcrModelSpec(val code: String, val bytes: Long, val sha256: String)

private val MODEL_SPECS = listOf(
    OcrModelSpec("ara", 1_432_056, "e3206d3dc87fd50c24a0fb9f01838615911d25168f4e64415244b67d2bb3e729"),
    OcrModelSpec("eng", 4_113_088, "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2")
)

internal fun identifyOcrModel(bytes: Long, digest: String): String? =
    MODEL_SPECS.singleOrNull { it.bytes == bytes && it.sha256 == digest }?.code

private const val MAX_MODEL_BYTES = 4_113_088L

internal object PdfOcrModels {
    fun root(context: Context): File = File(context.noBackupFilesDir, "files-ocr-v1")
    private fun dataFolder(context: Context) = root(context).resolve("tessdata")

    suspend fun install(context: Context, uri: Uri): String {
        val folder = dataFolder(context).apply { mkdirs() }
        val temp = File.createTempFile("model-", ".part", folder)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val source = context.contentResolver.openInputStream(uri) ?: error("Cannot open model")
            var bytes = 0L
            source.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes += count
                        if (bytes > MAX_MODEL_BYTES) error("Invalid model size")
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            val code = identifyOcrModel(bytes, digest.digest().toHex()) ?: error("Unrecognized OCR model")
            currentCoroutineContext().ensureActive()
            Files.move(temp.toPath(), folder.resolve("$code.traineddata").toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return code
        } finally {
            temp.delete()
        }
    }

    suspend fun installedLanguageString(context: Context): String {
        val folder = dataFolder(context)
        return buildList {
            for (spec in MODEL_SPECS) {
                val candidate = folder.resolve("${spec.code}.traineddata")
                if (!candidate.isFile || candidate.length() != spec.bytes) continue
                val digest = MessageDigest.getInstance("SHA-256")
                var bytes = 0L
                candidate.inputStream().use { input ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes += count
                        if (bytes > spec.bytes) break
                        digest.update(buffer, 0, count)
                    }
                }
                if (bytes == spec.bytes && digest.digest().toHex() == spec.sha256) add(spec.code)
            }
        }.joinToString("+")
    }
}

private fun ByteArray.toHex() = joinToString("") { "%02x".format(it.toInt() and 0xff) }
