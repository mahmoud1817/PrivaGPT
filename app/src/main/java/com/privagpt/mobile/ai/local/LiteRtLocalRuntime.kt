package com.privagpt.mobile.ai.local

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.privagpt.mobile.ai.common.ChatTurn
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class LiteRtHealthState {
    @Volatile private var poisonCause: Throwable? = null

    val isPoisoned: Boolean get() = poisonCause != null

    fun markPoisoned(cause: Throwable) {
        poisonCause = cause
    }

    fun checkLiteRtHealthy() {
        poisonCause?.let { throw IllegalStateException("Restart PrivaGPT to recover the LiteRT-LM runtime safely.", it) }
    }
}

/** Weights stay resident; each text request owns a fresh native conversation and its cache. */
internal class LiteRtLocalRuntime(
    context: Context,
    private val reportBackend: (LiteRtBackendOutcome) -> Unit = {},
) {
    private val app = context.applicationContext
    private val gate = Mutex()
    private data class Loaded(
        val path: String, val displayName: String, val contextSize: Int, val threads: Int, val engine: Engine?
    )
    private var loaded: Loaded? = null
    private var npuFailed = false
    internal val health = LiteRtHealthState()
    // Keep any live-but-uncertain SDK resources reachable until process exit; do not attempt JNI reuse.
    private var quarantinedEngine: Engine? = null
    private var quarantinedConversation: Conversation? = null

    val isPoisoned: Boolean get() = health.isPoisoned

    fun checkLiteRtHealthy() = health.checkLiteRtHealthy()

    /** Runs under LocalModelManager's background inference gate. Expects a real, readable file path. */
    suspend fun load(path: String, contextSize: Int, threads: Int, displayName: String) = gate.withLock {
        loadCpu(path, contextSize, threads, displayName)
    }

    private suspend fun loadCpu(path: String, contextSize: Int, threads: Int, displayName: String) {
        checkLiteRtHealthy()
        require(!path.startsWith("content:")) { "Import the LiteRT-LM model to readable local storage first." }
        val file = File(path)
        require(file.isFile && file.canRead()) { "LiteRT-LM model file is not readable." }
        require(!liteRtLooksAcceleratorOnly(file.name)) { npuAvailabilityReason() }
        val pathKey = file.absolutePath
        val window = contextSize.coerceIn(256, 8192)
        val cpuThreads = threads.coerceIn(1, 8)
        if (loaded?.let { it.engine != null && it.path == pathKey && it.contextSize == window && it.threads == cpuThreads } == true) {
            return
        }

        closeEngine()
        val workCache = File(app.cacheDir, "litertlm")
        check(workCache.isDirectory || workCache.mkdirs()) { "Could not create LiteRT-LM cache." }
        val candidate = Engine(
            EngineConfig(
                modelPath = pathKey,
                backend = Backend.CPU(threadCount = cpuThreads),
                visionBackend = null,
                audioBackend = null,
                cacheDir = workCache.absolutePath,
                maxNumTokens = window
            )
        )
        try {
            currentCoroutineContext().ensureActive()
            candidate.initialize()
            currentCoroutineContext().ensureActive()
            loaded = Loaded(pathKey, displayName, window, cpuThreads, candidate)
        } catch (failure: Throwable) {
            if (candidate.isInitialized()) {
                try {
                    candidate.close()
                } catch (closeFailure: Throwable) {
                    quarantinedEngine = candidate
                    health.markPoisoned(closeFailure)
                    failure.addSuppressed(closeFailure)
                }
            }
            throw failure
        }
    }

    /** Caller has finished collecting/cancelling its generation before unloading. */
    fun unload() = whileIdle { closeEngine() }

    /** No native conversation survives a request, so there is no cached conversation to retain. */
    fun resetConversation() = whileIdle { Unit }

    private inline fun <T> whileIdle(block: () -> T): T {
        check(gate.tryLock()) { "LiteRT-LM is still finishing a request." }
        return try {
            checkLiteRtHealthy()
            block()
        } finally {
            gate.unlock()
        }
    }

    private fun closeEngine() {
        val previous = loaded ?: return
        try {
            previous.engine?.close()
            loaded = null
        } catch (failure: Throwable) {
            health.markPoisoned(failure)
            throw failure
        }
    }

    fun streamGenerate(
        systemPrompt: String,
        contextBlock: String,
        userPrompt: String,
        history: List<ChatTurn>,
        localChatContext: LocalChatContext? = null,
    ): Flow<String> = flow {
        gate.withLock {
            checkLiteRtHealthy()
            val selection = checkNotNull(loaded) { "Load a LiteRT-LM model before generating text." }
            require(userPrompt.isNotBlank()) { "The prompt is empty." }
            val npuWindow = minOf(selection.contextSize, LiteRtNpuPolicy.MAX_WINDOW)
            val npuPrompt = if (!npuFailed && userPrompt.length <= 3000 && systemPrompt.length <= 1600 &&
                runCatching { app.canTryPrivaNpu(File(selection.path), selection.displayName) }.getOrDefault(false)
            ) liteRtInput(contextBlock, userPrompt, npuWindow, localChatContext).takeIf { it.length <= 3000 } else null
            if (npuPrompt != null) {
                // No resident CPU engine alongside the vendor worker.
                closeEngine()
                loaded = selection.copy(engine = null)
                val accelerated = trialWithLocalCpuFallback(
                    attemptNpu = {
                        app.tryPrivaNpu(systemPrompt, npuPrompt, liteRtHistory(history, npuWindow))
                    },
                    onAccelerated = { response ->
                        Log.i("PrivaLiteRtBackend", "Experimental NPU returned text; confirm on-device HTP trace")
                        reportBackend(LiteRtBackendOutcome.NPU_EXPERIMENTAL)
                        emit(response)
                        true
                    },
                    onCpu = {
                        npuFailed = true
                        Log.i("PrivaLiteRtBackend", "NPU unavailable: retrying locally on CPU")
                        false
                    }
                )
                if (accelerated) return@withLock
            }
            if (loaded?.engine == null) {
                try {
                    loadCpu(selection.path, selection.contextSize, selection.threads, selection.displayName)
                } catch (failure: Throwable) {
                    if (!isPoisoned) loaded = selection.copy(engine = null)
                    throw failure
                }
            }
            val current = checkNotNull(loaded) { "Load a LiteRT-LM model before generating text." }
            val prompt = liteRtInput(contextBlock, userPrompt, current.contextSize, localChatContext)
            val historyMessages = liteRtHistory(history, current.contextSize).map {
                if (it.role == ChatTurn.USER) Message.user(it.content) else Message.model(it.content)
            }
            val instructions = systemPrompt.trim().take(2400).takeIf { it.isNotEmpty() }?.let { Contents.of(it) }

            reportBackend(
                if (npuFailed && selection.displayName.equals(LiteRtNpuPolicy.CPU_MODEL, true))
                    LiteRtBackendOutcome.CPU_FALLBACK else LiteRtBackendOutcome.CPU
            )
            val conversation = checkNotNull(current.engine).createConversation(
                ConversationConfig(
                    systemInstruction = instructions,
                    initialMessages = historyMessages,
                    automaticToolCalling = false,
                    maxOutputToken = (current.contextSize / 4).coerceIn(64, 512)
                )
            )
            try {
                collectConversation(conversation, prompt) { emit(it) }
            } finally {
                if (!isPoisoned) {
                    try {
                        conversation.close()
                    } catch (failure: Throwable) {
                        quarantinedConversation = conversation
                        health.markPoisoned(failure)
                        throw failure
                    }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun collectConversation(conversation: Conversation, prompt: String, emit: suspend (String) -> Unit) {
        // Output token count is bounded in ConversationConfig. JNI callbacks must never block
        // on UI/mutex or drop chunks while the downstream collector is briefly busy.
        val deltas = Channel<String>(Channel.UNLIMITED)
        val finished = CompletableDeferred<Unit>()
        var started = false
        try {
            conversation.sendMessageAsync(prompt, object : MessageCallback {
                override fun onMessage(message: Message) {
                    val text = message.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                    if (text.isNotEmpty()) deltas.trySend(text)
                }
                override fun onDone() {
                    finished.complete(Unit)
                    deltas.close()
                }
                override fun onError(throwable: Throwable) {
                    finished.complete(Unit)
                    // A backend cancellation without a cancelled app coroutine is still a failed generation.
                    val failure = if (throwable is CancellationException)
                        IllegalStateException("LiteRT-LM cancelled the generation.", throwable) else throwable
                    deltas.close(failure)
                }
            })
            started = true
            for (delta in deltas) emit(delta)
        } finally {
            withContext(NonCancellable) {
                try {
                    if (started && !finished.isCompleted) {
                        try {
                            conversation.cancelProcess()
                            // Never delete or reuse a conversation without its terminal callback.
                            val drained = withTimeoutOrNull(15_000L) {
                                finished.await()
                                true
                            } == true
                            check(drained) { "LiteRT-LM did not confirm cancellation in time." }
                        } catch (failure: Throwable) {
                            quarantinedConversation = conversation
                            health.markPoisoned(failure)
                            throw failure
                        }
                    }
                } finally {
                    deltas.cancel()
                }
            }
        }
    }

    fun npuAvailabilityReason(): String =
        "Choose a CPU-compatible LiteRT-LM model. The experimental SM8750 build uses its matched companion separately."
}
