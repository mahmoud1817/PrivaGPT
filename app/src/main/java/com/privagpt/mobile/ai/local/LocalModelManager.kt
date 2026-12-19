package com.privagpt.mobile.ai.local

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.documentfile.provider.DocumentFile
import com.llamatik.library.platform.LlamaBridge
import com.privagpt.mobile.ai.common.LocalModelInfo
import com.privagpt.mobile.ai.common.LocalModelFormat
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.ai.common.isLikelyGenerative
import com.privagpt.mobile.ai.common.generationBlock
import com.privagpt.mobile.ai.common.GenerationBlock
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.core.hardware.DeviceTier
import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.core.hardware.HardwareProfiler
import com.privagpt.mobile.core.security.SecureKeyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class LocalRuntimeState(
    val discoveredModels: List<LocalModelInfo> = emptyList(),
    val loadedModelPath: String? = null,
    val loadedModelName: String = "",
    val loadedArchitecture: String = "unknown",
    val loadedFinetuneType: String? = null,
    val isLoading: Boolean = false,
    val lastLoadMs: Long? = null,
    val lastTokPerSec: Double? = null,
    val statusNote: String = "No local model loaded (On-Demand ready)",
    val loadedFormat: LocalModelFormat? = null,
    val loadedModelBytes: Long? = null,
    val loadGeneration: Long? = null,
)

/**
 * Discovers GGUF models from `/sdcard/PrivaGPT/models/`, `/sdcard/Download/`, `filesDir/models/`, and SAF URIs.
 * Handles FUSE/SAF descriptor fallback seamlessly, enforces Entry-Tier RAM safety via mmap +
 * On-Demand Load / Idle-Unload + onTrimMemory eviction, and tracks live model architecture metadata.
 */
class LocalModelManager(
    context: Context,
    private val keyStore: SecureKeyStore
) : ComponentCallbacks2 {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val modelMutex = Mutex()
    private val liteRtImportMutex = Mutex()
    private val inferenceMutex = Mutex()
    private val loadGeneration = AtomicLong()
    internal val liteRtRuntime by lazy {
        LiteRtLocalRuntime(appContext) { backend ->
            val note = when (backend) {
                LiteRtBackendOutcome.CPU -> "LiteRT CPU"
                LiteRtBackendOutcome.CPU_FALLBACK ->
                    AppLocale.pick("تعذّر تسريع NPU؛ التشغيل على CPU", "NPU unavailable · using LiteRT CPU")
                LiteRtBackendOutcome.NPU_EXPERIMENTAL ->
                    AppLocale.pick("آخر رد عبر مسار NPU التجريبي", "Last response: experimental NPU backend")
            }
            _state.update { it.copy(statusNote = "${it.loadedModelName} • $note") }
        }
    }
    private val activeGenerating = AtomicBoolean(false)
    private var idleUnloadJob: Job? = null
    private var activeSafFd: ParcelFileDescriptor? = null

    private val _state = MutableStateFlow(LocalRuntimeState())
    val state: StateFlow<LocalRuntimeState> = _state.asStateFlow()

    init {
        appContext.registerComponentCallbacks(this)
    }

    suspend fun scanModels(profile: HardwareProfile): List<LocalModelInfo> = withContext(Dispatchers.IO) {
        val found = mutableListOf<LocalModelInfo>()
        val scanDirs = listOfNotNull(
            File(Environment.getExternalStorageDirectory(), "PrivaGPT/models"),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            appContext.getExternalFilesDir("models"),
            File(appContext.filesDir, "models")
        ).distinctBy { it.absolutePath }

        for (dir in scanDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            dir.listFiles()
                ?.filter { it.isFile && (it.extension.equals("gguf", true) || it.extension.equals("litertlm", true)) }
                ?.forEach { file ->
                    ModelIntegrityVerifier.inspectLocalFile(file, profile)?.let { found.add(it) }
                }
        }

        val persistedPaths = (keyStore.importedSafModels() +
            keyStore.selectedLocalModelPath +
            ModelRole.entries.map(keyStore::localModelForRole)).filter(String::isNotBlank)
        persistedPaths.forEach { path ->
            if (found.none { it.pathOrUri == path }) {
                val inspected = inspectModel(path, profile)
                inspected?.let { found.add(it) }
            }
        }

        val dedup = found.distinctBy { it.pathOrUri }
        _state.update { it.copy(discoveredModels = dedup) }
        dedup
    }

    suspend fun importOrSelectSafModel(uri: Uri, profile: HardwareProfile, selectAsChatIfUnset: Boolean = true): Result<LocalModelInfo> =
        withContext(Dispatchers.IO) {
            try {
                val inspected = inspectSafUri(uri, profile) ?: error("Selected file is not accessible.")
                check(inspected.isValidLocalModel) { "Selected file failed GGUF or LiteRT-LM header verification." }
                val info = if (inspected.format == LocalModelFormat.LITERT_LM) {
                    prepareLiteRtModelPath(uri.toString(), profile).getOrThrow()
                    requireNotNull(inspectSafUri(uri, profile))
                } else {
                    runCatching {
                        appContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    inspected
                }
                keyStore.addImportedSafModel(uri.toString())
                if (selectAsChatIfUnset && keyStore.selectedLocalModelPath.isBlank() && isLikelyGenerative(info)) {
                    keyStore.selectedLocalModelPath = uri.toString()
                }
                scanModels(profile)
                Result.success(info)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }

    /** Re-read model metadata independently of UI and preferences before native inference. */
    internal fun inspectModel(pathOrUri: String, profile: HardwareProfile): LocalModelInfo? =
        if (pathOrUri.startsWith("content://")) inspectSafUri(Uri.parse(pathOrUri), profile)
        else ModelIntegrityVerifier.inspectLocalFile(File(pathOrUri), profile)

    /**
     * LiteRT-LM needs a real filename. For SAF, keep one immutable app-private snapshot per URI.
     * An interrupted write never becomes a discoverable model, including across app processes.
     */
    internal suspend fun prepareLiteRtModelPath(pathOrUri: String, profile: HardwareProfile): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                if (!pathOrUri.startsWith("content://")) {
                    val file = File(pathOrUri)
                    val info = ModelIntegrityVerifier.inspectLocalFile(file, profile)
                    check(info?.format == LocalModelFormat.LITERT_LM && isLikelyGenerative(info)) {
                        "A compatible LiteRT-LM text-generation model is required."
                    }
                    return@withContext Result.success(file.absolutePath)
                }
                val uri = Uri.parse(pathOrUri)
                liteRtImportMutex.withLock {
                    val model = liteRtPrivateFile(uri)
                    val dir = model.parentFile ?: error("Private model folder missing.")
                    if (!dir.isDirectory) dir.mkdirs()
                    check(dir.isDirectory) { "Unable to prepare private model storage." }
                    RandomAccessFile(File(dir, ".lock"), "rw").channel.use { channel ->
                        channel.lock().use {
                            val cached = ModelIntegrityVerifier.inspectLocalFile(model, profile)
                            if (cached?.format == LocalModelFormat.LITERT_LM && isLikelyGenerative(cached)) {
                                return@withLock Result.success(model.absolutePath)
                            }
                            dir.listFiles()?.filter { f -> f.name.endsWith(".partial") }?.forEach { f -> f.delete() }
                            val info = inspectSafUri(uri, profile) ?: error("Selected model is not accessible.")
                            check(info.format == LocalModelFormat.LITERT_LM && isLikelyGenerative(info)) {
                                "A compatible LiteRT-LM text-generation model is required."
                            }
                            val minFree = 64L * 1024 * 1024
                            val maxBytes = 16L * 1024 * 1024 * 1024
                            val expected = info.sizeBytes
                            check(expected in 0..maxBytes && dir.usableSpace >= maxOf(minFree, expected + minFree)) {
                                "Not enough space for a private copy of the local model."
                            }
                            val temporary = File.createTempFile("model-", ".partial", dir)
                            try {
                                val input = appContext.contentResolver.openInputStream(uri) ?: error("Could not open selected file.")
                                input.use { source ->
                                    FileOutputStream(temporary).use { out ->
                                        val buffer = ByteArray(512 * 1024)
                                        var bytes = 0L
                                        while (true) {
                                            coroutineContext.ensureActive()
                                            val n = source.read(buffer)
                                            if (n < 0) break
                                            check(n > 0 && bytes + n <= maxBytes &&
                                                (expected <= 0 || bytes + n <= expected) && dir.usableSpace >= n + minFree) {
                                                "The file grew unexpectedly or private storage is full."
                                            }
                                            out.write(buffer, 0, n)
                                            bytes += n
                                        }
                                        check(expected <= 0 || bytes == expected) { "Selected file changed or the read was incomplete." }
                                        out.fd.sync()
                                    }
                                }
                                val verified = ModelIntegrityVerifier.inspectLocalFile(temporary, profile)
                                check(verified?.format == LocalModelFormat.LITERT_LM && isLikelyGenerative(verified)) {
                                    "Copied file failed LiteRT-LM text container verification."
                                }
                                coroutineContext.ensureActive()
                                Files.move(temporary.toPath(), model.toPath(),
                                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                                runCatching { File(dir, "display-name").writeText(info.displayName.take(240)) }
                                Result.success(model.absolutePath)
                            } finally {
                                temporary.delete()
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }

    private fun liteRtPrivateFile(uri: Uri): File {
        val key = MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(File(appContext.filesDir, "litertlm-models/$key"), "model.litertlm")
    }

    suspend fun ensureModelLoaded(
        modelPathOrUri: String,
        profile: HardwareProfile
    ): Result<String> = inferenceMutex.withLock {
        loadModelUnderInferenceLock(modelPathOrUri, profile)
    }

    internal data class BenchmarkLoad(val millis: Long, val runtime: LocalRuntimeState)

    /** A runtime-cold load. Repeats may unload only the exact model instance the benchmark loaded. */
    internal suspend fun benchmarkLoadUnloadedModel(
        modelPathOrUri: String,
        profile: HardwareProfile,
        previousLoadGeneration: Long?,
    ): BenchmarkLoad = inferenceMutex.withLock {
        val before = _state.value
        check(allowsRuntimeColdBenchmark(
            modelPathOrUri, keyStore.selectedLocalModelPath, previousLoadGeneration,
            before.loadedModelPath, before.loadGeneration, before.isLoading
        )) { "Runtime changed during unloaded-model benchmark." }
        if (before.loadedModelPath != null) {
            modelMutex.withLock { unloadInternal("Benchmark repeat") }
        }
        val actualProfile = HardwareProfiler.profile(appContext)
        val info = inspectModel(modelPathOrUri, actualProfile) ?: error("Model metadata unavailable.")
        check(!actualProfile.lowMemoryFlag && CuratedModelCatalog.evaluateFit(info.sizeMb, actualProfile) != ModelFit.WONT_FIT) {
            "The model is too large for the current memory budget."
        }
        val startNs = android.os.SystemClock.elapsedRealtimeNanos()
        loadModelUnderInferenceLock(modelPathOrUri, profile).getOrThrow()
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        BenchmarkLoad((android.os.SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L, _state.value)
    }

    private suspend fun loadModelUnderInferenceLock(
        modelPathOrUri: String,
        profile: HardwareProfile
    ): Result<String> = modelMutex.withLock {
        withContext(Dispatchers.IO) {
            var newGgufInitialized = false
            var newLiteRtInitialized = false
            runCatching {
                // The system assistant uses :core only to forward requests to the main
                // app UI. Never let a second process initialize another native runtime.
                check(Application.getProcessName() == appContext.packageName) {
                    "Open PrivaGPT to use a local model."
                }
                val target = modelPathOrUri.ifBlank { keyStore.selectedLocalModelPath }
                if (target.isBlank()) {
                    error("No local model selected. Import a .gguf or .litertlm model in AI Engine.")
                }

                // Re-read the actual file, not the UI's discovery cache: preferences, SAF
                // imports and direct loads must all pass before any llama.cpp warm-up.
                val info = inspectModel(target, profile)
                    ?: error(AppLocale.pick(GenerationBlock.INVALID.ar, GenerationBlock.INVALID.en))
                if (info.format == LocalModelFormat.LITERT_LM && liteRtLooksAcceleratorOnly(info.displayName)) {
                    error(liteRtRuntime.npuAvailabilityReason())
                }
                val blocked = generationBlock(info)
                if (blocked != null) {
                    error(AppLocale.pick(blocked.ar, blocked.en))
                }

                if (_state.value.loadedModelPath == target) {
                    scheduleIdleUnload(profile)
                    return@runCatching _state.value.loadedModelName
                }

                guardRuntimeFormatSwitch(info.format, liteRtRuntime.health)
                unloadInternal("Switching model")

                if (info.format == LocalModelFormat.LITERT_LM) {
                    liteRtRuntime.checkLiteRtHealthy()
                    val start = System.currentTimeMillis()
                    val size = info.sizeBytes
                    val live = HardwareProfiler.profile(appContext)
                    check(liteRtRamHeadroom(size, live.availRamMb, live.tier, live.lowMemoryFlag)) {
                        "Not enough available RAM for this LiteRT model. Close other apps or choose a smaller model."
                    }
                    _state.update { it.copy(isLoading = true, statusNote = "Preparing local LiteRT model…") }
                    val path = prepareLiteRtModelPath(target, profile).getOrThrow()
                    val contextSize = keyStore.resolvedLocalContextSize(profile).coerceIn(512, 2048)
                    val threads = keyStore.resolvedLocalThreads(profile).coerceIn(1, profile.cpuCores)
                    liteRtRuntime.load(path, contextSize, threads, info.displayName)
                    newLiteRtInitialized = true
                    val elapsed = System.currentTimeMillis() - start
                    _state.update {
                        it.copy(
                            loadedModelPath = target, loadedModelName = info.displayName,
                            loadedArchitecture = info.architecture, loadedFormat = LocalModelFormat.LITERT_LM,
                            loadedModelBytes = info.sizeBytes.takeIf { it > 0 }, loadGeneration = loadGeneration.incrementAndGet(),
                            isLoading = false, lastLoadMs = elapsed, lastTokPerSec = null,
                            statusNote = "Ready: ${info.displayName} • LiteRT CPU (${elapsed}ms)"
                        )
                    }
                    scheduleIdleUnload(profile)
                    return@runCatching info.displayName
                }

                _state.update { it.copy(isLoading = true, statusNote = "Mapping GGUF into memory (mmap)...") }
                val startMs = System.currentTimeMillis()

                var ctxLen = keyStore.resolvedLocalContextSize(profile).coerceIn(512, maxOf(profile.recommendedContextSize, 4096))
                if (keyStore.localContextSize <= 0 && ctxLen > 2048) {
                    // Cap default context to 2048 so initial KV allocation & prompt prefill remain snappy
                    ctxLen = 2048
                }
                val threads = keyStore.resolvedLocalThreads(profile).coerceIn(1, profile.cpuCores)
                val maxTokens = keyStore.resolvedGenerationMaxTokens(profile)
                val temperature = keyStore.generationTemperature.coerceIn(0.0f, 1.5f)
                val batchSize = when (profile.tier) {
                    DeviceTier.ENTRY -> 128
                    DeviceTier.MID -> 256
                    DeviceTier.FLAGSHIP -> 512
                }

                val candidatePaths = resolveCandidatePaths(target)

                fun applyDecodeParams(tokens: Int) = LlamaBridge.updateGenerateParams(
                    temperature = temperature,
                    maxTokens = tokens,
                    topP = 0.92f,
                    topK = 40,
                    repeatPenalty = 1.12f,
                    contextLength = ctxLen,
                    numThreads = threads,
                    useMmap = true,
                    flashAttention = profile.tier != DeviceTier.ENTRY,
                    batchSize = batchSize,
                    gpuLayers = 0
                )

                applyDecodeParams(maxTokens)
                var loadedOk = false
                var usedPath = ""
                var copiedArchitecture: String? = null
                for (candidate in candidatePaths) {
                    coroutineContext.ensureActive()
                    if (!candidate.startsWith("/proc/")) {
                        prewarmFilePageCache(candidate, profile)
                    }
                    _state.update { it.copy(statusNote = "2/3 Initializing llama.cpp native graph...") }
                    val initOk = try {
                        LlamaBridge.initGenerateModel(candidate)
                    } catch (oom: OutOfMemoryError) {
                        closeActiveSafFd()
                        error("Not enough RAM to load this model (${profile.availRamMb}MB free). Pick a smaller model or switch to Cloud / Hybrid.")
                    }
                    if (initOk) {
                        newGgufInitialized = true
                        loadedOk = true
                        usedPath = candidate
                        break
                    }
                    closeActiveSafFd()
                }

                // If FUSE /proc/self/fd failed on SAF URI, fall back to copying into app-private models dir
                if (!loadedOk && target.startsWith("content://")) {
                    _state.update { it.copy(statusNote = "Caching SAF GGUF locally for fast native mmap...") }
                    closeActiveSafFd()
                    val uri = Uri.parse(target)
                    val storage = SafGgufPrivateCopy(File(appContext.cacheDir, "gguf-saf"))
                    usedPath = storage.withFreshCopy(
                        uriIdentity = uri.toString(),
                        expectedSize = info.sizeBytes.takeIf { it > 0 },
                        openSource = {
                            appContext.contentResolver.openInputStream(uri)
                                ?: error("Could not reopen the selected model.")
                        },
                        validate = { copied ->
                            val actual = ModelIntegrityVerifier.inspectLocalFile(copied, profile)
                                ?: error("Could not inspect the copied GGUF.")
                            check(actual.format == LocalModelFormat.GGUF && actual.tensorCount > 0L) {
                                "Invalid GGUF copy."
                            }
                            val reason = generationBlock(actual)
                            if (reason != null) error(AppLocale.pick(reason.ar, reason.en))
                            copiedArchitecture = actual.architecture
                        },
                        consume = { copied ->
                            check(LlamaBridge.initGenerateModel(copied.absolutePath)) {
                                "llama.cpp could not load the validated copy."
                            }
                            newGgufInitialized = true
                            copied.absolutePath
                        }
                    )
                    loadedOk = true
                }

                if (!loadedOk) {
                    closeActiveSafFd()
                    error("llama.cpp failed to load model. Verify valid Q4 GGUF and available RAM.")
                }

                _state.update { it.copy(statusNote = "3/3 Warming CPU threads & KV cache (1-token prefill)...") }
                val warmed = runLocalWarmup(
                    configureWarmup = { applyDecodeParams(1) },
                    generateOneToken = { LlamaBridge.generate("Hi") },
                    restoreDecoding = { applyDecodeParams(maxTokens) },
                    resetSession = { check(LlamaBridge.sessionReset()) { "Could not reset GGUF after warmup." } },
                )
                coroutineContext.ensureActive()
                val elapsed = System.currentTimeMillis() - startMs
                val displayName = resolveDisplayName(target)
                val detectedArch = copiedArchitecture ?: _state.value.discoveredModels
                    .firstOrNull { it.pathOrUri == target }
                    ?.architecture
                    ?: runCatching {
                        FileInputStream(usedPath).use { GgufHeaderParser.parse(it).architecture }
                    }.getOrDefault("unknown")
                val finetune = runCatching { LlamaBridge.getModelFinetuneType() }.getOrNull()

                _state.update {
                    it.copy(
                        loadedModelPath = target,
                        loadedModelName = displayName,
                        loadedArchitecture = detectedArch,
                        loadedFinetuneType = finetune,
                        loadedFormat = LocalModelFormat.GGUF,
                        loadedModelBytes = info.sizeBytes.takeIf { it > 0 },
                        loadGeneration = loadGeneration.incrementAndGet(),
                        isLoading = false,
                        lastLoadMs = elapsed,
                        statusNote = "${if (warmed) "Ready (Warm in RAM)" else "Ready (warmup skipped)"}: $displayName (${elapsed}ms, arch=$detectedArch, ctx=$ctxLen, ${threads}T)"
                    )
                }
                scheduleIdleUnload(profile)
                displayName
            }.onFailure { err ->
                // An unpublished native initialization is still live: clean it up before unlocking.
                if (newGgufInitialized && _state.value.loadedFormat != LocalModelFormat.GGUF) {
                    runCatching { LlamaBridge.shutdown() }.onFailure(err::addSuppressed)
                }
                if (newLiteRtInitialized && _state.value.loadedFormat != LocalModelFormat.LITERT_LM && !liteRtRuntime.isPoisoned) {
                    runCatching { liteRtRuntime.unload() }.onFailure(err::addSuppressed)
                }
                if (_state.value.loadedModelPath == null) closeActiveSafFd()
                _state.update {
                    it.copy(isLoading = false, statusNote = "Load failed: ${err.message}")
                }
                if (err is CancellationException) throw err
            }
        }
    }

    suspend fun <T> withInferenceLock(
        modelPathOrUri: String,
        profile: HardwareProfile,
        requireAlreadyLoaded: Boolean = false,
        expectedLoadGeneration: Long? = null,
        block: suspend () -> T
    ): Result<T> = inferenceMutex.withLock {
        if (requireAlreadyLoaded || expectedLoadGeneration != null) {
            val runtime = _state.value
            if ((expectedLoadGeneration != null && keyStore.selectedLocalModelPath != modelPathOrUri) ||
                !matchesBenchmarkRuntime(modelPathOrUri, expectedLoadGeneration, runtime.loadedModelPath,
                    runtime.loadGeneration, runtime.isLoading)
            ) {
                return@withLock Result.failure(IllegalStateException("Selected model is no longer loaded."))
            }
        } else {
            val loaded = loadModelUnderInferenceLock(modelPathOrUri, profile)
            if (loaded.isFailure) {
                return@withLock Result.failure(loaded.exceptionOrNull() ?: IllegalStateException("Failed to load local model"))
            }
        }
        activeGenerating.set(true)
        try {
            idleUnloadJob?.cancel()
            val out = block()
            Result.success(out)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            activeGenerating.set(false)
            scheduleIdleUnload(profile)
        }
    }

    fun reportSpeed(tokPerSec: Double, ttftMs: Long? = null) {
        _state.update {
            val ttftPart = if (ttftMs != null && ttftMs > 0L) " • TTFT ${ttftMs}ms" else ""
            it.copy(
                lastTokPerSec = tokPerSec,
                statusNote = "${it.loadedModelName} • ${String.format(java.util.Locale.US, "%.1f", tokPerSec)} tok/s$ttftPart"
            )
        }
    }

    /**
     * Bounded prefix prefetch; mmap handles remaining weights. This is best effort and runs on IO.
     * Check cancellation and the soft time limit between regular-file reads.
     */
    private suspend fun prewarmFilePageCache(filePath: String, profile: HardwareProfile) {
        val file = File(filePath)
        if (!file.isFile || !file.canRead() || file.length() <= 0L || profile.lowMemoryFlag) return
        val maxBytes = minOf(
            file.length(),
            64L * 1024 * 1024,
            (profile.availRamMb.coerceAtLeast(0).toLong() * 1024 * 1024) / 16,
        )
        if (maxBytes <= 0L) return
        try {
            FileInputStream(file).use { input ->
                prewarmLocalFile(input, maxBytes, android.os.SystemClock::elapsedRealtime, 750L)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: java.io.IOException) {
            // Native mmap or normal loading decides whether the file is actually usable.
        }
    }

    fun touchActivity(profile: HardwareProfile) {
        if (_state.value.loadedModelPath != null) {
            scheduleIdleUnload(profile)
        }
    }

    /**
     * Resets the active llama.cpp KV session synchronously (must only be called inside withInferenceLock).
     */
    fun resetSessionSynchronously() {
        when (_state.value.loadedFormat) {
            LocalModelFormat.LITERT_LM -> if (!liteRtRuntime.isPoisoned) liteRtRuntime.resetConversation()
            LocalModelFormat.GGUF -> check(LlamaBridge.sessionReset()) { "Could not reset the local model context." }
            null -> Unit
        }
    }

    /**
     * Clears the native KV context cache immediately while keeping GGUF weights warm in memory.
     */
    suspend fun clearContextCache(): Result<String> = withContext(Dispatchers.IO) {
        inferenceMutex.withLock {
            modelMutex.withLock {
                if (_state.value.loadedModelPath == null) {
                    _state.update { it.copy(statusNote = "No local model loaded (KV cache already clean)") }
                    return@withContext Result.success("No local model loaded — KV context cache is already empty.")
                }
                runCatching {
                    resetSessionSynchronously()
                    val note = "${_state.value.loadedModelName} • KV context cleared (warm in RAM)"
                    _state.update { it.copy(statusNote = note) }
                    note
                }
            }
        }
    }

    /**
     * Temporarily overrides GGUF sampling temperature inside an active inference lock (e.g. low
     * temperature 0.15f for deterministic small-model tool calling). Call with null to restore.
     */
    internal fun applyInferenceTemperatureOverride(profile: HardwareProfile, temperatureOverride: Float?) {
        if (_state.value.loadedFormat != LocalModelFormat.GGUF || _state.value.loadedModelPath == null) return
        val ctxLen = keyStore.resolvedLocalContextSize(profile).coerceIn(512, maxOf(profile.recommendedContextSize, 4096))
            .let { if (keyStore.localContextSize <= 0 && it > 2048) 2048 else it }
        val threads = keyStore.resolvedLocalThreads(profile).coerceIn(1, profile.cpuCores)
        val maxTokens = keyStore.resolvedGenerationMaxTokens(profile)
        val temp = (temperatureOverride ?: keyStore.generationTemperature).coerceIn(0.0f, 1.5f)
        val batchSize = when (profile.tier) {
            DeviceTier.ENTRY -> 128
            DeviceTier.MID -> 256
            DeviceTier.FLAGSHIP -> 512
        }
        runCatching {
            LlamaBridge.updateGenerateParams(
                temperature = temp,
                maxTokens = maxTokens,
                topP = if (temperatureOverride != null) 0.85f else 0.92f,
                topK = if (temperatureOverride != null) 20 else 40,
                repeatPenalty = 1.12f,
                contextLength = ctxLen,
                numThreads = threads,
                useMmap = true,
                flashAttention = profile.tier != DeviceTier.ENTRY,
                batchSize = batchSize,
                gpuLayers = 0
            )
        }
    }

    /**
     * Applies updated temperature / maxTokens / ctxLen / threads to the native llama.cpp runtime
     * if a GGUF model is currently loaded (outside any in-flight generation).
     */
    suspend fun applyLiveGenerationParams(profile: HardwareProfile) = withContext(Dispatchers.IO) {
        if (_state.value.loadedFormat != LocalModelFormat.GGUF || _state.value.loadedModelPath == null) return@withContext
        inferenceMutex.withLock {
            modelMutex.withLock {
                if (_state.value.loadedFormat != LocalModelFormat.GGUF || _state.value.loadedModelPath == null) return@withContext
                val ctxLen = keyStore.resolvedLocalContextSize(profile).coerceIn(512, maxOf(profile.recommendedContextSize, 4096))
                val threads = keyStore.resolvedLocalThreads(profile).coerceIn(1, profile.cpuCores)
                val maxTokens = keyStore.resolvedGenerationMaxTokens(profile)
                val temperature = keyStore.generationTemperature.coerceIn(0.0f, 1.5f)
                val batchSize = when (profile.tier) {
                    DeviceTier.ENTRY -> 128
                    DeviceTier.MID -> 256
                    DeviceTier.FLAGSHIP -> 512
                }
                runCatching {
                    LlamaBridge.updateGenerateParams(
                        temperature = temperature,
                        maxTokens = maxTokens,
                        topP = 0.92f,
                        topK = 40,
                        repeatPenalty = 1.12f,
                        contextLength = ctxLen,
                        numThreads = threads,
                        useMmap = true,
                        flashAttention = profile.tier != DeviceTier.ENTRY,
                        batchSize = batchSize,
                        gpuLayers = 0
                    )
                }
            }
        }
    }

    /** Pressure eviction must not disturb generation; a visible manual request may wait. */
    suspend fun unloadModel(
        reason: String = "Manual unload",
        waitForInFlight: Boolean = false
    ): Boolean {
        if (!waitForInFlight && activeGenerating.get()) return false
        return withLocalModelReleaseLocks(inferenceMutex, modelMutex) {
            withContext(Dispatchers.IO) {
                unloadInternal(reason, manual = waitForInFlight)
            }
        }
    }

    private fun unloadInternal(reason: String, manual: Boolean = false): Boolean {
        idleUnloadJob?.cancel()
        if (_state.value.loadedModelPath != null && !activeGenerating.get()) {
            when (_state.value.loadedFormat) {
                LocalModelFormat.LITERT_LM -> if (!liteRtRuntime.isPoisoned) liteRtRuntime.unload()
                LocalModelFormat.GGUF -> {
                    LlamaBridge.shutdown()
                    File(appContext.cacheDir, "gguf-saf")
                        .listFiles()
                        ?.filter { it.name.startsWith("saf-") && it.name.endsWith(".gguf") }
                        ?.forEach { runCatching { it.delete() } }
                }
                null -> error("Unknown active local runtime; restart before loading another model.")
            }
            closeActiveSafFd()
            _state.update {
                it.copy(
                    loadedModelPath = null,
                    loadedModelName = "",
                    loadedArchitecture = "unknown",
                    loadedFinetuneType = null,
                    loadedFormat = null,
                    loadedModelBytes = null,
                    loadGeneration = null,
                    lastLoadMs = null,
                    lastTokPerSec = null,
                    isLoading = false,
                    statusNote = if (manual) AppLocale.pick("النموذج غير محمّل في الذاكرة", "No model is loaded in memory")
                        else AppLocale.pick("فُرّغ النموذج من الذاكرة تلقائيًا", "Model unloaded from memory ($reason)")
                )
            }
            return true
        }
        return false
    }

    private fun scheduleIdleUnload(profile: HardwareProfile) {
        idleUnloadJob?.cancel()
        val timeoutSec = keyStore.resolvedIdleUnloadSec(profile)
            .coerceIn(30, maxOf(profile.idleUnloadTimeoutSec, 600))
        idleUnloadJob = scope.launch {
            delay(timeoutSec * 1000L)
            if (activeGenerating.get()) {
                scheduleIdleUnload(profile)
                return@launch
            }
            inferenceMutex.withLock {
                modelMutex.withLock {
                    unloadInternal("Auto-unloaded after ${timeoutSec}s idle")
                }
            }
        }
    }

    private fun resolveCandidatePaths(pathOrUri: String): List<String> {
        if (!pathOrUri.startsWith("content://")) {
            val file = File(pathOrUri)
            if (!file.exists()) error("Model file missing: $pathOrUri")
            return listOf(file.absolutePath)
        }

        val candidates = mutableListOf<String>()
        val uri = Uri.parse(pathOrUri)

        // A SAF handle is the only direct path for a selected document. Never
        // substitute a same-named private copy or resolve the document ID as a path.
        // Also offer /proc/self/fd/<fd>
        runCatching {
            val pfd = appContext.contentResolver.openFileDescriptor(uri, "r")
            if (pfd != null) {
                closeActiveSafFd()
                activeSafFd = pfd
                val fdPath = "/proc/self/fd/${pfd.fd}"
                if (File(fdPath).exists()) candidates.add(fdPath)
            }
        }
        return candidates.distinct()
    }

    private fun closeActiveSafFd() {
        runCatching { activeSafFd?.close() }
        activeSafFd = null
    }

    private fun inspectSafUri(uri: Uri, profile: HardwareProfile): LocalModelInfo? = runCatching {
        val model = liteRtPrivateFile(uri)
        val cached = ModelIntegrityVerifier.inspectLocalFile(model, profile)
        if (cached?.isValidLiteRtLm == true) {
            val title = runCatching { File(model.parentFile, "display-name").readText().trim().take(240) }
                .getOrNull().orEmpty().ifBlank { "Imported LiteRT-LM model" }
            return cached.copy(displayName = title, pathOrUri = uri.toString())
        }
        val doc = DocumentFile.fromSingleUri(appContext, uri)
        val size = doc?.length()?.takeIf { it > 0 } ?: 0L
        val title = doc?.name ?: uri.lastPathSegment ?: "Local model"
        appContext.contentResolver.openInputStream(uri)?.use { ModelIntegrityVerifier.inspectModelStream(it, title, uri.toString(), size, profile) }
    }.getOrNull()

    private fun resolveDisplayName(pathOrUri: String): String {
        if (!pathOrUri.startsWith("content://")) {
            return File(pathOrUri).name
        }
        return DocumentFile.fromSingleUri(appContext, Uri.parse(pathOrUri))?.name ?: "SAF GGUF Model"
    }

    override fun onTrimMemory(level: Int) {
        if (activeGenerating.get()) return
        val minLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND // 40 (highest level dispatched on Android 14–16)
        } else {
            ComponentCallbacks2.TRIM_MEMORY_MODERATE // 60
        }
        if (level < minLevel) return
        val currentAvailMb = HardwareProfiler.profile(appContext).availRamMb
        if (currentAvailMb in 1..850) {
            scope.launch {
                unloadModel("Critical OS memory pressure (avail=${currentAvailMb}MB, level=$level)")
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        if (activeGenerating.get()) return
        val currentAvailMb = HardwareProfiler.profile(appContext).availRamMb
        if (currentAvailMb in 1..850) {
            scope.launch {
                unloadModel("Critical Android onLowMemory (${currentAvailMb}MB free)")
            }
        }
    }
}

internal fun guardRuntimeFormatSwitch(targetFormat: LocalModelFormat, liteRtHealth: LiteRtHealthState) {
    if (targetFormat == LocalModelFormat.LITERT_LM) {
        liteRtHealth.checkLiteRtHealthy()
    }
}
