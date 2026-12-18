package com.privagpt.mobile.ai.local

import android.app.ActivityManager
import android.app.Application
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.privagpt.mobile.BuildConfig
import com.privagpt.mobile.ai.common.ChatTurn
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.thread
import com.google.ai.edge.litertlm.Message as ModelMessage

private const val TAG = "PrivaLiteRtBackend"
private const val GENERATE = 1
private const val REPLY = 2
private const val ABORT = 3

private fun Context.npuLibrariesPresent(): Boolean =
    LiteRtNpuPolicy.libraries.all { File(applicationInfo.nativeLibraryDir, it).isFile }

private fun Context.companionModel(): File? =
    getExternalFilesDir("litertlm-npu")?.let { File(it, LiteRtNpuPolicy.NPU_MODEL) }

internal fun Context.canTryPrivaNpu(cpuPath: File, displayName: String): Boolean {
    if (!BuildConfig.PRIVA_EXPERIMENTAL_NPU || Build.VERSION.SDK_INT < 31) return false
    val mem = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    return LiteRtNpuPolicy.accepts(
        true, Build.VERSION.SDK_INT, Build.SOC_MODEL, "arm64-v8a" in Build.SUPPORTED_64_BIT_ABIS,
        displayName, cpuPath.length(), companionModel()?.length() ?: 0L,
        mem.lowMemory, mem.availMem / (1024 * 1024), npuLibrariesPresent(),
    )
}

/** Private, short-lived NPU process. A native abort must not kill the UI/CPU runtime. */
class LiteRtNpuService : Service() {
    private var started = false
    private val endpoint = Messenger(Handler(Looper.getMainLooper()) { command ->
        if (!isTrialProcess() || command.sendingUid != Process.myUid()) return@Handler true
        if (command.what == ABORT) {
            Process.killProcess(Process.myPid())
            return@Handler true
        }
        if (command.what != GENERATE || started) return@Handler true
        val receiver = command.replyTo ?: return@Handler true
        started = true
        val input = command.data
        thread(name = "PrivaNpuTrial", isDaemon = true) {
            val reply = runCatching { generate(input) }.getOrElse {
                Log.w(TAG, "Experimental NPU request failed: ${it.javaClass.simpleName}")
                null
            }
            runCatching {
                receiver.send(Message.obtain(null, REPLY).apply {
                    data = Bundle().apply { putString("text", reply) }
                })
            }
            // Return the result, then terminate this one-use process, reclaiming all vendor state.
            Process.killProcess(Process.myPid())
        }
        true
    })

    private fun isTrialProcess() =
        BuildConfig.PRIVA_EXPERIMENTAL_NPU && Application.getProcessName() == "$packageName:litert_npu"

    override fun onBind(intent: Intent): IBinder? = if (isTrialProcess()) endpoint.binder else null

    override fun onUnbind(intent: Intent): Boolean {
        // User cancellation / connection loss while vendor JNI is blocked.
        if (isTrialProcess()) Process.killProcess(Process.myPid())
        return false
    }

    private fun generate(input: Bundle): String {
        check(BuildConfig.PRIVA_EXPERIMENTAL_NPU && Build.VERSION.SDK_INT >= 31 &&
            Build.SOC_MODEL.equals("SM8750", ignoreCase = true) && npuLibrariesPresent())
        val model = checkNotNull(companionModel())
        check(model.isFile && model.length() == LiteRtNpuPolicy.NPU_BYTES)
        // Run all model interpretation in this process, not the main app.
        val header = model.inputStream().buffered().use { LiteRtLmContainer.read(it, model.length()) }
        check(header != null) { "Invalid NPU container." }
        val prompt = checkNotNull(input.getString("prompt")).take(4200)
        val instructions = input.getString("system")?.take(1600)?.takeIf(String::isNotBlank)?.let { Contents.of(it) }
        val history = input.getStringArrayList("history").orEmpty().chunked(2).takeLast(6).mapNotNull {
            val body = it.getOrNull(1)?.take(840) ?: return@mapNotNull null
            if (it[0] == ChatTurn.USER) ModelMessage.user(body) else ModelMessage.model(body)
        }
        val cache = File(cacheDir, "litertlm-qualcomm-sm8750")
        check(cache.isDirectory || cache.mkdirs())
        return Engine(
            EngineConfig(
                modelPath = model.absolutePath,
                backend = Backend.NPU(nativeLibraryDir = applicationInfo.nativeLibraryDir),
                visionBackend = null,
                audioBackend = null,
                cacheDir = cache.absolutePath,
                maxNumTokens = LiteRtNpuPolicy.MAX_WINDOW,
            )
        ).use { engine ->
            engine.initialize()
            engine.createConversation(
                ConversationConfig(
                    systemInstruction = instructions,
                    initialMessages = history,
                    automaticToolCalling = false,
                    maxOutputToken = 256
                )
            ).use { conversation ->
                conversation.sendMessage(prompt).contents.contents.filterIsInstance<Content.Text>()
                    .joinToString("") { it.text }.take(24_000)
            }
        }
    }
}

/** Deliberately buffer NPU output. An unsuccessful attempt emits nothing before CPU retries. */
internal suspend fun Context.tryPrivaNpu(
    system: String, prompt: String, history: List<ChatTurn>,
): String? {
    val result = CompletableDeferred<String?>()
    val disconnected = CompletableDeferred<Unit>()
    val worker = CompletableDeferred<Messenger>()
    val reply = Messenger(Handler(Looper.getMainLooper()) { message ->
        if (message.what == REPLY) result.complete(message.data.getString("text"))
        true
    })
    val request = Bundle().apply {
        putString("system", system.take(1600))
        putString("prompt", prompt.take(4200))
        putStringArrayList("history", ArrayList(history.takeLast(6).flatMap { listOf(it.role, it.content.take(840)) }))
    }
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            if (worker.isCompleted || disconnected.isCompleted || result.isCompleted) return
            try {
                val endpoint = Messenger(service)
                worker.complete(endpoint)
                endpoint.send(Message.obtain(null, GENERATE).apply {
                    replyTo = reply
                    data = request
                })
            } catch (_: android.os.RemoteException) {
                onServiceDisconnected(name)
            }
        }
        override fun onServiceDisconnected(name: ComponentName) {
            disconnected.complete(Unit)
            // Keep a result already queued on the same main looper.
            Handler(Looper.getMainLooper()).post { result.complete(null) }
        }
        override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)
        override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)
    }
    val bound = try {
        bindService(Intent(this, LiteRtNpuService::class.java), connection, Context.BIND_AUTO_CREATE)
    } catch (_: SecurityException) {
        false
    }
    if (!bound) return null
    return try {
        val output = withTimeoutOrNull(30_000L) { result.await() }?.takeIf(String::isNotBlank)
        currentCoroutineContext().ensureActive()
        output
    } finally {
        withContext(NonCancellable) {
            if (!disconnected.isCompleted && worker.isCompleted) {
                // Handler is independent of vendor JNI. Kill a stuck trial before CPU allocation.
                runCatching { worker.await().send(Message.obtain(null, ABORT)) }
                withTimeoutOrNull(2_000L) { disconnected.await() }
            }
            runCatching { unbindService(connection) }
        }
    }
}
