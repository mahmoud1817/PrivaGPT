package com.privagpt.mobile.ai.speech

import com.privagpt.mobile.ai.cloud.OpenAiCompatibleClient
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.features.livesub.SubtitleInference
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class SpeechOfflineBoundaryTest {

    @Test
    fun speechToTextNeverCallsCloudInLocalGgufModeEvenWhenApiKeySaved() = runBlocking {
        val wav = File.createTempFile("stt-offline-", ".wav")
        try {
            wav.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x24, 0x00, 0x00, 0x00))
            val networkCalls = AtomicInteger(0)
            val client = OpenAiCompatibleClient(
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        networkCalls.incrementAndGet()
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"text":"should never run"}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    .build()
            )

            assertFalse(
                SpeechToTextEngine.canUseCloudSpeech(
                    activeAiMode = PreferredAiMode.LOCAL_GGUF,
                    firewallBlocked = false,
                    apiKey = "sk-saved-secret-key"
                )
            )
            assertFalse(
                SpeechToTextEngine.canUseCloudSpeech(
                    activeAiMode = PreferredAiMode.CLOUD_OPENAI,
                    firewallBlocked = true,
                    apiKey = "sk-saved-secret-key"
                )
            )
            assertTrue(
                SpeechToTextEngine.canUseCloudSpeech(
                    activeAiMode = PreferredAiMode.CLOUD_OPENAI,
                    firewallBlocked = false,
                    apiKey = "sk-saved-secret-key"
                )
            )

            val localModeResult = SpeechToTextEngine.transcribeCloudIfAllowed(
                wav = wav,
                languageCode = "ar",
                activeAiMode = PreferredAiMode.LOCAL_GGUF,
                firewallBlocked = false,
                apiBaseUrl = "https://api.openai.com/v1",
                apiKey = "sk-saved-secret-key",
                cloudClient = client
            )
            assertEquals("", localModeResult)
            assertEquals(0, networkCalls.get())

            val firewallBlockedResult = SpeechToTextEngine.transcribeCloudIfAllowed(
                wav = wav,
                languageCode = "ar",
                activeAiMode = PreferredAiMode.HYBRID_LOCAL_CLOUD,
                firewallBlocked = true,
                apiBaseUrl = "https://api.openai.com/v1",
                apiKey = "sk-saved-secret-key",
                cloudClient = client
            )
            assertEquals("", firewallBlockedResult)
            assertEquals(0, networkCalls.get())
        } finally {
            wav.delete()
        }
    }

    @Test
    fun subtitleInferenceApiBackendDoesNotPassChatModelToAudioTranscriptions() = runBlocking {
        val wav = File.createTempFile("subtitle-stt-", ".wav")
        try {
            wav.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x24, 0x00, 0x00, 0x00))
            val capturedRequests = mutableListOf<Pair<String, String>>()
            val client = OpenAiCompatibleClient(
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        val req = chain.request()
                        val buf = Buffer()
                        req.body?.writeTo(buf)
                        capturedRequests += req.url.toString() to buf.readUtf8()
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"text":"مرحبا بكم"}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    .build()
            )

            val openAiTranscript = SubtitleInference.transcribeViaApiBackend(
                cloudClient = client,
                baseUrl = "https://api.openai.com/v1",
                apiKey = "sk-openai-test",
                wav = wav,
                sourceCode = "ar"
            )
            assertEquals("مرحبا بكم", openAiTranscript)
            assertEquals("https://api.openai.com/v1/audio/transcriptions", capturedRequests[0].first)
            assertTrue("OpenAI STT must use whisper-1", capturedRequests[0].second.contains("whisper-1"))
            assertFalse(capturedRequests[0].second.contains("gpt-4o"))

            val groqTranscript = SubtitleInference.transcribeViaApiBackend(
                cloudClient = client,
                baseUrl = "https://api.groq.com/openai/v1",
                apiKey = "gsk_test_12345678901234567890",
                wav = wav,
                sourceCode = "ar"
            )
            assertEquals("مرحبا بكم", groqTranscript)
            assertEquals("https://api.groq.com/openai/v1/audio/transcriptions", capturedRequests[1].first)
            assertTrue("Groq STT must use whisper-large-v3-turbo", capturedRequests[1].second.contains("whisper-large-v3-turbo"))
            assertFalse(capturedRequests[1].second.contains("llama-3"))
        } finally {
            wav.delete()
        }
    }

    @Test
    fun missingSelectedLocalWhisperThrowsErrorInsteadOfSilentCloudFallback() = runBlocking {
        val wav = File.createTempFile("stt-missing-whisper-", ".wav")
        try {
            wav.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x24, 0x00, 0x00, 0x00))
            val networkCalls = AtomicInteger(0)
            val client = OpenAiCompatibleClient(
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        networkCalls.incrementAndGet()
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"text":"should never upload"}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    .build()
            )
            val missingModelPath = File(wav.parentFile, "nonexistent-whisper-ggml-tiny.bin").absolutePath
            var thrown: Throwable? = null
            try {
                SpeechToTextEngine.transcribeCloudIfAllowed(
                    wav = wav,
                    languageCode = "ar",
                    activeAiMode = PreferredAiMode.CLOUD_OPENAI,
                    firewallBlocked = false,
                    apiBaseUrl = "https://api.openai.com/v1",
                    apiKey = "sk-saved-secret-key",
                    cloudClient = client,
                    selectedWhisperPath = missingModelPath
                )
            } catch (t: Throwable) {
                thrown = t
            }
            assertTrue("Missing selected local Whisper must throw IllegalStateException", thrown is IllegalStateException)
            assertEquals("Must not silently upload to cloud when selected Whisper model is missing", 0, networkCalls.get())
        } finally {
            wav.delete()
        }
    }

    @Test
    fun selectedLocalWhisperDisappearingBeforeExecutionNeverFallsBackToCloud() = runBlocking {
        val tempWhisper = File.createTempFile("whisper-race-", ".bin")
        try {
            tempWhisper.writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))
            assertTrue("Whisper file exists when selected", tempWhisper.isFile)

            val cloudCalls = AtomicInteger(0)
            var thrown: Throwable? = null
            try {
                SpeechToTextEngine.transcribeRouted(
                    selectedWhisperPath = tempWhisper.absolutePath,
                    activeAiMode = PreferredAiMode.CLOUD_OPENAI,
                    firewallBlocked = false,
                    apiKey = "sk-saved-secret-key",
                    runLocal = { modelPath ->
                        // Simulate TOCTOU disappearance right before local open/execution.
                        tempWhisper.delete()
                        if (!File(modelPath).isFile) {
                            throw IllegalStateException("Selected local Whisper model is missing on disk.")
                        }
                        "unexpected"
                    },
                    runCloud = {
                        cloudCalls.incrementAndGet()
                        "should never upload"
                    }
                )
            } catch (t: Throwable) {
                thrown = t
            }
            assertTrue("Disappearing local Whisper must fail inside local path", thrown is IllegalStateException)
            assertEquals("Disappearing local Whisper must never reclassify request as cloud", 0, cloudCalls.get())
        } finally {
            tempWhisper.delete()
        }
    }

    @Test
    fun whisperNativeErrorStringsThrowInsteadOfCorruptingSrtAndPcmPrepPadsShortClips() {
        for (err in listOf(
            "ERROR: Whisper not initialized",
            "ERROR: WAV must be PCM16 mono 16kHz",
            "ERROR: whisper_full failed",
            """{"error":"whisper_full failed"}"""
        )) {
            val threw = runCatching { SpeechToTextEngine.validateNativeTranscript(err) }.isFailure
            assertTrue("Must throw on native Whisper error '$err'", threw)
        }
        assertEquals("مرحبا بكم", SpeechToTextEngine.validateNativeTranscript("  مرحبا بكم  "))

        val validWav = File.createTempFile("whisper-valid-", ".wav")
        try {
            val shortQuietClip = ShortArray(4_000) { idx -> if (idx % 2 == 0) 20 else -20 }
            val prepared = com.privagpt.mobile.features.livesub.SubtitleFileEngine.prepareSamplesForWhisper(shortQuietClip)
            assertTrue("Short quiet clip must not be dropped as silence", prepared != null)
            assertEquals("Short clip must be padded to >= 1.0s (16000 samples)", 16_000, prepared!!.size)
            com.privagpt.mobile.features.livesub.WavAudioUtil.writePcm16MonoWav(prepared, 16_000, validWav)
            SpeechToTextEngine.validatePcm16Mono16kWav(validWav)
        } finally {
            validWav.delete()
        }
    }
}
