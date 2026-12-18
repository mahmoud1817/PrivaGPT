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
import org.junit.Assert.assertTrue
import org.junit.Test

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
