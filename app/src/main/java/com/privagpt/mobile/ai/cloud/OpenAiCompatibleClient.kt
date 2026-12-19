package com.privagpt.mobile.ai.cloud

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.privacy.PrivacyTransportBlockedException
import android.util.Base64
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.ai.common.ToolCallParser
import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.ai.provider.ProviderErrorClassifier
import com.privagpt.mobile.ai.provider.ProviderErrorKind
import com.privagpt.mobile.ai.provider.ProviderHealthResult
import com.privagpt.mobile.core.security.GeminiStudioEndpoint
import com.privagpt.mobile.core.security.ManualCloudModel
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Zero-overhead OpenAI-Compatible SSE Streaming Client supporting OpenRouter,
 * Google AI Studio (Gemini), Groq, OpenAI, and Local Ollama.
 */
class OpenAiCompatibleClient internal constructor(private val client: OkHttpClient) {

    constructor() : this(PrivacyFirewall.buildClient("cloud_ai", OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        // Never redirect payloads or credentials away from the configured endpoint.
        .followRedirects(false)
        .followSslRedirects(false)))

    private val json = Json { ignoreUnknownKeys = true }

    fun streamChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        history: List<ChatTurn> = emptyList(),
        toolsArray: JsonArray? = null,
        imageJpegFile: File? = null,
        temperature: Double = 0.35,
        maxTokens: Int? = null
    ): Flow<AiStreamEvent> = callbackFlow {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) {
            trySendBlocking(AiStreamEvent.Error("Base URL is empty"))
            close()
            return@callbackFlow
        }
        val (effectiveBase, cleanKey) = resolveEffectiveEndpoint(cleanBase, apiKey)
        if (imageJpegFile != null && (!imageJpegFile.isFile ||
                EndpointOriginPolicy.normalizeOrigin(cleanBase) != EndpointOriginPolicy.normalizeOrigin(effectiveBase))) {
            trySendBlocking(AiStreamEvent.Error("Selected image unavailable or API destination changed. Nothing uploaded."))
            close()
            return@callbackFlow
        }
        EndpointOriginPolicy.validateRequestTransport(effectiveBase)?.let { transportErr ->
            trySendBlocking(AiStreamEvent.Error(transportErr))
            close()
            return@callbackFlow
        }
        val isLocalOllama = ProviderErrorClassifier.isLocalOrLanUrl(effectiveBase)
        if (cleanKey.isBlank() && !isLocalOllama) {
            trySendBlocking(AiStreamEvent.Error("API key is empty. Configure a Cloud API key or switch to Local Offline AI."))
            close()
            return@callbackFlow
        }

        val endpoint = resolveChatCompletionsEndpoint(effectiveBase)
        val normalizedModel = com.privagpt.mobile.core.security.ManualCloudModel.normalize(effectiveBase, model)
        if (normalizedModel.isBlank()) {
            trySendBlocking(AiStreamEvent.Error("Select a cloud model in AI Engine settings."))
            close()
            return@callbackFlow
        }

        val messagesArray = buildJsonArray {
            if (systemPrompt.isNotBlank()) {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }
            history.takeLast(8).forEach { turn ->
                if (turn.content.isNotBlank()) {
                    add(buildJsonObject {
                        put("role", turn.role)
                        put("content", turn.content.take(1500))
                    })
                }
            }
            if (imageJpegFile != null && imageJpegFile.exists()) {
                if (imageJpegFile.length() > MAX_IMAGE_UPLOAD_BYTES) {
                    trySendBlocking(AiStreamEvent.Error("Image exceeds 8 MiB upload limit."))
                    close()
                    return@callbackFlow
                }
                val mime = if (imageJpegFile.extension.equals("png", ignoreCase = true)) "image/png" else "image/jpeg"
                val b64 = Base64.encodeToString(imageJpegFile.readBytes(), Base64.NO_WRAP)
                add(buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", userPrompt)
                        })
                        add(buildJsonObject {
                            put("type", "image_url")
                            put("image_url", buildJsonObject {
                                put("url", "data:$mime;base64,$b64")
                            })
                        })
                    })
                })
            } else {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userPrompt)
                })
            }
        }

        val activeCall = AtomicReference<Call?>(null)

        fun launchAttempt(targetModel: String, retryIndex: Int = 0) {
            val payload = buildJsonObject {
                put("model", targetModel)
                put("stream", true)
                put("temperature", temperature.coerceIn(0.0, 2.0))
                if (maxTokens != null && maxTokens > 0) {
                    put("max_tokens", maxTokens.coerceIn(64, 8192))
                }
                put("messages", messagesArray)
                if (toolsArray != null && toolsArray.isNotEmpty()) {
                    put("tools", toolsArray)
                }
            }

            val reqBuilder = Request.Builder()
                .url(endpoint)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Accept", "text/event-stream")
                .header("HTTP-Referer", "https://privagpt.mobile")
                .header("X-Title", "PrivaGPT Mobile")

            if (cleanKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $cleanKey")
            }

            val call = client.newCall(reqBuilder.build())
            activeCall.set(call)
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    // A deliberate local policy denial is terminal, even if OkHttp also marks the
                    // call cancelled while local-only is being enabled. Never enqueue a retry.
                    if (e is PrivacyTransportBlockedException) {
                        trySendBlocking(AiStreamEvent.Error(PrivacyTransportBlockedException.MESSAGE))
                        close()
                        return
                    }
                    if (call.isCanceled()) {
                        close()
                        return
                    }
                    if (retryIndex < MAX_RETRIES && !isClosedForSend) {
                        val backoffMs = BACKOFF_MS.getOrElse(retryIndex) { 1500L }
                        launch {
                            delay(backoffMs)
                            if (!isClosedForSend) {
                                launchAttempt(targetModel, retryIndex + 1)
                            }
                        }
                        return
                    }
                    val (_, friendly) = ProviderErrorClassifier.classifyThrowable(e)
                    trySendBlocking(AiStreamEvent.Error(friendly))
                    close()
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        consumeResponse(response)
                    } catch (e: IOException) {
                        if (!call.isCanceled()) {
                            trySendBlocking(AiStreamEvent.Error(e.localizedMessage ?: "The response stream was interrupted."))
                        }
                        close()
                    }
                }

                private fun consumeResponse(response: Response) {
                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            if (ProviderErrorClassifier.isRetryableHttpCode(resp.code) && retryIndex < MAX_RETRIES && !isClosedForSend) {
                                val backoffMs = BACKOFF_MS.getOrElse(retryIndex) { 1500L }
                                launch {
                                    delay(backoffMs)
                                    if (!isClosedForSend) {
                                        launchAttempt(targetModel, retryIndex + 1)
                                    }
                                }
                                return
                            }
                            val errBody = resp.body?.string()?.take(350).orEmpty()
                            val (_, friendly) = ProviderErrorClassifier.classifyHttpError(resp.code, errBody)
                            trySendBlocking(AiStreamEvent.Error(friendly))
                            close()
                            return
                        }
                        val bodyStream = resp.body?.byteStream()
                        if (bodyStream == null) {
                            trySendBlocking(AiStreamEvent.Error("Empty response stream"))
                            close()
                            return
                        }

                        val textAccum = StringBuilder()
                        val toolAccum = mutableMapOf<Int, Pair<StringBuilder, StringBuilder>>()

                        var finished = false
                        var sawSseFrame = false
                        val rawNonSseLines = StringBuilder()
                        BufferedReader(InputStreamReader(bodyStream, Charsets.UTF_8)).use { reader ->
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                val rawLine = line.orEmpty()
                                val trimmed = rawLine.trim()
                                if (!trimmed.startsWith("data:")) {
                                    if (!sawSseFrame && trimmed.isNotEmpty() && rawNonSseLines.length < 262_144) {
                                        rawNonSseLines.append(rawLine).append('\n')
                                    }
                                    continue
                                }
                                sawSseFrame = true
                                val data = trimmed.removePrefix("data:").trim()
                                if (data == "[DONE]") {
                                    finished = true
                                    break
                                }
                                if (data.isBlank()) continue

                                val root = runCatching { json.parseToJsonElement(data) as? JsonObject }.getOrNull()
                                    ?: throw IOException("The provider sent an unreadable response.")
                                if (root["error"] is JsonObject) throw IOException("The provider interrupted its response.")
                                try {
                                    val choices = root["choices"]?.jsonArray ?: continue
                                    val first = choices.firstOrNull()?.jsonObject ?: continue
                                    val delta = (first["delta"] as? JsonObject) ?: (first["message"] as? JsonObject)

                                    val contentDelta = extractFlexibleTextContent(delta?.get("content"))
                                    if (contentDelta.isNotEmpty()) {
                                        textAccum.append(contentDelta)
                                        trySendBlocking(AiStreamEvent.Token(contentDelta))
                                    }

                                    when (first["finish_reason"]?.jsonPrimitive?.contentOrNull) {
                                        "error", "content_filter", "length" -> throw IOException("The provider stopped before the response was complete.")
                                        null -> Unit
                                        else -> finished = true
                                    }
                                    val tcArr = delta?.get("tool_calls")?.jsonArray
                                    tcArr?.forEach { tcEl ->
                                        val obj = tcEl.jsonObject
                                        val idx = obj["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                                        val fn = obj["function"]?.jsonObject ?: return@forEach
                                        val namePart = fn["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                        val argsPart = fn["arguments"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                        val entry = toolAccum.getOrPut(idx) { StringBuilder() to StringBuilder() }
                                        entry.first.append(namePart)
                                        entry.second.append(argsPart)
                                    }
                                } catch (error: IllegalArgumentException) {
                                    throw IOException("The provider sent an unreadable response.", error)
                                }
                            }
                        }
                        if (!finished && !sawSseFrame && rawNonSseLines.isNotBlank()) {
                            val jsonBody = rawNonSseLines.toString().trim()
                            val root = runCatching { json.parseToJsonElement(jsonBody) as? JsonObject }.getOrNull()
                            if (root != null) {
                                if (root["error"] is JsonObject) throw IOException("The provider interrupted its response.")
                                val first = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                                val msg = first?.get("message") as? JsonObject
                                val content = extractFlexibleTextContent(msg?.get("content"))
                                if (content.isNotEmpty()) {
                                    textAccum.append(content)
                                    trySendBlocking(AiStreamEvent.Token(content))
                                }
                                val tcArr = msg?.get("tool_calls")?.jsonArray
                                tcArr?.forEachIndexed { fallbackIdx, tcEl ->
                                    val obj = tcEl as? JsonObject ?: return@forEachIndexed
                                    val idx = (obj["index"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: fallbackIdx
                                    val fn = obj["function"] as? JsonObject ?: return@forEachIndexed
                                    val namePart = (fn["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                                    val argsPart = (fn["arguments"] as? JsonPrimitive)?.contentOrNull ?: fn["arguments"]?.toString().orEmpty()
                                    val entry = toolAccum.getOrPut(idx) { StringBuilder() to StringBuilder() }
                                    entry.first.append(namePart)
                                    entry.second.append(argsPart)
                                }
                                when ((first?.get("finish_reason") as? JsonPrimitive)?.contentOrNull) {
                                    "error", "content_filter", "length" -> throw IOException("The provider stopped before the response was complete.")
                                    else -> if (first != null) finished = true
                                }
                            }
                        }
                        if (!finished) throw IOException("The connection ended before the response was complete.")

                        val fullText = textAccum.toString().trim()
                        val parsedToolCalls = mutableListOf<ToolCallRequest>()

                        toolAccum.toSortedMap().values.forEach { (nameSb, argsSb) ->
                            val fnName = nameSb.toString().trim()
                            if (fnName.isNotBlank()) {
                                val argsObj = runCatching {
                                    json.parseToJsonElement(argsSb.toString().ifBlank { "{}" }) as? JsonObject
                                }.getOrNull() ?: throw IOException("The provider returned incomplete tool arguments.")
                                val argsMap = buildMap<String, String> {
                                    argsObj.forEach { (k, v) ->
                                        put(k, (v as? JsonPrimitive)?.contentOrNull ?: v.toString())
                                    }
                                }
                                parsedToolCalls.add(
                                    ToolCallRequest(
                                        tool = fnName,
                                        args = argsMap,
                                        rawJson = """{"tool":"$fnName","args":$argsSb}"""
                                    )
                                )
                            }
                        }

                        if (parsedToolCalls.isEmpty() && fullText.isNotEmpty()) {
                            parsedToolCalls.addAll(ToolCallParser.extractToolCalls(fullText))
                        }

                        if (fullText.isEmpty() && parsedToolCalls.isEmpty()) {
                            trySendBlocking(AiStreamEvent.Error("Empty response from server (check model ID and API endpoint)."))
                        } else {
                            if (parsedToolCalls.isNotEmpty()) {
                                trySendBlocking(AiStreamEvent.ToolCallsDetected(parsedToolCalls))
                            }
                            trySendBlocking(AiStreamEvent.Completed(fullText = fullText, toolCalls = parsedToolCalls))
                        }
                        close()
                    }
                }
            })
        }

        launchAttempt(normalizedModel)

        awaitClose {
            activeCall.get()?.cancel()
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Transcribes a WAV chunk via OpenAI-compatible `/audio/transcriptions`,
     * automatically using `chat/completions` `input_audio` for Gemini's OpenAI endpoint.
     */
    suspend fun transcribeWavAudio(
        baseUrl: String,
        apiKey: String,
        wavFile: File,
        languageHint: String? = null,
        model: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(wavFile.length() <= MAX_AUDIO_UPLOAD_BYTES) {
                "Audio exceeds 12 MiB upload limit."
            }
            val (cleanBase, cleanKey) = resolveEffectiveEndpoint(baseUrl, apiKey)
            EndpointOriginPolicy.validateRequestTransport(cleanBase)?.let { error(it) }
            if (GeminiStudioEndpoint.isGoogleOrigin(cleanBase)) {
                return@runCatching transcribeViaChatInputAudio(cleanBase, cleanKey, model, wavFile, languageHint)
            }

            val url = "$cleanBase/audio/transcriptions"
            val sttModel = if (cleanBase.contains("groq.com", ignoreCase = true)) {
                "whisper-large-v3-turbo"
            } else {
                "whisper-1"
            }
            val mbBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    wavFile.name,
                    wavFile.asRequestBody("audio/wav".toMediaType())
                )
                .addFormDataPart("model", sttModel)
            if (!languageHint.isNullOrBlank()) {
                mbBuilder.addFormDataPart("language", languageHint)
            }

            val req = Request.Builder()
                .url(url)
                .apply {
                    if (cleanKey.isNotBlank()) header("Authorization", "Bearer $cleanKey")
                }
                .post(mbBuilder.build())
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("STT HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                }
                val raw = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(raw).jsonObject
                obj["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            }
        }
    }

    private fun transcribeViaChatInputAudio(
        cleanBase: String,
        apiKey: String,
        model: String,
        wavFile: File,
        languageHint: String?
    ): String {
        require(wavFile.length() <= MAX_AUDIO_UPLOAD_BYTES) {
            "Audio exceeds 12 MiB upload limit."
        }
        require(model.isNotBlank()) {
            "No explicit cloud audio model configured."
        }
        val endpoint = if (cleanBase.endsWith("/chat/completions")) cleanBase else "$cleanBase/chat/completions"
        val b64 = Base64.encodeToString(wavFile.readBytes(), Base64.NO_WRAP)
        val instruction = buildString {
            append("Transcribe the spoken words in this audio accurately and concisely. Output ONLY the transcript text; if silent or no speech, output empty.")
            if (!languageHint.isNullOrBlank()) append(" Language hint: $languageHint.")
        }
        val effectiveModel = model.trim()
        require(effectiveModel.isNotBlank()) {
            "No explicit cloud audio model configured."
        }
        val payload = buildJsonObject {
            put("model", effectiveModel)
            put("temperature", 0.0)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", instruction)
                        })
                        add(buildJsonObject {
                            put("type", "input_audio")
                            put("input_audio", buildJsonObject {
                                put("data", b64)
                                put("format", "wav")
                            })
                        })
                    })
                })
            })
        }
        val req = Request.Builder()
            .url(endpoint)
            .apply {
                if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey")
            }
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Audio chat STT HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
            }
            val raw = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(raw).jsonObject
            val choices = root["choices"]?.jsonArray ?: return ""
            val message = choices.firstOrNull()?.jsonObject?.get("message")?.jsonObject ?: return ""
            return message["content"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        }
    }

    /**
     * Single-pass audio transcription + translation for Gemini OpenAI chat completions,
     * cutting live subtitle & call interpreter latency in half compared to two sequential roundtrips.
     */
    suspend fun transcribeAndTranslateAudio(
        baseUrl: String,
        apiKey: String,
        wavFile: File,
        targetLanguage: String,
        model: String
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            require(model.isNotBlank()) {
                "No explicit cloud audio model configured."
            }
            val (cleanBase, cleanKey) = resolveEffectiveEndpoint(baseUrl, apiKey)
            EndpointOriginPolicy.validateRequestTransport(cleanBase)?.let { error(it) }
            val effectiveModel = resolveFastRealtimeAudioModel(cleanBase, model)
            require(effectiveModel.isNotBlank()) {
                "No explicit cloud audio model configured."
            }
            if (!supportsChatInputAudio(cleanBase, effectiveModel)) {
                val transcript = transcribeWavAudio(cleanBase, cleanKey, wavFile, model = effectiveModel).getOrThrow()
                return@runCatching transcript to ""
            }
            transcribeAndTranslateAttempt(cleanBase, cleanKey, wavFile, targetLanguage, effectiveModel)
        }
    }

    private suspend fun transcribeAndTranslateAttempt(
        cleanBase: String,
        apiKey: String,
        wavFile: File,
        targetLanguage: String,
        model: String
    ): Pair<String, String> {
        require(wavFile.length() <= MAX_AUDIO_UPLOAD_BYTES) {
            "Audio exceeds 12 MiB upload limit."
        }
        require(model.isNotBlank()) {
            "No explicit cloud audio model configured."
        }
        val endpoint = if (cleanBase.endsWith("/chat/completions")) cleanBase else "$cleanBase/chat/completions"
        val b64 = Base64.encodeToString(wavFile.readBytes(), Base64.NO_WRAP)
        val prompt = "Listen to this audio clip. If there is no clear human speech, reply ONLY with {\"t\":\"\",\"tr\":\"\"}. " +
            "Otherwise transcribe the spoken words accurately in \"t\" and translate them naturally into $targetLanguage in \"tr\". " +
            "Respond ONLY with valid compact JSON: {\"t\":\"...\",\"tr\":\"...\"}."

        val payload = buildJsonObject {
            put("model", model)
            put("temperature", 0.0)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", prompt)
                        })
                        add(buildJsonObject {
                            put("type", "input_audio")
                            put("input_audio", buildJsonObject {
                                put("data", b64)
                                put("format", "wav")
                            })
                        })
                    })
                })
            })
        }

        val req = Request.Builder()
            .url(endpoint)
            .apply {
                if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey")
            }
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Audio STT+Translate HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
            }
            val raw = resp.body?.string().orEmpty()
            val content = json.parseToJsonElement(raw).jsonObject["choices"]?.jsonArray
                ?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("content")
                ?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            return parseTranscriptTranslationJson(content)
        }
    }

    private fun parseTranscriptTranslationJson(rawContent: String): Pair<String, String> {
        val cleaned = rawContent
            .replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*```$"), "")
            .trim()
        val parsed = runCatching { json.parseToJsonElement(cleaned).jsonObject }.getOrNull()
        if (parsed != null) {
            val t = parsed["t"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val tr = parsed["tr"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            return t to tr
        }
        return cleaned to ""
    }

    private fun supportsChatInputAudio(cleanBase: String, model: String): Boolean {
        if (GeminiStudioEndpoint.isGoogleOrigin(cleanBase)) return true
        val lower = model.lowercase(java.util.Locale.ROOT)
        return lower.contains("gemini") || lower.contains("audio")
    }

    /**
     * Validates API endpoint, key, and model using a tiny non-streaming ping request (`max_tokens = 8`)
     * and returns a clear structured status (OK / Offline / Bad Key / Quota / Model Not Found / Timeout).
     */
    suspend fun testConnection(
        baseUrl: String,
        apiKey: String,
        model: String
    ): ProviderHealthResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) {
            return@withContext ProviderHealthResult(
                ok = false,
                latencyMs = 0L,
                message = "Base URL is empty.",
                errorKind = ProviderErrorKind.BAD_KEY
            )
        }
        val (effectiveBase, cleanKey) = resolveEffectiveEndpoint(cleanBase, apiKey)
        EndpointOriginPolicy.validateRequestTransport(effectiveBase)?.let { transportErr ->
            return@withContext ProviderHealthResult(
                ok = false,
                latencyMs = 0L,
                message = transportErr,
                errorKind = ProviderErrorKind.BAD_KEY
            )
        }
        val isLocal = ProviderErrorClassifier.isLocalOrLanUrl(effectiveBase)
        if (cleanKey.isBlank() && !isLocal) {
            return@withContext ProviderHealthResult(
                ok = false,
                latencyMs = 0L,
                message = "API key is empty. Paste a key or select Local Offline / Ollama.",
                errorKind = ProviderErrorKind.BAD_KEY
            )
        }

        val endpoint = resolveChatCompletionsEndpoint(effectiveBase)
        val normalizedModel = ManualCloudModel.normalize(effectiveBase, model)
        if (normalizedModel.isBlank()) {
            return@withContext ProviderHealthResult(
                ok = false,
                latencyMs = 0L,
                message = AppLocale.pick("أدخل معرّف النموذج قبل اختبار الاتصال.", "Enter a model ID before testing the connection."),
                errorKind = ProviderErrorKind.MODEL_NOT_FOUND
            )
        }

        val payload = buildJsonObject {
            put("model", normalizedModel)
            put("stream", false)
            put("max_tokens", 8)
            put("temperature", 0.0)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", "Reply OK")
                })
            })
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("HTTP-Referer", "https://privagpt.mobile")
            .header("X-Title", "PrivaGPT Mobile")
        if (cleanKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $cleanKey")
        }

        val testClient = client.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        runCatching {
            testClient.newCall(reqBuilder.build()).execute().use { resp ->
                val dt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string()?.take(250).orEmpty()
                    val (kind, friendly) = ProviderErrorClassifier.classifyHttpError(resp.code, errBody)
                    return@runCatching ProviderHealthResult(
                        ok = false,
                        latencyMs = dt,
                        message = friendly,
                        errorKind = kind
                    )
                }
                val raw = resp.body?.string().orEmpty()
                val reply = runCatching {
                    val contentEl = json.parseToJsonElement(raw).jsonObject["choices"]?.jsonArray
                        ?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("content")
                    extractFlexibleTextContent(contentEl).trim()
                }.getOrDefault("")
                ProviderHealthResult(
                    ok = true,
                    latencyMs = dt,
                    message = "Connected to ${ProviderErrorClassifier.extractHost(effectiveBase)} ($normalizedModel) in ${dt}ms" +
                        if (reply.isNotBlank()) " • \"${reply.take(24)}\"" else "",
                    errorKind = ProviderErrorKind.NONE
                )
            }
        }.getOrElse { err ->
            val dt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            val (kind, friendly) = ProviderErrorClassifier.classifyThrowable(err)
            ProviderHealthResult(ok = false, latencyMs = dt, message = friendly, errorKind = kind)
        }
    }

    /**
     * Fetches available model IDs from an OpenAI-compatible `GET /models` endpoint.
     */
    suspend fun fetchAvailableModels(
        baseUrl: String,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            require(cleanBase.isNotBlank()) {
                AppLocale.pick("أدخل رابط الخادم أولاً.", "Enter Base URL first.")
            }
            val (effectiveBase, cleanKey) = resolveEffectiveEndpoint(cleanBase, apiKey)
            EndpointOriginPolicy.validateRequestTransport(effectiveBase)?.let { error(it) }
            val isLocal = ProviderErrorClassifier.isLocalOrLanUrl(effectiveBase)
            require(cleanKey.isNotBlank() || isLocal) {
                AppLocale.pick("أدخل مفتاح API أولاً ثم اجلب النماذج.", "Enter API key first to fetch models.")
            }
            val modelsUrl = resolveModelsEndpoint(effectiveBase)
            val reqBuilder = Request.Builder()
                .url(modelsUrl)
                .get()
                .header("Accept", "application/json")
            if (cleanKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $cleanKey")
            }
            val listClient = client.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
            listClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string()?.take(240).orEmpty()
                    val (_, friendly) = ProviderErrorClassifier.classifyHttpError(resp.code, errBody)
                    error(friendly)
                }
                val body = resp.body?.string().orEmpty()
                parseModelsResponseJson(body)
            }
        }
    }

    companion object {
        const val MAX_IMAGE_UPLOAD_BYTES = 8L * 1024L * 1024L
        const val MAX_AUDIO_UPLOAD_BYTES = 12L * 1024L * 1024L
        private const val MAX_RETRIES = 2
        private val BACKOFF_MS = longArrayOf(650L, 1500L)

        internal fun extractFlexibleTextContent(element: JsonElement?): String = when (element) {
            null, is JsonNull -> ""
            is JsonPrimitive -> element.contentOrNull.orEmpty()
            is JsonArray -> buildString {
                element.forEach { part ->
                    when (part) {
                        is JsonPrimitive -> append(part.contentOrNull.orEmpty())
                        is JsonObject -> {
                            val txt = (part["text"] as? JsonPrimitive)?.contentOrNull
                                ?: (part["content"] as? JsonPrimitive)?.contentOrNull
                            if (!txt.isNullOrEmpty()) append(txt)
                        }
                        else -> Unit
                    }
                }
            }
            is JsonObject -> (element["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        }

        internal fun resolveChatCompletionsEndpoint(effectiveBase: String): String {
            val trimmed = effectiveBase.trim().trimEnd('/')
            if (trimmed.endsWith("/chat/completions", ignoreCase = true)) return trimmed
            val path = runCatching { java.net.URI(trimmed).path }.getOrNull().orEmpty().trim('/')
            return if (path.isEmpty()) "$trimmed/v1/chat/completions" else "$trimmed/chat/completions"
        }

        internal fun resolveModelsEndpoint(effectiveBase: String): String {
            val trimmed = effectiveBase.trim().trimEnd('/')
            if (trimmed.endsWith("/chat/completions", ignoreCase = true)) {
                return trimmed.dropLast("/chat/completions".length) + "/models"
            }
            if (trimmed.endsWith("/models", ignoreCase = true)) return trimmed
            val path = runCatching { java.net.URI(trimmed).path }.getOrNull().orEmpty().trim('/')
            return if (path.isEmpty()) "$trimmed/v1/models" else "$trimmed/models"
        }

        internal fun parseModelsResponseJson(rawJson: String): List<String> {
            if (rawJson.isBlank()) return emptyList()
            val parser = Json { ignoreUnknownKeys = true }
            val root = runCatching { parser.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
            val arr = when (root) {
                is JsonArray -> root
                is JsonObject -> (root["data"] as? JsonArray) ?: (root["models"] as? JsonArray)
                else -> null
            } ?: return emptyList()
            return arr.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val rawId = (obj["id"] as? JsonPrimitive)?.contentOrNull
                    ?: (obj["name"] as? JsonPrimitive)?.contentOrNull
                rawId?.trim()?.removePrefix("models/")?.takeIf { it.isNotEmpty() }
            }.distinct().sorted()
        }

        fun resolveEffectiveEndpoint(baseUrl: String, apiKey: String): Pair<String, String> {
            val cleanBase = baseUrl.trim().trimEnd('/')
            val cleanKey = apiKey.trim().let {
                if (it.startsWith("Bearer ", ignoreCase = true)) it.substring(7).trim() else it
            }
            val effectiveBase = GeminiStudioEndpoint.compatibilityBase(cleanBase) ?: cleanBase
            return effectiveBase to cleanKey
        }

        fun resolveFastRealtimeAudioModel(effectiveBase: String, configuredModel: String): String {
            return com.privagpt.mobile.core.security.ManualCloudModel
                .normalize(effectiveBase, configuredModel)
        }
    }
}
