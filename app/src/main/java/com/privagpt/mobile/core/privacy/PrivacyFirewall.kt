package com.privagpt.mobile.core.privacy

import android.content.Context
import android.os.FileObserver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.WeakHashMap

data class PrivacyTrace(
    val kind: String,
    val channel: String,
    val origin: String? = null,
    val knownRequestBytes: Long? = null,
    val contentType: String? = null,
    val count: Int = 1
)

/** This is an in-app transport gate, not a VPN or device-wide network switch. */
object PrivacyFirewall {
    private val lock = Any()
    private val clients = WeakHashMap<OkHttpClient, Unit>()
    private val _enabled = MutableStateFlow(false)
    val enabled = _enabled.asStateFlow()
    @Volatile private var marker: File? = null
    @Volatile private var sink: ((PrivacyTrace) -> Unit)? = null
    private var markerObserver: FileObserver? = null

    internal val platformSpeech = PlatformSpeechGate(::isBlocked)

    internal fun beginPlatformSpeech(): PlatformSpeechGate.Lease? =
        platformSpeech.begin().also { if (it == null) record(PrivacyTrace("blocked", "platform_speech")) }

    fun initialize(context: Context, record: ((PrivacyTrace) -> Unit)? = null) {
        val flag = File(context.noBackupFilesDir, "priva_local_only")
        synchronized(lock) {
            marker = flag
            sink = record
            markerObserver?.stopWatching()
            markerObserver = object : FileObserver(
                context.noBackupFilesDir,
                FileObserver.CREATE or FileObserver.DELETE or FileObserver.MOVED_TO or FileObserver.MOVED_FROM
            ) {
                override fun onEvent(event: Int, path: String?) {
                    if (path == flag.name) {
                        if ((event and (FileObserver.CREATE or FileObserver.MOVED_TO)) != 0) {
                            platformSpeech.invalidate()
                        }
                        synchronized(lock) { refreshLocked() }
                    }
                }
            }.also { it.startWatching() }
            refreshLocked()
        }
    }

    // Read on every transport entry, including when Android launches the :core process.
    fun isBlocked(): Boolean = marker?.let { runCatching { it.exists() }.getOrDefault(true) } ?: true

    fun setEnabled(value: Boolean): Boolean = platformSpeech.policyChange {
        synchronized(lock) {
            val flag = marker ?: return@synchronized false
            val configured = runCatching {
                if (value) flag.createNewFile() || flag.isFile
                else !flag.exists() || flag.delete()
            }.getOrDefault(false)
            if (configured) refreshLocked(forceCancel = value)
            configured
        }
    }

    private fun refreshLocked(forceCancel: Boolean = false) {
        val blocked = isBlocked()
        if (blocked && (forceCancel || !_enabled.value)) {
            clients.keys.toList().forEach { it.dispatcher.cancelAll() }
        }
        _enabled.value = blocked
    }

    fun buildClient(
        channel: String,
        builder: OkHttpClient.Builder,
        auditEachNetworkExchange: Boolean = false
    ): OkHttpClient {
        // The application gate always blocks before DNS. For redirecting downloads,
        // log actual HTTP exchanges instead of the enclosing call once.
        builder.addInterceptor(PrivacyTransportInterceptor(channel, ::isBlocked, ::record,
            recordAllowed = !auditEachNetworkExchange))
        if (auditEachNetworkExchange) {
            builder.addNetworkInterceptor(PrivacyTransportInterceptor(channel, ::isBlocked, ::record))
        }
        return builder.build().also { client -> synchronized(lock) { clients[client] = Unit } }
    }

    fun local(channel: String) = record(PrivacyTrace("local", channel))
    fun guard(channel: String, count: Int) { if (count > 0) record(PrivacyTrace("guard", channel, count = count)) }
    fun deny(channel: String): Boolean {
        if (!isBlocked()) return false
        record(PrivacyTrace("blocked", channel))
        return true
    }

    private fun record(event: PrivacyTrace) {
        // Audit cannot prevent, expose or change the contents of a request.
        runCatching { sink?.invoke(event) }
    }
}

/** A local policy verdict, not a temporary connectivity failure. It contains no request data. */
internal class PrivacyTransportBlockedException : IOException(MESSAGE) {
    companion object {
        const val MESSAGE = "Local-only mode blocked this request."
    }
}

internal class PrivacyTransportInterceptor(
    private val channel: String,
    private val blocked: () -> Boolean,
    private val record: (PrivacyTrace) -> Unit,
    private val recordAllowed: Boolean = true,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val originHost = if (url.host.contains(':')) "[${url.host}]" else url.host
        val defaultPort = (url.scheme == "https" && url.port == 443) ||
            (url.scheme == "http" && url.port == 80)
        val origin = "${url.scheme}://$originHost" + if (defaultPort) "" else ":${url.port}"
        if (blocked()) {
            record(PrivacyTrace("blocked", channel, origin))
            throw PrivacyTransportBlockedException()
        }
        if (!recordAllowed) return chain.proceed(request)
        val media = request.body?.contentType()
        val kind = when {
            channel == "web_search" -> "web_search"
            channel == "model_download" -> "model_file"
            media?.type == "image" -> "image"
            media?.type == "audio" -> "audio"
            media?.type == "multipart" -> "multipart"
            request.body != null -> "body"
            else -> "no_body"
        }
        val bytes = runCatching { request.body?.contentLength()?.takeIf { it >= 0 } }.getOrNull()
        // Never inspect request or response bodies, user headers, query strings, or URL paths.
        record(PrivacyTrace("transport_attempt", channel, origin, bytes, kind))
        return chain.proceed(request)
    }
}
