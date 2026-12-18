package com.privagpt.mobile.features.assistanttrigger

import android.content.Context
import com.privagpt.mobile.core.perception.ScreenSnapshot
import java.io.File
import java.util.UUID

/** Single-use private handoff from the system assistant process to the exported popup. */
internal object AssistantCaptureHandoff {
    const val EXTRA_TOKEN = "private_assist_capture_token"
    private const val MAX_AGE_MS = 10_000L
    private const val MAX_CACHE_AGE_MS = 300_000L
    private val tokenPattern = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

    data class Capture(val snapshot: ScreenSnapshot, val image: File?)

    fun prepare(context: Context, snapshot: ScreenSnapshot, screenshot: File?): String? =
        prepareIn(storage(context), snapshot, screenshot)

    internal fun prepareIn(dir: File, snapshot: ScreenSnapshot, screenshot: File?): String? = runCatching {
        val now = System.currentTimeMillis()
        dir.listFiles().orEmpty().filter { now - it.lastModified() > MAX_CACHE_AGE_MS }.forEach { it.delete() }
        val token = UUID.randomUUID().toString()
        screenshot?.takeIf(File::isFile)?.copyTo(File(dir, "$token.jpg"))
        File(dir, "$token.json").writeText(snapshot.copy(screenshotPath = null).toCompactJson())
        token
    }.getOrNull()

    fun consume(context: Context, token: String?): Capture? =
        consumeIn(storage(context), token)

    internal fun consumeIn(dir: File, token: String?, now: Long = System.currentTimeMillis()): Capture? = runCatching {
        token?.takeIf { tokenPattern.matches(it) } ?: return null
        val metadata = File(dir, "$token.json")
        val age = now - metadata.lastModified()
        if (age !in 0L..MAX_AGE_MS) return null
        val raw = metadata.readText()
        if (!metadata.delete()) return null
        val snap = ScreenSnapshot.fromJson(raw) ?: return null
        Capture(snap, File(dir, "$token.jpg").takeIf(File::isFile))
    }.getOrNull()

    private fun storage(context: Context): File =
        File(context.cacheDir, "assistant_handoff").apply { mkdirs() }
}
