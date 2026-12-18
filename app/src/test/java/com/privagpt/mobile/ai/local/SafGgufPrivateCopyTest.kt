package com.privagpt.mobile.ai.local

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class SafGgufPrivateCopyTest {
    @get:Rule val temp = TemporaryFolder()

    private fun sources(dir: File) = dir.listFiles().orEmpty().filter { it.name != "copy.lock" }
    private fun bytes(value: Int) = ByteArray(48) { value.toByte() }
    private suspend fun copy(dir: File, uri: String, body: ByteArray, size: Long? = body.size.toLong()): File =
        SafGgufPrivateCopy(dir).withFreshCopy(uri, size, { body.inputStream() }, {
            assertTrue(it.name.endsWith(".part"))
        }) { it }

    @Test fun sameNameAcrossUrisAndSameUriReplacementNeverReuseBytes() = runBlocking {
        val d = temp.newFolder()
        val first = copy(d, "content://first/model.gguf", bytes(1))
        val second = copy(d, "content://second/model.gguf", bytes(2))
        assertNotEquals(first.name, second.name)
        assertFalse(first.exists())
        assertArrayEquals(bytes(2), second.readBytes())
        val replaced = copy(d, "content://second/model.gguf", bytes(3))
        assertNotEquals(second.name, replaced.name)
        assertArrayEquals(bytes(3), replaced.readBytes())
        assertEquals(listOf(replaced), sources(d))
    }

    @Test fun truncatedWrongSizeInvalidAndCancelledCopiesAreNotPublished() = runBlocking {
        val d = temp.newFolder()
        var consumed = false
        suspend fun attempt(expected: Long?, open: () -> ByteArrayInputStream, validate: (File) -> Unit) {
            SafGgufPrivateCopy(d).withFreshCopy("content://provider/model", expected, open, validate) {
                consumed = true
            }
        }
        val body = bytes(1)
        val truncated = runCatching { attempt(90, { body.inputStream() }, {}) }.exceptionOrNull()
        assertTrue(truncated is IllegalStateException)
        val overlong = runCatching { attempt(30, { body.inputStream() }, {}) }.exceptionOrNull()
        assertTrue(overlong is IllegalStateException)
        val invalid = runCatching { attempt(null, { body.inputStream() }, { error("invalid header") }) }.exceptionOrNull()
        assertTrue(invalid is IllegalStateException)
        val cancelled = runCatching {
            attempt(null, {
                object : ByteArrayInputStream(body) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int = throw CancellationException()
                }
            }, {})
        }.exceptionOrNull()
        assertTrue(cancelled is CancellationException)
        assertFalse(consumed)
        assertTrue(sources(d).isEmpty())
    }

    @Test fun abandonedFilesAndNativeFailuresDoNotLeaveFallbacks() = runBlocking {
        val d = temp.newFolder()
        File(d, "pending-old.part").writeBytes(bytes(4))
        File(d, "saf-old.gguf").writeBytes(bytes(5))
        val thrown = runCatching {
            SafGgufPrivateCopy(d).withFreshCopy("content://provider/model", 48, { bytes(6).inputStream() }, {}) {
                assertArrayEquals(bytes(6), it.readBytes())
                error("native load rejected")
            }
        }.exceptionOrNull()
        assertTrue(thrown is IllegalStateException)
        assertTrue(sources(d).isEmpty())
    }
    @Test fun secondWriterCannotRemoveSlotBeforeFirstConsumerOpensFile() = runBlocking {
        val d = temp.newFolder()
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val secondStartedCopy = AtomicBoolean(false)
        val first = async(Dispatchers.IO) {
            SafGgufPrivateCopy(d).withFreshCopy("content://a/model", 48, { bytes(1).inputStream() }, {}) {
                entered.countDown()
                check(finish.await(5, TimeUnit.SECONDS))
                // Consumer deliberately opens the atomic publication after the next writer queues.
                assertArrayEquals(bytes(1), it.readBytes())
            }
        }
        check(entered.await(5, TimeUnit.SECONDS))
        val second = async(Dispatchers.IO) {
            SafGgufPrivateCopy(d).withFreshCopy("content://b/model", 48, {
                secondStartedCopy.set(true)
                bytes(2).inputStream()
            }, {}) { it }
        }
        try {
            delay(100)
            assertFalse(secondStartedCopy.get())
        } finally {
            finish.countDown()
        }
        withTimeout(5_000) {
            first.await()
            assertArrayEquals(bytes(2), second.await().readBytes())
        }
    }

}
