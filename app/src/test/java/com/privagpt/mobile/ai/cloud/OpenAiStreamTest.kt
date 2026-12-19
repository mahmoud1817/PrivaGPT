package com.privagpt.mobile.ai.cloud

import okhttp3.OkHttpClient
import java.net.Proxy
import com.privagpt.mobile.ai.common.AiStreamEvent
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger

class OpenAiStreamTest {
    private val token = """data: {"choices":[{"delta":{"content":"x"}}]}"""
    private val stop = """data: {"choices":[{"delta":{},"finish_reason":"stop"}]}"""

    private fun stream(frames: List<String>, slowReader: Boolean = false, missingBytes: Int = 0): List<AiStreamEvent> {
        val body = frames.joinToString("\n\n", postfix = "\n\n").toByteArray()
        return ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            runBlocking {
                launch(Dispatchers.IO) {
                    server.accept().use { socket ->
                        socket.soTimeout = 5000
                        val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                        val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                        val length = headers.first { it.startsWith("Content-Length:", ignoreCase = true) }
                            .substringAfter(':').trim().toInt()
                        repeat(length) { check(reader.read() >= 0) }
                        val header = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${body.size + missingBytes}\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().apply {
                            write(header.toByteArray(Charsets.US_ASCII))
                            write(body)
                            flush()
                        }
                    }
                }
                withTimeout(5000) {
                    newLoopbackTestClient().streamChat(
                        "http://127.0.0.1:${server.localPort}", "", "fixture", "", "hello"
                    ).onEach { if (slowReader) delay(2) }.toList()
                }
            }
        }
    }

    @Test fun fastProducerDeliversEveryTokenAndCompletion() {
        val events = stream(List(180) { token } + "data: [DONE]", slowReader = true)
        assertEquals(List(180) { AiStreamEvent.Token("x") }, events.dropLast(1))
        assertEquals("x".repeat(180), (events.last() as AiStreamEvent.Completed).fullText)
    }

    @Test fun acceptsFinishReasonWithoutDoneMarker() {
        assertTrue(stream(listOf(token, stop)).last() is AiStreamEvent.Completed)
    }

    @Test fun incompleteStreamRetainsTokensAndEndsInError() {
        val events = stream(listOf(token))
        assertEquals(2, events.size)
        assertEquals(AiStreamEvent.Token("x"), events.first())
        assertTrue(events.last() is AiStreamEvent.Error)
    }

    @Test fun interruptedHttpBodyAlwaysTerminates() {
        val events = stream(listOf(token), missingBytes = 100)
        assertTrue(events.last() is AiStreamEvent.Error)
        assertTrue(events.none { it is AiStreamEvent.Completed })
    }

    @Test fun lengthLimitPreservesFinalTextAndReportsTruncation() {
        val frame = """data: {"choices":[{"delta":{"content":"last"},"finish_reason":"length"}]}"""
        val events = stream(listOf(frame))
        assertEquals(AiStreamEvent.Token("last"), events.first())
        assertTrue(events.last() is AiStreamEvent.Error)
    }

    @Test fun providerErrorCannotBecomeSuccessfulCompletion() {
        val events = stream(listOf(token, """data: {"error":{"message":"fixture"}}""", "data: [DONE]"))
        assertTrue(events.last() is AiStreamEvent.Error)
        assertTrue(events.none { it is AiStreamEvent.Completed })
    }

    @Test fun streamChatDoesNotSilentlySubstituteGeminiFallbackOn404Or429() {
        val seenModels = mutableListOf<String>()
        val requestCount = AtomicInteger(0)
        val events = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            runBlocking {
                val serverJob = launch(Dispatchers.IO) {
                    repeat(3) {
                        val socket = runCatching { server.accept() }.getOrNull() ?: return@launch
                        socket.use { s ->
                            requestCount.incrementAndGet()
                            s.soTimeout = 5000
                            val reader = s.getInputStream().bufferedReader(Charsets.US_ASCII)
                            val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                            val length = headers.first { it.startsWith("Content-Length:", ignoreCase = true) }
                                .substringAfter(':').trim().toInt()
                            val buf = CharArray(length)
                            var read = 0
                            while (read < length) {
                                val n = reader.read(buf, read, length - read)
                                if (n < 0) break
                                read += n
                            }
                            val reqBody = String(buf, 0, read)
                            Regex(""""model"\s*:\s*"([^"]+)"""").find(reqBody)?.groupValues?.get(1)?.let {
                                seenModels.add(it)
                            }
                            val errBody = """{"error":{"message":"rate limit exceeded"}}"""
                            val resp = "HTTP/1.1 429 Too Many Requests\r\nContent-Type: application/json\r\nContent-Length: ${errBody.length}\r\nConnection: close\r\n\r\n$errBody"
                            s.getOutputStream().apply {
                                write(resp.toByteArray(Charsets.US_ASCII))
                                flush()
                            }
                        }
                    }
                }
                val result = withTimeout(10_000) {
                    newLoopbackTestClient().streamChat(
                        baseUrl = "http://127.0.0.1:${server.localPort}",
                        apiKey = "",
                        model = "custom-pinned-model",
                        systemPrompt = "",
                        userPrompt = "hello"
                    ).toList()
                }
                serverJob.cancel()
                result
            }
        }
        assertTrue(events.last() is AiStreamEvent.Error)
        assertTrue(requestCount.get() >= 1)
        assertTrue(seenModels.isNotEmpty())
        assertTrue(
            "Model must never silently switch to gemini-flash-lite-latest",
            seenModels.all { it == "custom-pinned-model" }
        )
        assertFalse(seenModels.any { it == "gemini-flash-lite-latest" })
    }

    @Test fun oversizedImageRejectedBeforeReadBytesOom() {
        val oversized = File.createTempFile("privagpt_oversized_", ".jpg")
        try {
            RandomAccessFile(oversized, "rw").use { raf ->
                raf.setLength(OpenAiCompatibleClient.MAX_IMAGE_UPLOAD_BYTES + 1L)
            }
            val events = runBlocking {
                newLoopbackTestClient().streamChat(
                    baseUrl = "http://127.0.0.1:1",
                    apiKey = "",
                    model = "vision-model",
                    systemPrompt = "",
                    userPrompt = "describe",
                    imageJpegFile = oversized
                ).toList()
            }
            assertEquals(1, events.size)
            val err = events.single() as AiStreamEvent.Error
            assertTrue(err.message.contains("8 MiB"))
        } finally {
            oversized.delete()
        }
    }

    @Test fun transcribeWavAudioRejectsOver12MiBBeforeMultipartUploadAndDoesNotFallbackOn404() = runBlocking {
        // 1. Oversized WAV (> 12 MiB) must be rejected before any HTTP call
        val oversizedWav = File.createTempFile("privagpt_oversized_", ".wav")
        val smallWav = File.createTempFile("privagpt_small_", ".wav")
        try {
            RandomAccessFile(oversizedWav, "rw").use { raf ->
                raf.setLength(OpenAiCompatibleClient.MAX_AUDIO_UPLOAD_BYTES + 1L)
            }
            smallWav.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x24, 0x00, 0x00, 0x00))

            val seenUrls = mutableListOf<String>()
            val client = OpenAiCompatibleClient(
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        seenUrls += chain.request().url.toString()
                        okhttp3.Response.Builder()
                            .request(chain.request())
                            .protocol(okhttp3.Protocol.HTTP_1_1)
                            .code(404)
                            .message("Not Found")
                            .body("""{"error":"not found"}""".toByteArray().let {
                                okhttp3.ResponseBody.create(null, it)
                            })
                            .build()
                    }
                    .build()
            )

            val oversizedRes = client.transcribeWavAudio(
                baseUrl = "https://api.openai.com/v1",
                apiKey = "sk-test",
                wavFile = oversizedWav
            )
            assertTrue("Oversized WAV must fail", oversizedRes.isFailure)
            assertTrue(oversizedRes.exceptionOrNull()?.message.orEmpty().contains("12 MiB"))
            assertEquals("Oversized WAV must fail before any network upload", 0, seenUrls.size)

            // 2. HTTP 404 on /audio/transcriptions must NOT silently fall back to /chat/completions
            val notFoundRes = client.transcribeWavAudio(
                baseUrl = "https://api.openai.com/v1",
                apiKey = "sk-test",
                wavFile = smallWav
            )
            assertTrue("404 on /audio/transcriptions must fail explicitly", notFoundRes.isFailure)
            assertEquals("Must only make the single /audio/transcriptions call with no silent fallback", 1, seenUrls.size)
            assertTrue(seenUrls.single().endsWith("/audio/transcriptions"))
            assertFalse(seenUrls.any { it.contains("/chat/completions") })

            // 3. resolveFastRealtimeAudioModel must not silently inject gemini-flash-lite-latest
            assertEquals(
                "",
                OpenAiCompatibleClient.resolveFastRealtimeAudioModel("https://generativelanguage.googleapis.com/v1beta/openai", "")
            )
        } finally {
            oversizedWav.delete()
            smallWav.delete()
        }
    }

    @Test fun transcribeAndTranslateAudioRejectsBlankModelWithoutGeminiFallbackOrNetworkCall() = runBlocking {
        val smallWav = File.createTempFile("privagpt_audio_blank_model_", ".wav")
        try {
            smallWav.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x24, 0x00, 0x00, 0x00))
            val networkCalls = AtomicInteger(0)
            val client = OpenAiCompatibleClient(
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        networkCalls.incrementAndGet()
                        okhttp3.Response.Builder()
                            .request(chain.request())
                            .protocol(okhttp3.Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"choices":[{"message":{"content":"{\"t\":\"hi\",\"tr\":\"مرحبا\"}"}}]}""".toByteArray().let {
                                okhttp3.ResponseBody.create(null, it)
                            })
                            .build()
                    }
                    .build()
            )

            val googleBlank = client.transcribeAndTranslateAudio(
                baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                apiKey = "AIza-test-key",
                wavFile = smallWav,
                targetLanguage = "Arabic",
                model = ""
            )
            assertTrue("Blank model on Gemini endpoint must fail explicitly", googleBlank.isFailure)
            assertEquals("Blank model must fail before any network request", 0, networkCalls.get())

            val openAiBlank = client.transcribeAndTranslateAudio(
                baseUrl = "https://api.openai.com/v1",
                apiKey = "sk-test",
                wavFile = smallWav,
                targetLanguage = "Arabic",
                model = "   "
            )
            assertTrue("Blank model on OpenAI endpoint must fail explicitly", openAiBlank.isFailure)
            assertEquals("Blank model must not fall through to /audio/transcriptions", 0, networkCalls.get())
        } finally {
            smallWav.delete()
        }
    }
}

/** Isolated host-only loopback fixture; the app constructor always installs PrivacyFirewall. */
internal fun newLoopbackTestClient() = OpenAiCompatibleClient(
    OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            require(chain.request().url.host == "127.0.0.1")
            chain.proceed(chain.request())
        }.build()
)
