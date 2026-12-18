package com.privagpt.mobile.ai.local

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelDownloadIntegrityTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun curatedCatalogPinsEveryUrlDigestAndByteCount() {
        val models = CuratedModelCatalog.MODELS
        assertEquals(6, models.size)
        assertEquals(models.size, models.map { it.id }.toSet().size)
        assertEquals(models.size, models.map { it.fileName }.toSet().size)
        for (entry in models) {
            assertTrue(entry.downloadUrl.matches(Regex("https://huggingface\\.co/[^/]+/[^/]+/resolve/[0-9a-f]{40}/[^/]+\\.gguf")))
            assertEquals(entry.sha256, ModelDownloadIntegrity.sha256(entry.sha256))
            assertTrue(ModelDownloadIntegrity.validByteCount(entry.sizeBytes))
        }
    }

    @Test fun onlyExactRangeWithStrongUnchangedValidatorCanAppend() {
        val state = ModelDownloadIntegrity.Receipt("source", "\"old\"", 1000L)
        fun accepts(range: String?, etag: String? = "\"old\"", length: Long = 600L) =
            ModelDownloadIntegrity.canAppend(state, 400L, range, etag, length)
        assertTrue(accepts("bytes 400-999/1000"))
        assertFalse(accepts("bytes 399-999/1000"))
        assertFalse(accepts("bytes 400-999/1100"))
        assertFalse(accepts("bytes 400-998/1000"))
        assertFalse(accepts("bytes 400-999/1000", "\"changed\""))
        assertFalse(accepts("bytes 400-999/1000", "W/\"old\""))
        assertFalse(accepts("bytes 400-999/1000", null))
        assertFalse(accepts("bytes 400-999/1000", length = 599L))
        assertFalse(accepts("bytes 400-999/*"))
        assertTrue(accepts("bytes 400-999/1000", length = -1L))
    }

    @Test fun receiptRequiresTheSameSourceAndSize() {
        val file = temp.newFile("receipt")
        val url = "https://model.invalid/file.gguf"
        val identity = ModelDownloadIntegrity.sourceId(url, "a".repeat(64))
        val state = ModelDownloadIntegrity.Receipt(identity, "\"etag\"", 900L)
        ModelDownloadIntegrity.writeReceipt(file, state)
        assertEquals(state, ModelDownloadIntegrity.readReceipt(file, identity, 900))
        assertNull(ModelDownloadIntegrity.readReceipt(file, identity, 901))
        assertNull(ModelDownloadIntegrity.readReceipt(file,
            ModelDownloadIntegrity.sourceId(url, "b".repeat(64)), null))
        assertNull(ModelDownloadIntegrity.readReceipt(file,
            ModelDownloadIntegrity.sourceId(url + "?new=true", "a".repeat(64)), null))
    }

    @Test fun interruptedDownloadResumesWithIfRangeAndPublishesOnlyAfterDigestMatches() = runBlocking {
        val bytes = sample("same")
        val start = 700
        val seen = CopyOnWriteArrayList<Request>()
        val dir = temp.newFolder("models")
        val mgr = manager(dir) { req ->
            seen += req
            if (seen.size == 1) response(req, 200, interrupted(bytes, start), "\"stable\"")
            else response(req, 206, bytes.copyOfRange(start, bytes.size).toResponseBody(),
                "\"stable\"", "bytes $start-${bytes.size - 1}/${bytes.size}")
        }
        mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(bytes)).getOrThrow()
        await(mgr, DownloadPhase.FAILED)
        assertEquals(start.toLong(), File(dir, "$name.part").length())
        assertFalse(File(dir, name).exists())

        mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(bytes)).getOrThrow()
        await(mgr, DownloadPhase.COMPLETED)
        assertEquals("bytes=$start-", seen[1].header("Range"))
        assertEquals("\"stable\"", seen[1].header("If-Range"))
        assertEquals("identity", seen[1].header("Accept-Encoding"))
        assertArrayEquals(bytes, File(dir, name).readBytes())
        assertFalse(File(dir, "$name.part.meta").exists())
    }

    @Test fun changedEtagOn206DiscardsPrefixBeforeAFullRetry() = runBlocking {
        val old = sample("past")
        val new = sample("next")
        val start = 650
        val seen = CopyOnWriteArrayList<Request>()
        val dir = temp.newFolder()
        val mgr = manager(dir) { req ->
            seen += req
            when (seen.size) {
                1 -> response(req, 200, interrupted(old, start), "\"first\"")
                2 -> response(req, 206, new.copyOfRange(start, new.size).toResponseBody(),
                    "\"changed\"", "bytes $start-${new.size - 1}/${new.size}")
                else -> response(req, 200, new.toResponseBody(), "\"changed\"")
            }
        }
        mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(new)).getOrThrow()
        await(mgr, DownloadPhase.FAILED)
        mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(new)).getOrThrow()
        await(mgr, DownloadPhase.COMPLETED)
        assertEquals(3, seen.size)
        assertEquals("\"first\"", seen[1].header("If-Range"))
        assertNull(seen[2].header("Range"))
        assertArrayEquals(new, File(dir, name).readBytes())
    }

    @Test fun full200AfterRangeRequestReplacesRatherThanAppends() = runBlocking {
        val prior = sample("past")
        val bytes = sample("next")
        val seen = CopyOnWriteArrayList<Request>()
        val dir = temp.newFolder()
        val mgr = manager(dir) { req ->
            seen += req
            if (seen.size == 1) response(req, 200, interrupted(prior, 300), "\"first\"")
            else response(req, 200, bytes.toResponseBody(), "\"changed\"")
        }
        mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(bytes)).getOrThrow()
        await(mgr, DownloadPhase.FAILED)
        mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(bytes)).getOrThrow()
        await(mgr, DownloadPhase.COMPLETED)
        assertEquals(2, seen.size)
        assertEquals("bytes=300-", seen[1].header("Range"))
        assertArrayEquals(bytes, File(dir, name).readBytes())
    }

    @Test fun shaMismatchRemovesBadPartialWithoutReplacingExistingDifferentModel() = runBlocking {
        val correct = sample("good")
        val old = sample("past")
        val bad = sample("oops")
        val seen = CopyOnWriteArrayList<Request>()
        val dir = temp.newFolder()
        File(dir, name).writeBytes(old)
        val mgr = manager(dir) { req ->
            seen += req
            response(req, 200, bad.toResponseBody(), "\"from-server\"")
        }
        mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(correct)).getOrThrow()
        val failure = await(mgr, DownloadPhase.FAILED)
        assertTrue(failure.message.contains("SHA-256"))
        assertEquals(1, seen.size)
        assertArrayEquals(old, File(dir, name).readBytes())
        assertFalse(File(dir, "$name.part").exists())
        assertFalse(File(dir, "$name.part.meta").exists())
    }

    @Test fun immediateResumeDoesNotOpenANewWriterUntilThePausedWriterExits() = runBlocking {
        val bytes = sample("safe")
        val offset = 700
        val writerBlocked = CountDownLatch(1)
        val releaseWriter = CountDownLatch(1)
        val resumed = CountDownLatch(1)
        val seen = CopyOnWriteArrayList<Request>()
        val dir = temp.newFolder()
        val mgr = manager(dir) { req ->
            seen += req
            if (seen.size == 1) {
                response(req, 200, interrupted(bytes, offset) {
                    writerBlocked.countDown()
                    if (!releaseWriter.await(4L, TimeUnit.SECONDS)) throw IOException("test timed out")
                }, "\"stable\"")
            } else {
                resumed.countDown()
                response(req, 206, bytes.copyOfRange(offset, bytes.size).toResponseBody(),
                    "\"stable\"", "bytes $offset-${bytes.size - 1}/${bytes.size}")
            }
        }
        try {
            mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(bytes)).getOrThrow()
            assertTrue(writerBlocked.await(3L, TimeUnit.SECONDS))
            mgr.pauseDownload()
            assertEquals(DownloadPhase.PAUSED, mgr.state.value.phase)
            mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(bytes)).getOrThrow()
            assertFalse(resumed.await(150L, TimeUnit.MILLISECONDS))
        } finally {
            releaseWriter.countDown()
        }
        await(mgr, DownloadPhase.COMPLETED)
        assertEquals("bytes=$offset-", seen[1].header("Range"))
        assertArrayEquals(bytes, File(dir, name).readBytes())
    }

    @Test fun reusesOnlyAValidExistingFileWithAnExactDigest() = runBlocking {
        val bytes = sample("safe")
        val dir = temp.newFolder()
        File(dir, name).writeBytes(bytes)
        val mgr = manager(dir) { error("Verified cached model should not start a download.") }
        mgr.startOrResumeDownload("custom", url, name, expectedSha256 = sha(bytes)).getOrThrow()
        await(mgr, DownloadPhase.COMPLETED)
        assertEquals(File(dir, name).absolutePath, mgr.state.value.completedPath)
    }

    @Test fun missingCustomChecksumAndInsecureUrlAreRejectedBeforeNetwork() {
        val dir = temp.newFolder()
        val mgr = manager(dir) { error("Invalid requests should never reach the network.") }
        assertTrue(mgr.startOrResumeDownload("custom", url, name).isFailure)
        assertTrue(mgr.startOrResumeDownload("custom", url, "../$name", expectedSha256 = "a".repeat(64)).isFailure)
        assertTrue(mgr.startOrResumeDownload("custom", "http://model.invalid/$name", name, expectedSha256 = "a".repeat(64)).isFailure)
        assertEquals(DownloadPhase.IDLE, mgr.state.value.phase)
    }

    private fun manager(dir: File, reply: (Request) -> Response): ModelDownloadManager {
        val env = object : ModelDownloadEnvironment {
            override fun directory() = dir
            override fun availableBytes(directory: File) = 2L * 1024 * 1024 * 1024
            override fun isOnWifiOrUnmetered() = true
            override fun isNetworkConnected() = true
        }
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { reply(it.request()) }).build()
        return ModelDownloadManager(env, http)
    }

    private suspend fun await(mgr: ModelDownloadManager, phase: DownloadPhase) =
        withTimeout(5_000L) { mgr.state.first { it.phase == phase } }

    private fun response(req: Request, code: Int, body: ResponseBody, etag: String, range: String? = null): Response =
        Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("mock")
            .header("ETag", etag).apply { if (range != null) header("Content-Range", range) }.body(body).build()

    private fun interrupted(bytes: ByteArray, prefix: Int, beforeFailure: () -> Unit = {}): ResponseBody = object : ResponseBody() {
        private val payload = Buffer().write(bytes, 0, prefix)
        private val source = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (payload.exhausted()) {
                    beforeFailure()
                    throw IOException("simulated download interruption")
                }
                return payload.read(sink, byteCount)
            }
            override fun close() = Unit
            override fun timeout(): Timeout = Timeout.NONE
        }.buffer()
        override fun contentType() = null
        override fun contentLength() = bytes.size.toLong()
        override fun source(): BufferedSource = source
    }

    private fun sample(label: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun int(x: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(x).array())
        fun long(x: Long) = out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(x).array())
        fun str(x: String) { val bytes = x.toByteArray(); long(bytes.size.toLong()); out.write(bytes) }
        out.write("GGUF".toByteArray())
        int(3)
        long(120)
        long(2)
        str("general.architecture")
        int(8)
        str("qwen2")
        str("general.name")
        int(8)
        str(label)
        out.write(ByteArray(2_000))
        return out.toByteArray()
    }

    private fun sha(payload: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }

    companion object {
        private const val name = "model.gguf"
        private const val url = "https://model.invalid/model.gguf"
    }
}
