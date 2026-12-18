package com.privagpt.mobile.features.incall

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.privagpt.mobile.R
import com.privagpt.mobile.ui.theme.AppLocale
import java.io.ByteArrayInputStream

/** Foreground-only private call session. The only executable page is bundled with the APK. */
class InAppCallActivity : ComponentActivity() {
    private var callView: WebView? = null
    private var pendingAudio: PermissionRequest? = null
    private var foreground = false
    private lateinit var playerContainer: LinearLayout

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val request = pendingAudio ?: return@registerForActivityResult
        pendingAudio = null
        if (granted && mayGrant(request)) {
            runCatching { request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) }
        } else {
            runCatching { request.deny() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = if (AppLocale.isArabic(this@InAppCallActivity)) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
        }
        toolbar.addView(Button(this).apply {
            text = localizedString(R.string.voice_call_back)
            minimumHeight = dp(48)
            minimumWidth = dp(48)
            setOnClickListener { finish() }
        })
        toolbar.addView(TextView(this).apply {
            text = localizedString(R.string.voice_call_toolbar)
            minimumHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        content.addView(toolbar)
        playerContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(playerContainer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
            val padding = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(padding.left, padding.top, padding.right, padding.bottom)
            insets
        }
        setContentView(content)
        lifecycleScope.launch {
            PrivacyFirewall.enabled.collect { enabled ->
                if (enabled && callView != null) {
                    closeSession()
                    finish()
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })
    }

    override fun onStart() {
        super.onStart()
        foreground = true
        if (PrivacyFirewall.deny("in_app_call")) {
            Toast.makeText(this, AppLocale.pick("المكالمات غير متاحة أثناء العزل المحلي.", "Calls are unavailable in local-only mode.", this), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (callView == null) openFreshSession()
    }

    override fun onStop() {
        foreground = false
        closeSession()
        super.onStop()
    }

    override fun onDestroy() {
        closeSession()
        super.onDestroy()
    }

    private fun localizedString(@StringRes id: Int): String = AppLocale.localizedContext(this).getString(id)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    @SuppressLint("SetJavaScriptEnabled")
    private fun openFreshSession() {
        val localAssets = runCatching {
            val appLanguage = AppLocale.currentTag(this)
            VoiceCallPage.Asset.entries.associateWith { resource ->
                assets.open(resource.filename).use { stream ->
                    if (resource == VoiceCallPage.Asset.PAGE) {
                        VoiceCallPage.localizedPage(stream.readBytes().toString(Charsets.UTF_8), appLanguage)
                            .toByteArray(Charsets.UTF_8)
                    } else stream.readBytes()
                }
            }
        }.getOrNull()
        if (localAssets == null) {
            Toast.makeText(this, localizedString(R.string.voice_call_assets_missing), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val view = WebView(this)
        view.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = false
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.setDownloadListener { _, _, _, _, _ -> Unit }

        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

            override fun shouldInterceptRequest(web: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                if (!request.isForMainFrame && request.method == "GET" && url.scheme == "wss" &&
                    !url.host.isNullOrBlank() && url.encodedPath == "/signal" && url.userInfo == null &&
                    url.query == null && url.fragment == null
                ) return null
                val asset = VoiceCallPage.localAsset(url.toString(), request.method, request.isForMainFrame)
                val body = asset?.let(localAssets::get)
                return if (asset != null && body != null) {
                    WebResourceResponse(
                        asset.mimeType, "UTF-8", 200, "OK",
                        mapOf(
                            "Content-Security-Policy" to VoiceCallPage.CONTENT_SECURITY_POLICY,
                            "Cache-Control" to "no-store",
                            "Referrer-Policy" to "no-referrer",
                            "X-Content-Type-Options" to "nosniff",
                            "Permissions-Policy" to "microphone=(self), camera=(), geolocation=()"
                        ),
                        ByteArrayInputStream(body)
                    )
                } else {
                    WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(byteArrayOf()))
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (view === callView) closeSession(rendererGone = true)
                Toast.makeText(this@InAppCallActivity, localizedString(R.string.voice_call_renderer_error), Toast.LENGTH_LONG).show()
                finish()
                return true
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                if (!mayGrant(request) || pendingAudio != null) {
                    request.deny()
                    return
                }
                if (ContextCompat.checkSelfPermission(this@InAppCallActivity, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                } else {
                    pendingAudio = request
                    microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            override fun onPermissionRequestCanceled(request: PermissionRequest) {
                if (pendingAudio === request) pendingAudio = null
            }
        }
        callView = view
        playerContainer.addView(view, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
        ))
        view.loadUrl(VoiceCallPage.PAGE_URL)
    }

    private fun mayGrant(request: PermissionRequest): Boolean = foreground &&
        callView?.url == VoiceCallPage.PAGE_URL &&
        isLocalOrigin(request.origin) &&
        request.resources.size == 1 &&
        request.resources[0] == PermissionRequest.RESOURCE_AUDIO_CAPTURE

    private fun isLocalOrigin(uri: Uri): Boolean =
        uri.scheme == "https" && uri.host == VoiceCallPage.HOST && (uri.port == -1 || uri.port == 443) &&
            uri.userInfo == null && uri.query == null && uri.fragment == null &&
            (uri.path.isNullOrEmpty() || uri.path == "/")

    private fun closeSession(rendererGone: Boolean = false) {
        val request = pendingAudio
        pendingAudio = null
        if (request != null) runCatching { request.deny() }
        val view = callView ?: return
        callView = null
        playerContainer.removeView(view)
        if (!rendererGone) {
            // Destroying the WebView terminates its renderer document, microphone tracks and peers.
            view.stopLoading()
            view.onPause()
        }
        view.destroy()
    }
}
