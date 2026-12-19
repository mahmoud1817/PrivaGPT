package com.privagpt.mobile.ai.local

import com.llamatik.library.platform.GenStream
import com.llamatik.library.platform.LlamaBridge
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.ai.common.LocalModelFormat
import com.privagpt.mobile.ai.common.StreamingReplyExtractor
import com.privagpt.mobile.ai.common.ToolCallParser
import com.privagpt.mobile.core.hardware.DeviceTier
import com.privagpt.mobile.core.hardware.HardwareProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Tracks active native generation ownership so an unrelated, pre-lock-canceled, or already-finished
 * flow can never cancel another active caller's generation.
 */
internal class NativeGenerationGuard {
    private val seq = AtomicLong(0L)
    private val activeOwner = AtomicLong(0L)

    fun begin(): Long {
        val token = seq.incrementAndGet()
        activeOwner.set(token)
        return token
    }

    fun end(token: Long) {
        if (token > 0L) {
            activeOwner.compareAndSet(token, 0L)
        }
    }

    fun cancelIfOwner(token: Long, cancelAction: () -> Unit): Boolean {
        if (token <= 0L) return false
        if (activeOwner.compareAndSet(token, 0L)) {
            cancelAction()
            return true
        }
        return false
    }
}

/**
 * Refined streaming local LLM inference engine over `llama.cpp` (`LlamaBridge`).
 * - Formats real multi-turn prompts using the GGUF's native Jinja chat template (or exact
 *   architecture-matched fallback: ChatML for Qwen/SmolLM, Llama-3 headers, Gemma, Phi-3)
 * - Trims context cleanly within device tier budget
 * - Reports live tokens/sec & latency metrics
 */
class LocalLlmEngine(
    private val modelManager: LocalModelManager
) {
    private val generationGuard = NativeGenerationGuard()
    private val activeGenerationToken = AtomicLong(0L)

    fun streamGenerate(
        modelPathOrUri: String,
        profile: HardwareProfile,
        systemPrompt: String,
        contextBlock: String,
        userPrompt: String,
        history: List<ChatTurn> = emptyList(),
        useStructuredToolSchema: Boolean = false,
        resetContextBeforeRun: Boolean = false,
        requireAlreadyLoaded: Boolean = false,
        expectedLoadGeneration: Long? = null,
        localChatContext: LocalChatContext? = null,
    ): Flow<AiStreamEvent> = callbackFlow {
        val fullBuffer = StringBuilder()
        var rawReplyFilter = LocalReplyFilter(modelPathOrUri)
        val emittedReplyLen = intArrayOf(0)
        val chunkCount = intArrayOf(0)
        val doneSignal = AtomicBoolean(false)
        val myGenerationToken = AtomicLong(0L)

        val maxContextChars = when (profile.tier) {
            DeviceTier.ENTRY -> 1200
            DeviceTier.MID -> 2400
            DeviceTier.FLAGSHIP -> 3600
        }

        val trimmedContext = contextBlock.trim().take(maxContextChars)
        var useJsonGrammar = useStructuredToolSchema && profile.tier == DeviceTier.ENTRY
        var liteRt = false
        var stopOnFunctionGemmaEnd = false
        val requestStartMs = System.currentTimeMillis()
        val inferStartMs = longArrayOf(0L)
        val firstTokenMs = longArrayOf(0L)

        fun emitCompleted() {
            val nowMs = System.currentTimeMillis()
            val totalLatencyMs = (nowMs - requestStartMs).coerceAtLeast(1L)
            val evalBaseMs = inferStartMs[0].takeIf { it > 0L } ?: requestStartMs
            val ttftMs = if (firstTokenMs[0] > evalBaseMs) (firstTokenMs[0] - evalBaseMs) else null
            val genElapsedMs = (nowMs - evalBaseMs).coerceAtLeast(1L)
            val decodeElapsedMs = if (firstTokenMs[0] > 0L && nowMs > firstTokenMs[0] && chunkCount[0] >= 3) {
                (nowMs - firstTokenMs[0]).coerceAtLeast(1L)
            } else {
                genElapsedMs
            }
            val effectiveTokens = if (firstTokenMs[0] > 0L && nowMs > firstTokenMs[0] && chunkCount[0] >= 3) {
                (chunkCount[0] - 1).coerceAtLeast(1)
            } else {
                chunkCount[0]
            }
            val raw = rawReplyFilter.visible(fullBuffer.toString(), completed = true).trim()
            // LiteRT messages are text fragments, not a tokenizer counter.
            val tokPerSec = if (!liteRt && effectiveTokens > 0) effectiveTokens * 1000.0 / decodeElapsedMs else null
            tokPerSec?.let { modelManager.reportSpeed(it, ttftMs) }

            val calls = ToolCallParser.extractToolCalls(raw)
            val humanReply = if (useJsonGrammar) {
                ToolCallParser.extractReplyText(raw) ?: raw
            } else {
                raw
            }
            if (calls.isNotEmpty()) {
                trySendBlocking(AiStreamEvent.ToolCallsDetected(calls))
            }
            trySendBlocking(
                AiStreamEvent.Completed(
                    fullText = humanReply,
                    toolCalls = calls,
                    rawText = raw,
                    latencyMs = totalLatencyMs,
                    tokensPerSec = tokPerSec
                )
            )
            close()
        }

        val streamCallback = object : GenStream {
            override fun onDelta(text: String) {
                if (doneSignal.get()) return
                if (firstTokenMs[0] == 0L) {
                    firstTokenMs[0] = System.currentTimeMillis()
                }
                chunkCount[0]++
                fullBuffer.append(text)
                if (stopOnFunctionGemmaEnd) {
                    val buf = fullBuffer.toString()
                    val firstEnd = buf.indexOf("<end_function_call>")
                    // Stop once FunctionGemma emits a complete function call (or starts repeating end tags)
                    // so llamatik does not keep decoding hallucinated trailing calls until maxTokens.
                    if (firstEnd >= 0 && (buf.indexOf("<end_function_call>", firstEnd + 19) >= 0 ||
                            buf.length > firstEnd + 48 ||
                            (buf.contains("call:") && !buf.substring(firstEnd + 19).trimStart().startsWith("<start_function_call>")))
                    ) {
                        if (doneSignal.compareAndSet(false, true)) {
                            val owned = myGenerationToken.getAndSet(0L)
                            activeGenerationToken.compareAndSet(owned, 0L)
                            generationGuard.cancelIfOwner(owned) {
                                runCatching { LlamaBridge.nativeCancelGenerate() }
                            }
                            emitCompleted()
                        }
                        return
                    }
                }
                if (useJsonGrammar) {
                    val extracted = StreamingReplyExtractor.extract(rawReplyFilter.visible(fullBuffer.toString()))
                    if (extracted != null && extracted.length > emittedReplyLen[0]) {
                        val delta = extracted.substring(emittedReplyLen[0])
                        emittedReplyLen[0] = extracted.length
                        trySendBlocking(AiStreamEvent.Token(delta))
                    }
                } else {
                    val visible = rawReplyFilter.visible(fullBuffer.toString())
                    if (visible.length > emittedReplyLen[0]) {
                        val delta = visible.substring(emittedReplyLen[0])
                        emittedReplyLen[0] = visible.length
                        trySendBlocking(AiStreamEvent.Token(delta))
                    }
                }
            }

            override fun onComplete() {
                if (!doneSignal.compareAndSet(false, true)) return
                emitCompleted()
            }

            override fun onError(message: String) {
                if (!doneSignal.compareAndSet(false, true)) return
                trySendBlocking(AiStreamEvent.Error(message))
                close()
            }
        }

        val lockRes = modelManager.withInferenceLock(modelPathOrUri, profile, requireAlreadyLoaded, expectedLoadGeneration) {
            liteRt = modelManager.state.value.loadedFormat == LocalModelFormat.LITERT_LM
            val loadedModelIdentity = "$modelPathOrUri ${modelManager.state.value.loadedModelName}"
            val isQwen3 = QWEN3_REGEX.containsMatchIn(loadedModelIdentity)
            val isFunctionGemma = loadedModelIdentity.contains("functiongemma", ignoreCase = true)
            stopOnFunctionGemmaEnd = isFunctionGemma && useStructuredToolSchema
            // Never force GBNF JSON grammar on LiteRT, Qwen3 (<think> tags), or FunctionGemma (call: syntax).
            if (liteRt || isQwen3 || isFunctionGemma) useJsonGrammar = false
            // A SAF content URI may hide the filename. The loaded model label still identifies Qwen3.
            rawReplyFilter = LocalReplyFilter(loadedModelIdentity)
            val effectiveUserPrompt = if (useStructuredToolSchema && isQwen3 && !userPrompt.contains("/no_think")) {
                "$userPrompt\n/no_think"
            } else {
                userPrompt
            }
            val appliedToolTemp = !liteRt && useStructuredToolSchema
            if (appliedToolTemp) {
                modelManager.applyInferenceTemperatureOverride(profile, 0.15f)
            }
            try {
                runGuardedNativeGeneration(
                    generationGuard = generationGuard,
                    myGenerationToken = myGenerationToken,
                    activeGenerationToken = activeGenerationToken,
                    isLiteRt = liteRt,
                    onNativeCancel = { LlamaBridge.nativeCancelGenerate() }
                ) {
                    if (resetContextBeforeRun) {
                        modelManager.resetSessionSynchronously()
                    }
                    val effectiveContextBlock = ggufInputContext(trimmedContext, history, maxContextChars, localChatContext)

                    // Pass raw system/context/user directly to LlamaBridge.*WithContext so native llamatik applies
                    // the GGUF chat template once (avoids double-wrapping prompt headers).
                    inferStartMs[0] = System.currentTimeMillis()
                    if (liteRt) {
                        modelManager.liteRtRuntime.streamGenerate(
                            systemPrompt, trimmedContext, effectiveUserPrompt, history, localChatContext
                        ).collect { streamCallback.onDelta(it) }
                    } else if (useJsonGrammar) {
                        LlamaBridge.generateJsonStreamWithContext(
                            systemPrompt = systemPrompt,
                            contextBlock = effectiveContextBlock,
                            userPrompt = effectiveUserPrompt,
                            jsonSchema = COMPACT_TOOL_JSON_SCHEMA,
                            callback = streamCallback
                        )
                    } else {
                        LlamaBridge.generateStreamWithContext(
                            systemPrompt = systemPrompt,
                            contextBlock = effectiveContextBlock,
                            userPrompt = effectiveUserPrompt,
                            callback = streamCallback
                        )
                    }

                    if (doneSignal.compareAndSet(false, true)) {
                        emitCompleted()
                    }
                }
            } finally {
                if (appliedToolTemp) {
                    modelManager.applyInferenceTemperatureOverride(profile, null)
                }
            }
        }

        if (lockRes.isFailure && !doneSignal.get()) {
            trySendBlocking(AiStreamEvent.Error(lockRes.exceptionOrNull()?.message ?: "Failed local inference"))
            close()
        }

        awaitClose {
            if (!liteRt) {
                val owned = myGenerationToken.getAndSet(0L)
                activeGenerationToken.compareAndSet(owned, 0L)
                generationGuard.cancelIfOwner(owned) {
                    runCatching { LlamaBridge.nativeCancelGenerate() }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    fun cancelGeneration() {
        // LiteRT stream cancellation is scoped to the collector's coroutine.
        if (modelManager.state.value.loadedFormat == LocalModelFormat.GGUF) {
            generationGuard.cancelIfOwner(activeGenerationToken.getAndSet(0L)) {
                runCatching { LlamaBridge.nativeCancelGenerate() }
            }
        }
    }

    private fun buildMessageList(
        systemPrompt: String,
        contextBlock: String,
        history: List<ChatTurn>,
        userPrompt: String
    ): List<Pair<String, String>> = buildList {
        if (systemPrompt.isNotBlank()) {
            add("system" to systemPrompt.trim())
        }
        history.takeLast(6).forEach { turn ->
            if (turn.content.isNotBlank()) {
                add(turn.role to turn.content.take(500))
            }
        }
        val finalUser = buildString {
            if (contextBlock.isNotBlank()) {
                appendLine("CONTEXT:")
                appendLine(contextBlock)
                appendLine()
            }
            append(userPrompt.trim())
        }
        add("user" to finalUser)
    }

    companion object {
        private val QWEN3_REGEX = Regex("qwen[ ._-]*3", RegexOption.IGNORE_CASE)

        fun formatByArchitecture(arch: String, messages: List<Pair<String, String>>): String {
            return when {
                arch.contains("llama") -> buildString {
                    append("<|begin_of_text|>")
                    for ((role, content) in messages) {
                        append("<|start_header_id|>$role<|end_header_id|>\n\n$content<|eot_id|>")
                    }
                    append("<|start_header_id|>assistant<|end_header_id|>\n\n")
                }
                arch.contains("phi") -> buildString {
                    for ((role, content) in messages) {
                        append("<|$role|>\n$content<|end|>\n")
                    }
                    append("<|assistant|>\n")
                }
                arch.contains("gemma") -> buildString {
                    for ((role, content) in messages) {
                        val mappedRole = if (role == "assistant") "model" else role
                        append("<start_of_turn>$mappedRole\n$content<end_of_turn>\n")
                    }
                    append("<start_of_turn>model\n")
                }
                else -> buildString {
                    // ChatML (Qwen2, Qwen2.5, Qwen3, SmolLM2, DeepSeek-R1-Distill-Qwen, Yi)
                    for ((role, content) in messages) {
                        append("<|im_start|>$role\n$content<|im_end|>\n")
                    }
                    append("<|im_start|>assistant\n")
                }
            }
        }

        private val COMPACT_TOOL_JSON_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "reply": { "type": "string" },
                "tool": { "type": "string" },
                "args": { "type": "object", "additionalProperties": { "type": "string" } }
              },
              "required": ["reply"]
            }
        """.trimIndent()
    }
}


internal suspend fun runGuardedNativeGeneration(
    generationGuard: NativeGenerationGuard,
    myGenerationToken: AtomicLong,
    activeGenerationToken: AtomicLong,
    isLiteRt: Boolean,
    onNativeCancel: () -> Unit,
    block: suspend () -> Unit,
) {
    val ctx = currentCoroutineContext()
    ctx.ensureActive()
    val token = generationGuard.begin()
    myGenerationToken.set(token)
    activeGenerationToken.set(token)
    val finished = AtomicBoolean(false)
    val parentJob = ctx[Job]
    val cancelWatcher = if (!isLiteRt && parentJob != null) {
        CoroutineScope(parentJob).launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED
        ) {
            try {
                awaitCancellation()
            } finally {
                if (!finished.get()) {
                    val owned = myGenerationToken.getAndSet(0L)
                    activeGenerationToken.compareAndSet(token, 0L)
                    generationGuard.cancelIfOwner(owned) {
                        runCatching { onNativeCancel() }
                    }
                }
            }
        }
    } else {
        null
    }
    try {
        block()
    } finally {
        finished.set(true)
        cancelWatcher?.cancel()
        generationGuard.end(token)
        myGenerationToken.compareAndSet(token, 0L)
        activeGenerationToken.compareAndSet(token, 0L)
    }
}

/** Keep local Qwen3 chat-template reasoning out of answers, even with split delimiters. */
internal class LocalReplyFilter(modelPath: String) {
    private val maybeImplicitThought = Regex("qwen[ ._-]*3", RegexOption.IGNORE_CASE).containsMatchIn(modelPath)

    fun visible(raw: String, completed: Boolean = false): String {
        val start = raw.trimStart()
        val open = "<think>"
        val close = "</think>"
        val explicit = start.startsWith(open, ignoreCase = true)
        val closeAt = if (explicit || maybeImplicitThought) start.indexOf(close, ignoreCase = true) else -1
        return when {
            closeAt >= 0 -> start.substring(closeAt + close.length).trimStart()
            explicit -> ""
            !completed && (maybeImplicitThought || (start.isNotEmpty() && open.startsWith(start, ignoreCase = true))) -> ""
            else -> raw
        }
    }
}
