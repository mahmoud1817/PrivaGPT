package com.privagpt.mobile.core.privacy

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PrivacyTransportInterceptorTest {
    @Test fun blocksBeforeDownstreamAndRecordsOnlySafeMetadata() {
        val traces = mutableListOf<PrivacyTrace>()
        var localOnly = true
        var downstream = 0
        val client = OkHttpClient.Builder()
            .addInterceptor(PrivacyTransportInterceptor("cloud_ai", { localOnly }, traces::add))
            .addInterceptor { chain ->
                downstream++
                Response.Builder().request(chain.request()).code(204)
                    .protocol(Protocol.HTTP_1_1).message("Fake downstream")
                    .body(okhttp3.ResponseBody.create(null, ByteArray(0))).build()
            }.build()
        val request = Request.Builder().url("https://example.com/private-path?query=private")
            .header("Authorization", "Bearer synthetic-placeholder")
            .post("body-data".toRequestBody()).build()
        assertThrows(IOException::class.java) { client.newCall(request).execute().close() }
        assertEquals(0, downstream)
        assertEquals(listOf(PrivacyTrace("blocked", "cloud_ai", "https://example.com")), traces)
        localOnly = false
        client.newCall(request).execute().close()
        assertEquals(1, downstream)
        assertEquals(PrivacyTrace("transport_attempt", "cloud_ai", "https://example.com", 9L, "body"), traces.last())
    }
}
