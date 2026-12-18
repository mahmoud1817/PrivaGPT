package com.privagpt.mobile.core.security

import com.privagpt.mobile.ai.cloud.OpenAiCompatibleClient
import com.privagpt.mobile.ai.cloud.newLoopbackTestClient
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.provider.ProviderErrorKind
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OriginCredentialIsolationTest {

    @Test
    fun `normalizes origins stripping default ports, paths, and case differences`() {
        assertEquals("https://api.openai.com", EndpointOriginPolicy.normalizeOrigin("HTTPS://Api.OpenAI.COM:443/v1/"))
        assertEquals("http://localhost", EndpointOriginPolicy.normalizeOrigin("http://LOCALHOST:80/v1"))
        assertEquals("http://127.0.0.1:11434", EndpointOriginPolicy.normalizeOrigin("http://127.0.0.1:11434/v1/chat"))
        assertEquals("https://api.groq.com", EndpointOriginPolicy.normalizeOrigin("api.groq.com/openai/v1"))
        assertEquals("", EndpointOriginPolicy.normalizeOrigin("   "))
    }

    @Test
    fun `migrates legacy key once to active origin and keeps other origins blank`() {
        val backing = mutableMapOf(OriginCredentialStore.LEGACY_KEY to "Bearer AIzaLegacyKey99")
        val store = OriginCredentialStore(
            read = { backing[it] },
            write = { k, v -> if (v == null) backing.remove(k) else backing[k] = v }
        )

        val geminiUrl = "https://generativelanguage.googleapis.com/v1beta/openai"
        val openAiUrl = "https://api.openai.com/v1"

        store.migrateLegacyKeyIfNeeded(geminiUrl)

        assertNull(backing[OriginCredentialStore.LEGACY_KEY])
        assertEquals("1", backing[OriginCredentialStore.MIGRATION_SENTINEL_KEY])
        assertEquals("AIzaLegacyKey99", store.getKey(geminiUrl))
        assertEquals("", store.getKey(openAiUrl))
        assertFalse(store.hasKey(openAiUrl))

        // Re-running migration must not copy keys anywhere else.
        store.migrateLegacyKeyIfNeeded(openAiUrl)
        assertEquals("", store.getKey(openAiUrl))
    }

    @Test
    fun `failed legacy migration write preserves old key and retries`() {
        val base = "https://api.openai.com/v1"
        val backing = mutableMapOf(OriginCredentialStore.LEGACY_KEY to "synthetic-key")
        var failWrite = true
        val store = OriginCredentialStore(
            read = { backing[it] },
            write = { k, v ->
                if (failWrite) throw IllegalStateException("test storage unavailable")
                if (v == null) backing.remove(k) else backing[k] = v
            }
        )
        assertTrue(runCatching { store.migrateLegacyKeyIfNeeded(base) }.isFailure)
        assertEquals("synthetic-key", backing[OriginCredentialStore.LEGACY_KEY])
        assertNull(backing[OriginCredentialStore.MIGRATION_SENTINEL_KEY])
        failWrite = false
        store.migrateLegacyKeyIfNeeded(base)
        assertEquals("synthetic-key", store.getKey(base))
        assertNull(backing[OriginCredentialStore.LEGACY_KEY])
    }

    @Test
    fun `stores, isolates, and clears keys independently per origin`() {
        val backing = mutableMapOf<String, String>()
        val store = OriginCredentialStore(
            read = { backing[it] },
            write = { k, v -> if (v == null) backing.remove(k) else backing[k] = v }
        )
        val originA = "https://api.openai.com/v1"
        val originASameHostDifferentPath = "https://api.openai.com:443/v2/models"
        val originB = "https://openrouter.ai/api/v1"

        store.setKey(originA, "Bearer sk-openai-111")
        assertEquals("sk-openai-111", store.getKey(originASameHostDifferentPath))
        assertEquals("", store.getKey(originB))

        store.setKey(originB, "sk-or-222")
        assertEquals("sk-openai-111", store.getKey(originA))
        assertEquals("sk-or-222", store.getKey(originB))

        store.clearKey(originA)
        assertEquals("", store.getKey(originA))
        assertEquals("sk-or-222", store.getKey(originB))
    }

    @Test
    fun `blocks cleartext outside exact loopback and allows LAN over HTTPS`() {
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://api.example.com/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("HTTP://remote.host:8080/v1"))
        assertNull(EndpointOriginPolicy.validateRequestTransport("https://api.example.com/v1"))
        assertNull(EndpointOriginPolicy.validateRequestTransport("http://127.0.0.1:11434/v1"))
        assertNull(EndpointOriginPolicy.validateRequestTransport("http://localhost:8080/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://192.168.1.50:11434/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://my-pc.local:11434/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://localhost.example:11434/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://127.0.0.2:11434/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://localhost:65536/v1"))
        assertNull(EndpointOriginPolicy.validateRequestTransport("https://192.168.1.50:11434/v1"))
        assertNull(EndpointOriginPolicy.validateRequestTransport("http://[::1]:8080/v1"))
        assertEquals("", EndpointOriginPolicy.normalizeOrigin("https://account:example@api.example.com/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://10.example.invalid/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://192.168.example.invalid/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://172.16.example.invalid/v1"))
        assertNotNull(EndpointOriginPolicy.validateRequestTransport("http://api.example.com/v1"))
        val error = EndpointOriginPolicy.validateRequestTransport("http://api.example.com/v1?tag=private-value")
        assertNotNull(error)
        assertFalse(error.orEmpty().contains("private-value"))
    }

    @Test
    fun `a configured provider cannot redirect a chat request to a different origin`() = runBlocking {
        val address = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 10, address).use { original ->
            ServerSocket(0, 10, address).use { unexpected ->
                original.soTimeout = 4500
                unexpected.soTimeout = 500
                val destination = "http://127.0.0.1:${unexpected.localPort}/v1/chat/completions"
                val provider = launch(Dispatchers.IO) {
                    original.accept().use { socket ->
                        val input = socket.getInputStream().bufferedReader()
                        while (!input.readLine().isNullOrEmpty()) Unit
                        val response = "HTTP/1.1 307 Temporary Redirect\r\nLocation: $destination\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().write(response.toByteArray())
                        socket.getOutputStream().flush()
                    }
                }
                val events = withTimeout(5000) {
                    newLoopbackTestClient().streamChat(
                        "http://127.0.0.1:${original.localPort}/v1", "", "m", "", "synthetic test"
                    ).toList()
                }
                provider.join()
                assertTrue(events.single() is AiStreamEvent.Error)
                val accepted = runCatching { unexpected.accept().use {} }
                assertTrue(accepted.exceptionOrNull() is java.net.SocketTimeoutException)
            }
        }
    }

    @Test
    fun `two-origin loopback sends credentials only to the assigned origin and rejects remote cleartext`() {
        val backing = mutableMapOf<String, String>()
        val store = OriginCredentialStore(
            read = { backing[it] },
            write = { k, v -> if (v == null) backing.remove(k) else backing[k] = v }
        )

        val headersA = CopyOnWriteArrayList<List<String>>()
        val headersB = CopyOnWriteArrayList<List<String>>()

        fun acceptOne(server: ServerSocket, sink: MutableList<List<String>>) {
            server.accept().use { socket ->
                socket.soTimeout = 5000
                val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                val hdrs = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                sink.add(hdrs)
                val len = hdrs.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                    ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                repeat(len) { reader.read() }
                val sse = "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n".toByteArray()
                val respHdr = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${sse.size}\r\nConnection: close\r\n\r\n"
                socket.getOutputStream().apply {
                    write(respHdr.toByteArray(Charsets.US_ASCII))
                    write(sse)
                    flush()
                }
            }
        }

        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { serverA ->
            ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { serverB ->
                serverA.soTimeout = 5000
                serverB.soTimeout = 5000
                val urlA = "http://127.0.0.1:${serverA.localPort}/v1"
                val urlB = "http://127.0.0.1:${serverB.localPort}/v1"
                store.setKey(urlA, "key-alpha")

                runBlocking {
                    val srvA = launch(Dispatchers.IO) { acceptOne(serverA, headersA) }
                    val srvB = launch(Dispatchers.IO) {
                        acceptOne(serverB, headersB)
                        acceptOne(serverB, headersB)
                    }

                    val client = newLoopbackTestClient()
                    val evA = withTimeout(5000) {
                        client.streamChat(urlA, store.getKey(urlA), "m", "", "hi").toList()
                    }
                    assertTrue(evA.last() is AiStreamEvent.Completed)

                    // Origin B has no key assigned: no Authorization header may leak from A.
                    val evB1 = withTimeout(5000) {
                        client.streamChat(urlB, store.getKey(urlB), "m", "", "hi").toList()
                    }
                    assertTrue(evB1.last() is AiStreamEvent.Completed)

                    // Assign a distinct key to Origin B and verify each keeps its own credential.
                    store.setKey(urlB, "key-beta")
                    val evB2 = withTimeout(5000) {
                        client.streamChat(urlB, store.getKey(urlB), "m", "", "hi").toList()
                    }
                    assertTrue(evB2.last() is AiStreamEvent.Completed)

                    srvA.join()
                    srvB.join()
                }
            }
        }

        val authA = headersA.first().firstOrNull { it.startsWith("Authorization:", ignoreCase = true) }
        assertEquals("Authorization: Bearer key-alpha", authA)

        assertEquals(2, headersB.size)
        assertTrue(headersB[0].none { it.startsWith("Authorization:", ignoreCase = true) })
        val authB2 = headersB[1].firstOrNull { it.startsWith("Authorization:", ignoreCase = true) }
        assertEquals("Authorization: Bearer key-beta", authB2)

        // Remote cleartext HTTP with credential must fail before any network I/O.
        runBlocking {
            val client = OpenAiCompatibleClient()
            val health = client.testConnection("http://api.example.invalid/v1", "sk-secret", "gpt-4o-mini")
            assertFalse(health.ok)
            assertEquals(ProviderErrorKind.BAD_KEY, health.errorKind)
            assertTrue(health.message.contains("http", ignoreCase = true))

            val streamEvents = client.streamChat("http://api.example.invalid/v1", "sk-secret", "gpt-4o-mini", "", "hi").toList()
            assertEquals(1, streamEvents.size)
            assertTrue(streamEvents.first() is AiStreamEvent.Error)
        }
    }
}
