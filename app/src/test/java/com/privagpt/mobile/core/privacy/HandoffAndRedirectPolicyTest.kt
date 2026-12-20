package com.privagpt.mobile.core.privacy

import com.privagpt.mobile.data.db.ToolKind
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandoffAndRedirectPolicyTest {
    @Test fun opaqueToolsAndExternalContentHandoffsRequirePolicyGate() {
        for (name in listOf("browser_search", "youtube_search", "open_url", "whatsapp_message", "telegram_message", "send_message", "OPEN_URL")) {
            assertTrue(name, toolRequiresExternalHandoff(name, ToolKind.BUILTIN))
        }
        assertTrue(toolRequiresExternalHandoff("custom", ToolKind.SHELL_TEMPLATE))
        assertTrue(toolRequiresExternalHandoff("custom", ToolKind.INTENT_URI))
        for (name in listOf("launch_app", "read_screen", "wait")) {
            assertFalse(name, toolRequiresExternalHandoff(name, ToolKind.BUILTIN))
        }
    }

    @Test fun builtinRunShellRequiresExternalHandoffUnderLocalOnly() {
        assertTrue(toolRequiresExternalHandoff("run_shell", ToolKind.BUILTIN))
        assertTrue(toolRequiresExternalHandoff("RUN_SHELL", ToolKind.BUILTIN))
    }

    // Two synthetic loopback HTTP responders, never a public host/model/provider.
    @Test fun logsBothActualDownloadOriginsWithoutPathsOrQueries() {
        val pool = Executors.newFixedThreadPool(2)
        val endpoint = InetAddress.getByName("127.0.0.1")
        try {
            ServerSocket(0, 1, endpoint).use { first ->
                ServerSocket(0, 1, endpoint).use { second ->
                    first.soTimeout = 3000
                    second.soTimeout = 3000
                    val a = pool.submit { serve(first, "302 Found",
                        "Location: http://127.0.0.1:${second.localPort}/synthetic-destination?fixture=value\r\n") }
                    val b = pool.submit { serve(second, "200 OK") }
                    val rows = mutableListOf<PrivacyTrace>()
                    val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
                        .addInterceptor(PrivacyTransportInterceptor("model_download", { false }, rows::add, recordAllowed = false))
                        .addNetworkInterceptor(PrivacyTransportInterceptor("model_download", { false }, rows::add))
                        .callTimeout(5, TimeUnit.SECONDS)
                        .build()
                    val request = Request.Builder()
                        .url("http://127.0.0.1:${first.localPort}/synthetic-start?fixture=value").build()
                    client.newCall(request).execute().use { assertEquals(200, it.code) }
                    a.get(5, TimeUnit.SECONDS); b.get(5, TimeUnit.SECONDS)
                    assertEquals(
                        listOf("http://127.0.0.1:${first.localPort}", "http://127.0.0.1:${second.localPort}"),
                        rows.map { it.origin }
                    )
                    assertTrue(rows.all { it.kind == "transport_attempt" && it.contentType == "model_file" })
                }
            }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun serve(server: ServerSocket, status: String, extraHeaders: String = "") {
        server.accept().use { socket ->
            socket.soTimeout = 3000
            val input = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
            }
            socket.getOutputStream().apply {
                write("HTTP/1.1 $status\r\n${extraHeaders}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                flush()
            }
        }
    }
}
