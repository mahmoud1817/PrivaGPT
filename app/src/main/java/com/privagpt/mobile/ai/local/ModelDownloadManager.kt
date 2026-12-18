package com.privagpt.mobile.ai.local

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class DownloadPhase {
    IDLE,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED
}

data class ModelDownloadState(
    val phase: DownloadPhase = DownloadPhase.IDLE,
    val modelId: String = "",
    val fileName: String = "",
    val url: String = "",
    val expectedSha256: String? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedMbps: Double = 0.0,
    val message: String = "",
    val completedPath: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Optional, resumable model downloader storing weights outside the APK in app-specific storage.
 * Only verified SHA-256 content is reused or promoted; incomplete representations stay in .part files.
 * Resumption requires a matching strong validator and exact byte range before any append.
 */
class ModelDownloadManager internal constructor(
    private val environment: ModelDownloadEnvironment,
    private val client: OkHttpClient
) {
    constructor(context: Context) : this(AndroidModelDownloadEnvironment(context.applicationContext),
        PrivacyFirewall.buildClient("model_download", OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false), auditEachNetworkExchange = true)
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(ModelDownloadState())
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    private val commandLock = Any()
    private val writerGate = Mutex()
    private var runId = 0L
    private var activeJob: Job? = null
    private var cleanupJob: Job? = null
    private var activeCall: Call? = null

    private data class Transfer(
        val id: String, val url: HttpUrl, val name: String, val sha256: String, val exactBytes: Long?
    )

    private data class Paths(val target: File, val part: File, val receipt: File, val lock: File)

    private fun pathsFor(fileName: String): Paths {
        val dir = modelsDirectory()
        return Paths(File(dir, fileName), File(dir, "$fileName.part"),
            File(dir, "$fileName.part.meta"), File(dir, "$fileName.download.lock"))
    }

    private fun availableStorageBytes(): Long = environment.availableBytes(modelsDirectory())

    fun modelsDirectory(): File = environment.directory().also { if (!it.exists()) it.mkdirs() }

    fun availableStorageMb(): Long = runCatching { availableStorageBytes() / MIB }.getOrDefault(0L)

    fun isOnWifiOrUnmetered(): Boolean = environment.isOnWifiOrUnmetered()

    fun isNetworkConnected(): Boolean = environment.isNetworkConnected()

    fun startOrResumeDownload(
        modelId: String,
        url: String,
        fileName: String,
        estimatedSizeMb: Int = 0,
        expectedSha256: String? = null,
        allowMeteredMobileData: Boolean = false,
        onCompleted: (File) -> Unit = {}
    ): Result<Unit> = synchronized(commandLock) {
        if (!fileName.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,179}\\.gguf", RegexOption.IGNORE_CASE))) {
            return@synchronized Result.failure(IllegalArgumentException("Invalid GGUF file name."))
        }
        val safeUrl = url.toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
        } ?: return@synchronized Result.failure(IllegalArgumentException("A model download requires HTTPS without embedded credentials."))
        val curated = CuratedModelCatalog.MODELS.firstOrNull { it.id == modelId }
        val checksum = ModelDownloadIntegrity.sha256(expectedSha256 ?: curated?.sha256)
            ?: return@synchronized Result.failure(IllegalArgumentException("Enter the model publisher’s 64-character SHA-256 checksum."))
        if (curated != null && (curated.downloadUrl != safeUrl.toString() || curated.fileName != fileName ||
                curated.sha256 != checksum)) {
            return@synchronized Result.failure(IllegalArgumentException("The download does not match the pinned model catalog."))
        }
        if (!isNetworkConnected()) {
            return@synchronized Result.failure(IllegalStateException("No active internet connection. Connect to Wi-Fi to download models."))
        }
        if (!allowMeteredMobileData && !isOnWifiOrUnmetered()) {
            return@synchronized Result.failure(MeteredNetworkException("Wi-Fi is recommended for large model downloads."))
        }

        val previousWriter = activeJob
        val previousCleanup = cleanupJob
        val token = ++runId
        activeCall?.cancel()
        activeJob?.cancel()
        val transfer = Transfer(modelId, safeUrl, fileName, checksum, curated?.sizeBytes)
        _state.value = ModelDownloadState(
            phase = DownloadPhase.DOWNLOADING, modelId = modelId, fileName = fileName, url = safeUrl.toString(),
            expectedSha256 = checksum, totalBytes = transfer.exactBytes ?: estimatedSizeMb.toLong().coerceAtLeast(0) * MIB,
            message = "Connecting to download $fileName…"
        )
        // Joining a canceled writer is essential: cancel() alone does not close its output stream.
        activeJob = scope.launch {
            try {
                previousWriter?.join()
                previousCleanup?.join()
                writerGate.withLock {
                    val paths = pathsFor(fileName)
                    RandomAccessFile(paths.lock, "rw").use { lockFile ->
                        lockFile.channel.lock().use {
                            currentCoroutineContext().ensureActive()
                            transferModel(token, transfer, paths, onCompleted)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Exception) {
                publish(token) {
                    it.copy(phase = DownloadPhase.FAILED, speedMbps = 0.0,
                        message = "Download error: ${t.message ?: t.javaClass.simpleName}")
                }
            }
        }
        Result.success(Unit)
    }

    private suspend fun transferModel(token: Long, transfer: Transfer, paths: Paths, onCompleted: (File) -> Unit) {
        val ctx = currentCoroutineContext()
        val source = ModelDownloadIntegrity.sourceId(transfer.url.toString(), transfer.sha256)
        if (paths.target.isFile && verify(paths.target, transfer.sha256, transfer.exactBytes) { ctx.ensureActive() }) {
            discard(paths)
            complete(token, paths.target, onCompleted)
            return
        }
        val receipt = ModelDownloadIntegrity.readReceipt(paths.receipt, source, transfer.exactBytes)
        val offset = paths.part.length().takeIf {
            receipt != null && it in 1..receipt.totalBytes
        } ?: 0L
        if (receipt != null && offset == receipt.totalBytes) {
            verifyAndCommit(token, transfer, paths, offset, onCompleted)
            return
        }
        if (offset == 0L) discard(paths)
        val resume = receipt?.takeIf { offset > 0 }
        // When a validator or range changes, discard the old prefix and retry once from offset 0.
        val completed = downloadResponse(token, transfer, paths, source, resume, offset)
            ?: run {
                discard(paths)
                downloadResponse(token, transfer, paths, source, null, 0L)
                    ?: error("The server did not provide a complete model response.")
            }
        verifyAndCommit(token, transfer, paths, completed, onCompleted)
    }

    private suspend fun downloadResponse(
        token: Long, transfer: Transfer, paths: Paths, source: String,
        receipt: ModelDownloadIntegrity.Receipt?, offset: Long
    ): Long? {
        val ctx = currentCoroutineContext()
        val request = Request.Builder().url(transfer.url).header("Accept-Encoding", "identity").apply {
            if (receipt != null) {
                header("Range", "bytes=$offset-")
                header("If-Range", receipt.etag)
            }
        }.build()
        val call = client.newCall(request)
        synchronized(commandLock) {
            ctx.ensureActive()
            if (token != runId) throw CancellationException("Model download replaced")
            activeCall = call
        }
        try {
            call.execute().use { response ->
                ctx.ensureActive()
                val body = response.body ?: error("Empty download response.")
                val encoding = response.header("Content-Encoding")
                if (encoding != null && !encoding.equals("identity", ignoreCase = true)) {
                    if (receipt != null) return null
                    error("The model server returned unsupported content encoding.")
                }
                val contentLength = body.contentLength()
                val start: Long
                val total: Long
                val etag = ModelDownloadIntegrity.strongEtag(response.header("ETag"))
                when (response.code) {
                    200 -> {
                        // Range may have been ignored or If-Range failed. Never append a 200.
                        start = 0L
                        total = transfer.exactBytes ?: contentLength
                        if (!ModelDownloadIntegrity.validByteCount(total) ||
                            (contentLength >= 0 && contentLength != total)) {
                            discard(paths)
                            error("The server returned a missing or incorrect model size.")
                        }
                        discard(paths)
                    }
                    206 -> {
                        if (receipt == null) error("Unexpected partial model response.")
                        if (!ModelDownloadIntegrity.canAppend(receipt, offset, response.header("Content-Range"), etag, contentLength)) return null
                        start = offset
                        total = receipt.totalBytes
                    }
                    412, 416 -> if (receipt != null) return null else error("Download failed (HTTP ${response.code}).")
                    else -> error("Download failed (HTTP ${response.code}).")
                }
                val remaining = total - start
                val free = availableStorageBytes()
                if (free < remaining + STORAGE_BUFFER_MB * MIB) {
                    error("Not enough free storage (${free / MIB} MiB free; ${(remaining + STORAGE_BUFFER_MB * MIB + MIB - 1) / MIB} MiB required).")
                }
                if (start == 0L && etag != null) {
                    ModelDownloadIntegrity.writeReceipt(paths.receipt, ModelDownloadIntegrity.Receipt(source, etag, total))
                }
                publish(token) { it.copy(downloadedBytes = start, totalBytes = total, speedMbps = 0.0) }
                var written = start
                var lastReportMs = System.nanoTime()
                var lastReportBytes = written
                val buf = ByteArray(128 * 1024)
                try {
                    body.byteStream().use { input ->
                        FileOutputStream(paths.part, start != 0L).use { output ->
                            while (true) {
                                ctx.ensureActive()
                                val read = input.read(buf)
                                if (read == -1) break
                                if (read > total - written) throw InvalidBodyException()
                                output.write(buf, 0, read)
                                written += read
                                val now = System.nanoTime()
                                val dt = now - lastReportMs
                                if (dt >= 350_000_000L) {
                                    val rate = (written - lastReportBytes).toDouble() / MIB / (dt / 1_000_000_000.0)
                                    lastReportMs = now
                                    lastReportBytes = written
                                    publish(token) {
                                        it.copy(downloadedBytes = written, totalBytes = total, speedMbps = rate,
                                            message = formatProgress(written, total, rate))
                                    }
                                }
                            }
                            output.fd.sync()
                        }
                    }
                } catch (_: InvalidBodyException) {
                    discard(paths)
                    error("The model response exceeded its declared size.")
                }
                ctx.ensureActive()
                if (written != total || paths.part.length() != total) {
                    error("The model response ended early; retry to resume if supported.")
                }
                return written
            }
        } finally {
            synchronized(commandLock) { if (activeCall === call) activeCall = null }
        }
    }

    private suspend fun verifyAndCommit(
        token: Long, transfer: Transfer, paths: Paths, total: Long, onCompleted: (File) -> Unit
    ) {
        val ctx = currentCoroutineContext()
        publish(token) {
            it.copy(phase = DownloadPhase.VERIFYING, downloadedBytes = total, totalBytes = total,
                speedMbps = 0.0, message = "Verifying GGUF header and SHA-256…")
        }
        if (!verify(paths.part, transfer.sha256, transfer.exactBytes ?: total) { ctx.ensureActive() }) {
            discard(paths)
            error("The GGUF header, size or SHA-256 does not match. The bad partial was removed.")
        }
        synchronized(commandLock) {
            ctx.ensureActive()
            if (token != runId) throw CancellationException("Model download replaced")
            // Same directory and atomic only; never expose an incomplete copy to the model scanner.
            ModelDownloadIntegrity.atomicReplace(paths.part, paths.target)
            paths.receipt.delete()
            complete(token, paths.target, onCompleted)
        }
    }

    private fun verify(file: File, expectedSha: String, expectedBytes: Long?, ensureActive: () -> Unit): Boolean {
        val size = file.length()
        if (!ModelDownloadIntegrity.validByteCount(size) || (expectedBytes != null && size != expectedBytes)) return false
        val valid = FileInputStream(file).use { GgufHeaderParser.parse(it).valid }
        return valid && ModelDownloadIntegrity.digestFile(file, ensureActive) == expectedSha
    }

    private fun complete(token: Long, file: File, onCompleted: (File) -> Unit) = synchronized(commandLock) {
        if (token != runId) return@synchronized
        val bytes = file.length()
        _state.value = _state.value.copy(
            phase = DownloadPhase.COMPLETED, downloadedBytes = bytes, totalBytes = bytes, speedMbps = 0.0,
            message = "Verified SHA-256: ${file.name}", completedPath = file.absolutePath
        )
        runCatching { onCompleted(file) }
        Unit
    }

    private fun publish(token: Long, update: (ModelDownloadState) -> ModelDownloadState) = synchronized(commandLock) {
        if (token == runId) _state.update(update)
    }

    private fun discard(paths: Paths) {
        if ((paths.part.exists() && !paths.part.delete()) || (paths.receipt.exists() && !paths.receipt.delete())) {
            error("The old partial download could not be removed.")
        }
    }

    fun pauseDownload() = synchronized(commandLock) {
        if (_state.value.phase != DownloadPhase.DOWNLOADING && _state.value.phase != DownloadPhase.VERIFYING) return@synchronized
        ++runId
        activeCall?.cancel()
        activeJob?.cancel()
        _state.update { it.copy(phase = DownloadPhase.PAUSED, speedMbps = 0.0, message = "Paused — tap Resume to continue") }
    }

    fun cancelAndCleanPartial() = synchronized(commandLock) {
        val token = ++runId
        val writer = activeJob
        val cleaner = cleanupJob
        val fn = _state.value.fileName
        activeCall?.cancel()
        writer?.cancel()
        _state.value = ModelDownloadState(message = "Download cancelled")
        if (fn.isNotBlank()) cleanupJob = scope.launch {
            writer?.join()
            cleaner?.join()
            try {
                writerGate.withLock {
                    val paths = pathsFor(fn)
                    RandomAccessFile(paths.lock, "rw").use { lockFile ->
                        lockFile.channel.lock().use { discard(paths) }
                    }
                }
            } catch (e: Exception) {
                publish(token) { it.copy(phase = DownloadPhase.FAILED, message = "Unable to remove the partial download.") }
            }
        }
    }

    private class InvalidBodyException : Exception()

    private fun formatProgress(doneBytes: Long, totalBytes: Long, speedMbPerSec: Double): String {
        val doneMb = doneBytes / (1024.0 * 1024.0)
        val totalMb = totalBytes / (1024.0 * 1024.0)
        return if (totalBytes > 0L) {
            val pct = ((doneBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
            String.format(Locale.US, "%d%% (%.0f / %.0f MB) • %.1f MB/s", pct, doneMb, totalMb, speedMbPerSec)
        } else {
            String.format(Locale.US, "%.0f MB • %.1f MB/s", doneMb, speedMbPerSec)
        }
    }

    class MeteredNetworkException(message: String) : Exception(message)

    companion object {
        private const val STORAGE_BUFFER_MB = 256L
        private const val MIB = 1024L * 1024L
    }
}

internal interface ModelDownloadEnvironment {
    fun directory(): File
    fun availableBytes(directory: File): Long
    fun isOnWifiOrUnmetered(): Boolean
    fun isNetworkConnected(): Boolean
}

private class AndroidModelDownloadEnvironment(private val context: Context) : ModelDownloadEnvironment {
    override fun directory(): File = context.getExternalFilesDir("models") ?: File(context.filesDir, "models")
    override fun availableBytes(directory: File): Long = StatFs(directory.absolutePath).availableBytes

    override fun isOnWifiOrUnmetered(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) || !cm.isActiveNetworkMetered
    }.getOrDefault(false)

    override fun isNetworkConnected(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)
}
