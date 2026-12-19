package com.privagpt.mobile.features.screentranslate

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.overlay.MeasuredOverlayPosition
import com.privagpt.mobile.core.overlay.OverlayPositionClamping
import android.app.AppOpsManager
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.R
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.ai.provider.ProviderErrorClassifier
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.LanguageCatalog
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.features.photostudio.BitmapStudioProcessor
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.service.overlay.OverlayComposeLifecycleOwner
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

internal fun normalizeScreenTranslateBaseUrl(rawUrl: String): String {
    val origin = EndpointOriginPolicy.normalizeOrigin(rawUrl)
    if (origin.isBlank()) return ""
    val trimmed = rawUrl.trim()
    val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
    val uri = runCatching { URI(withScheme) }.getOrNull() ?: return ""
    val path = uri.rawPath?.trimEnd('/').orEmpty()
    val query = uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
    return "$origin$path$query"
}

internal data class PendingUnverifiedImageApproval(
    val captureId: Long,
    val cloudBaseUrl: String,
    val visionModel: String,
    val settingsRevision: Long = 0L
)

internal data class ConsumedScreenTranslateConsent(
    val captureId: Long,
    val pinnedBaseUrl: String,
    val pinnedVisionModel: String,
    val hasExplicitUnverifiedApproval: Boolean
)

internal enum class ConsentLaunchResult {
    LAUNCHED,
    APPROVAL_MISMATCH,
    CONSENT_LAUNCH_FAILED
}

internal enum class ScreenTranslateCaptureOutcome {
    SKIPPED_BUSY,
    CONSENT_INVALID,
    ABORTED_PRE_CAPTURE,
    PROJECTION_INIT_FAILED,
    CAPTURE_FAILED,
    ABORTED_POST_CAPTURE_TOCTOU,
    UPLOADED
}

internal fun isScreenTranslateApprovalValid(
    approval: PendingUnverifiedImageApproval?,
    currentCaptureId: Long,
    cloudBaseUrl: String,
    visionModel: String,
    currentSettingsRevision: Long = 0L
): Boolean {
    if (approval == null) return false
    if (currentCaptureId <= 0L || approval.captureId != currentCaptureId) return false
    if (approval.settingsRevision < 0L ||
        currentSettingsRevision < 0L ||
        approval.settingsRevision != currentSettingsRevision
    ) {
        return false
    }
    val approvedBaseUrl = normalizeScreenTranslateBaseUrl(approval.cloudBaseUrl)
    val currentBaseUrl = normalizeScreenTranslateBaseUrl(cloudBaseUrl)
    if (approvedBaseUrl.isBlank() || approvedBaseUrl != currentBaseUrl) return false
    val approvedModel = approval.visionModel.trim()
    val currentModel = visionModel.trim()
    if (approvedModel.isBlank() || currentModel.isBlank()) return false
    return approvedModel == currentModel
}

internal class ScreenTranslateApprovalStore {
    private data class PendingConsentBinding(
        val captureId: Long,
        val cloudBaseUrl: String,
        val visionModel: String,
        val settingsRevision: Long,
        val hasExplicitUnverifiedApproval: Boolean
    )

    private val lock = Any()
    private var captureSequence = 0L
    private var unverifiedApproval: PendingUnverifiedImageApproval? = null
    private var pendingConsent: PendingConsentBinding? = null

    fun startNewCapture(): Long = synchronized(lock) {
        unverifiedApproval = null
        pendingConsent = null
        ++captureSequence
    }

    fun recordUnverifiedApproval(approval: PendingUnverifiedImageApproval) = synchronized(lock) {
        pendingConsent = null
        unverifiedApproval = if (
            approval.captureId > 0L &&
            approval.settingsRevision >= 0L &&
            normalizeScreenTranslateBaseUrl(approval.cloudBaseUrl).isNotBlank() &&
            approval.visionModel.trim().isNotBlank()
        ) {
            approval
        } else {
            null
        }
    }

    fun hasRecordedApproval(): Boolean = synchronized(lock) { unverifiedApproval != null }

    fun hasPendingConsent(): Boolean = synchronized(lock) { pendingConsent != null }

    fun isRecordedApprovalValid(
        captureId: Long,
        currentBaseUrl: String,
        currentVisionModel: String,
        currentSettingsRevision: Long = 0L
    ): Boolean = synchronized(lock) {
        isScreenTranslateApprovalValid(
            approval = unverifiedApproval,
            currentCaptureId = captureId,
            cloudBaseUrl = currentBaseUrl,
            visionModel = currentVisionModel,
            currentSettingsRevision = currentSettingsRevision
        )
    }

    fun prepareForConsentLaunch(
        captureId: Long,
        currentBaseUrl: String,
        currentVisionModel: String,
        requireExistingApproval: Boolean,
        currentSettingsRevision: Long = 0L
    ): Boolean = synchronized(lock) {
        if (captureId <= 0L || currentSettingsRevision < 0L) {
            unverifiedApproval = null
            pendingConsent = null
            return false
        }
        val normalizedBase = normalizeScreenTranslateBaseUrl(currentBaseUrl)
        val cleanModel = currentVisionModel.trim()
        if (normalizedBase.isBlank() || cleanModel.isBlank()) {
            unverifiedApproval = null
            pendingConsent = null
            return false
        }
        val recorded = unverifiedApproval
        val hasExplicitUnverified = if (recorded != null || requireExistingApproval) {
            if (!isScreenTranslateApprovalValid(
                    approval = recorded,
                    currentCaptureId = captureId,
                    cloudBaseUrl = currentBaseUrl,
                    visionModel = currentVisionModel,
                    currentSettingsRevision = currentSettingsRevision
                )
            ) {
                unverifiedApproval = null
                pendingConsent = null
                return false
            }
            true
        } else {
            false
        }
        pendingConsent = PendingConsentBinding(
            captureId = captureId,
            cloudBaseUrl = if (hasExplicitUnverified) recorded!!.cloudBaseUrl else currentBaseUrl,
            visionModel = if (hasExplicitUnverified) recorded!!.visionModel else cleanModel,
            settingsRevision = currentSettingsRevision,
            hasExplicitUnverifiedApproval = hasExplicitUnverified
        )
        true
    }

    /**
     * Single-use consumption: clears both the pending consent binding and any unverified-screen
     * approval regardless of outcome so neither can be replayed or survive a settings change
     * (including A -> B -> A oscillation tracked via monotonic settingsRevision).
     */
    fun consumeConsentForCapture(
        returnedCaptureId: Long,
        currentBaseUrl: String,
        currentVisionModel: String,
        currentSettingsRevision: Long = 0L
    ): ConsumedScreenTranslateConsent? = synchronized(lock) {
        val consent = pendingConsent
        val approval = unverifiedApproval
        pendingConsent = null
        unverifiedApproval = null
        if (consent == null || returnedCaptureId <= 0L || consent.captureId != returnedCaptureId) {
            return null
        }
        if (consent.settingsRevision < 0L ||
            currentSettingsRevision < 0L ||
            consent.settingsRevision != currentSettingsRevision
        ) {
            return null
        }
        val consentBase = normalizeScreenTranslateBaseUrl(consent.cloudBaseUrl)
        val currentBase = normalizeScreenTranslateBaseUrl(currentBaseUrl)
        if (consentBase.isBlank() || consentBase != currentBase) return null
        val consentModel = consent.visionModel.trim()
        val currentModel = currentVisionModel.trim()
        if (consentModel.isBlank() || consentModel != currentModel) return null
        if (consent.hasExplicitUnverifiedApproval &&
            !isScreenTranslateApprovalValid(
                approval = approval,
                currentCaptureId = returnedCaptureId,
                cloudBaseUrl = currentBaseUrl,
                visionModel = currentVisionModel,
                currentSettingsRevision = currentSettingsRevision
            )
        ) {
            return null
        }
        ConsumedScreenTranslateConsent(
            captureId = returnedCaptureId,
            pinnedBaseUrl = consent.cloudBaseUrl,
            pinnedVisionModel = consentModel,
            hasExplicitUnverifiedApproval = consent.hasExplicitUnverifiedApproval
        )
    }

    fun onSettingsRevisionChanged(newRevision: Long): Boolean = synchronized(lock) {
        val approvalStale = unverifiedApproval?.let { it.settingsRevision != newRevision } == true
        val consentStale = pendingConsent?.let { it.settingsRevision != newRevision } == true
        if (approvalStale || consentStale) {
            unverifiedApproval = null
            pendingConsent = null
            true
        } else {
            false
        }
    }

    fun invalidateIfMatching(captureId: Long) = synchronized(lock) {
        if (pendingConsent?.captureId == captureId) pendingConsent = null
        if (unverifiedApproval?.captureId == captureId) unverifiedApproval = null
    }

    fun invalidateAll() = synchronized(lock) {
        unverifiedApproval = null
        pendingConsent = null
    }
}

internal fun launchConsentWithApprovalGuard(
    store: ScreenTranslateApprovalStore,
    captureId: Long,
    currentBaseUrl: String,
    currentVisionModel: String,
    requireExistingApproval: Boolean,
    launchConsentActivity: (Long) -> Unit,
    currentSettingsRevision: Long = 0L
): ConsentLaunchResult {
    val prepared = store.prepareForConsentLaunch(
        captureId = captureId,
        currentBaseUrl = currentBaseUrl,
        currentVisionModel = currentVisionModel,
        requireExistingApproval = requireExistingApproval,
        currentSettingsRevision = currentSettingsRevision
    )
    if (!prepared) {
        store.invalidateAll()
        return ConsentLaunchResult.APPROVAL_MISMATCH
    }
    val launched = runCatching { launchConsentActivity(captureId) }.isSuccess
    if (!launched) {
        store.invalidateAll()
        return ConsentLaunchResult.CONSENT_LAUNCH_FAILED
    }
    return ConsentLaunchResult.LAUNCHED
}

internal fun shouldAbortPostCaptureUpload(
    localOnlyBlocked: Boolean,
    preSnap: ScreenSnapshot?,
    postSnap: ScreenSnapshot?,
    hasExplicitUnverifiedApprovalForCapture: Boolean = false
): Boolean {
    if (localOnlyBlocked) return true
    if (preSnap != null && postSnap == null) return true
    if (postSnap != null) {
        if (postSnap.blockedApp || postSnap.redactedCount > 0) return true
        val postPkg = postSnap.pkg.trim()
        if (postPkg.isBlank() || postPkg.equals("unknown", ignoreCase = true)) return true
        if (preSnap != null) {
            val prePkg = preSnap.pkg.trim()
            if (prePkg.isBlank() || prePkg.equals("unknown", ignoreCase = true) || prePkg != postPkg) {
                return true
            }
        }
        return false
    }
    // Both preSnap and postSnap are null: allow only with explicit unverified-screen approval
    // bound to this exact captureId and settingsRevision.
    return !hasExplicitUnverifiedApprovalForCapture
}

internal suspend fun runScreenTranslateCaptureGuarded(
    tryAcquireWork: () -> Boolean,
    releaseWork: suspend () -> Unit,
    validateAndConsumeConsent: () -> Boolean,
    capturePreSnapshot: suspend () -> ScreenSnapshot?,
    canProceedPreCapture: suspend (ScreenSnapshot?) -> Boolean,
    initProjection: suspend () -> Boolean,
    captureFrameFile: suspend () -> File?,
    capturePostSnapshot: suspend () -> ScreenSnapshot?,
    shouldAbortPostCapture: (preSnap: ScreenSnapshot?, postSnap: ScreenSnapshot?) -> Boolean,
    upload: suspend (File) -> Unit,
    cleanupProjection: suspend () -> Unit,
    onBusy: suspend () -> Unit = {},
    onConsentInvalid: suspend () -> Unit = {},
    onProjectionInitFailed: suspend () -> Unit = {},
    onCaptureFailed: suspend () -> Unit = {},
    onPostCaptureAborted: suspend () -> Unit = {}
): ScreenTranslateCaptureOutcome {
    if (!tryAcquireWork()) {
        onBusy()
        return ScreenTranslateCaptureOutcome.SKIPPED_BUSY
    }
    var capturedFile: File? = null
    return try {
        if (!validateAndConsumeConsent()) {
            onConsentInvalid()
            return ScreenTranslateCaptureOutcome.CONSENT_INVALID
        }
        val preSnap = capturePreSnapshot()
        if (!canProceedPreCapture(preSnap)) {
            return ScreenTranslateCaptureOutcome.ABORTED_PRE_CAPTURE
        }
        if (!initProjection()) {
            onProjectionInitFailed()
            return ScreenTranslateCaptureOutcome.PROJECTION_INIT_FAILED
        }
        val file = captureFrameFile()
        if (file == null) {
            onCaptureFailed()
            return ScreenTranslateCaptureOutcome.CAPTURE_FAILED
        }
        capturedFile = file
        val postSnap = capturePostSnapshot()
        if (shouldAbortPostCapture(preSnap, postSnap)) {
            file.delete()
            capturedFile = null
            onPostCaptureAborted()
            return ScreenTranslateCaptureOutcome.ABORTED_POST_CAPTURE_TOCTOU
        }
        upload(file)
        ScreenTranslateCaptureOutcome.UPLOADED
    } finally {
        capturedFile?.delete()
        withContext(NonCancellable) {
            cleanupProjection()
            releaseWork()
        }
    }
}

internal fun canUploadScreenTranslateImage(
    a11yConnected: Boolean,
    snap: ScreenSnapshot?,
    userConfirmedUnverifiedScreen: Boolean
): Boolean {
    if (snap != null && (snap.blockedApp || snap.redactedCount > 0)) return false
    if (!a11yConnected || snap == null) return userConfirmedUnverifiedScreen
    return true
}

/**
 * Draggable translation overlay. Dictionary and configured model use identical fresh text
 * capture; screenshot-to-cloud OCR is a separately labeled, user-initiated path.
 */
class ScreenTranslateOverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var translateJob: Job? = null
    private var configRevisionObserverJob: Job? = null

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var measuredPosition: MeasuredOverlayPosition? = null
    private val overlayPermissionListener = AppOpsManager.OnOpChangedListener { _, changedPackage ->
        if (changedPackage == packageName) android.os.Handler(mainLooper).post {
            if (!Settings.canDrawOverlays(this)) stopSelf()
        }
    }
    private var lifecycleOwner: OverlayComposeLifecycleOwner? = null
    private val positionPrefs by lazy { getSharedPreferences("screen_translate_overlay_position", MODE_PRIVATE) }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureWidth: Int = 720
    private var captureHeight: Int = 1280

    private var expanded by mutableStateOf(false)
    private var isWorking by mutableStateOf(false)
    private val workInProgress = AtomicBoolean(false)
    private val approvalStore = ScreenTranslateApprovalStore()
    private var targetLang by mutableStateOf("Arabic")
    private var sourceLang by mutableStateOf<String?>(null)
    private var pendingText by mutableStateOf<ReviewedTranslation?>(null)
    private var pendingUnverifiedImage by mutableStateOf<UnverifiedImageDisclosure?>(null)
    private var needsModelSetup by mutableStateOf(false)
    private data class ReviewedTranslation(
        val mode: CaptureMode, val snapshot: ScreenTranslationResult,
        val source: String?, val cloudBase: String
    )
    private data class UnverifiedImageDisclosure(
        val captureId: Long,
        val cloudBase: String,
        val visionModel: String,
        val settingsRevision: Long
    )
    private var statusHint by mutableStateOf("اختار نوع الترجمة")
    private var result by mutableStateOf<ScreenTranslationResult?>(null)

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            cleanupProjection()
            statusHint = "انتهت جلسة مشاركة الشاشة"
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureConfigRevisionObserver()
    }

    private fun ensureConfigRevisionObserver() {
        if (configRevisionObserverJob != null) return
        val keyStore = (application as PrivaGptApplication).container.keyStore
        configRevisionObserverJob = serviceScope.launch {
            var lastObservedRevision = keyStore.cloudConfigRevision
            keyStore.cloudConfigRevisionFlow.collect { rev ->
                if (rev != lastObservedRevision) {
                    lastObservedRevision = rev
                    approvalStore.onSettingsRevisionChanged(rev)
                    approvalStore.invalidateAll()
                    withContext(Dispatchers.Main) {
                        if (pendingUnverifiedImage != null) {
                            pendingUnverifiedImage = null
                            statusHint = "تغيّرت إعدادات المزوّد أو النموذج؛ أعد المحاولة للتأكيد"
                        }
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        @Suppress("DEPRECATION")
        val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_DATA_INTENT)
        }
        val hasProjection = resultCode == Activity.RESULT_OK && dataIntent != null

        ensureChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val fgType = if (hasProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            startForeground(NOTIF_ID, notification, fgType)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        if (intent.action == ACTION_CONSENT_DECLINED) {
            approvalStore.invalidateAll()
            pendingUnverifiedImage = null
            cleanupProjection()
            statusHint = "تم إلغاء إذن التقاط الشاشة"
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            approvalStore.invalidateAll()
            Toast.makeText(this, "Enable 'Display over other apps' first.", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        val ks = (application as PrivaGptApplication).container.keyStore
        if (ks.targetSubtitleLanguage.isNotBlank()) {
            targetLang = ks.targetSubtitleLanguage
        }

        if (overlayView == null && runCatching { attachOverlay() }.isFailure) {
            approvalStore.invalidateAll()
            cleanupProjection()
            stopSelf()
            return START_NOT_STICKY
        }

        val returnedCaptureId = intent.getLongExtra(EXTRA_CAPTURE_ID, NO_CAPTURE_ID)
        if (resultCode == Activity.RESULT_OK && dataIntent != null) {
            startProjectionCapture(returnedCaptureId, resultCode, dataIntent)
        }

        getSystemService(AppOpsManager::class.java)?.let { appOps ->
            runCatching {
                appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, overlayPermissionListener)
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            approvalStore.invalidateAll()
            stopSelf()
            return START_NOT_STICKY
        }
        _isRunning.value = true
        return START_NOT_STICKY
    }

    @SuppressLint("WrongConstant")
    private fun initMediaProjection(resultCode: Int, dataIntent: Intent): Boolean {
        cleanupProjection()
        val dm = resources.displayMetrics
        val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager?.maximumWindowMetrics?.bounds
        } else null
        val screenWidth = bounds?.width() ?: dm.widthPixels
        val screenHeight = bounds?.height() ?: dm.heightPixels
        val scale = minOf(1f, 1440f / maxOf(screenWidth, screenHeight).coerceAtLeast(1))
        captureWidth = (screenWidth * scale).roundToInt().coerceAtLeast(1)
        captureHeight = (screenHeight * scale).roundToInt().coerceAtLeast(1)

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = mpm.getMediaProjection(resultCode, dataIntent) ?: return false
        // Android 14–17 strictly requires registering callback BEFORE creating VirtualDisplay.
        projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
        mediaProjection = projection
        val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        val vd = projection.createVirtualDisplay(
            "PrivaScreenTranslate",
            captureWidth,
            captureHeight,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            Handler(Looper.getMainLooper())
        )
        virtualDisplay = vd
        return true
    }

    private fun startProjectionCapture(returnedCaptureId: Long, resultCode: Int, dataIntent: Intent) {
        val container = (application as PrivaGptApplication).container
        val language = targetLang

        serviceScope.launch {
            val currentJob = coroutineContext[Job]
            var consumedConsent: ConsumedScreenTranslateConsent? = null
            var a11yConnected = false
            var profile = container.refreshHardwareProfile()
            try {
                runScreenTranslateCaptureGuarded(
                    tryAcquireWork = {
                        val acquired = workInProgress.compareAndSet(false, true)
                        if (acquired) {
                            translateJob = currentJob
                        }
                        acquired
                    },
                    releaseWork = {
                        workInProgress.set(false)
                        withContext(Dispatchers.Main.immediate) {
                            overlayView?.alpha = 1f
                            isWorking = false
                        }
                    },
                    onBusy = {
                        approvalStore.invalidateIfMatching(returnedCaptureId)
                    },
                    validateAndConsumeConsent = {
                        val currentBaseUrl = container.keyStore.apiBaseUrl
                        val currentVisionModel = container.keyStore.cloudModelForRole(ModelRole.VISION, currentBaseUrl)
                            .ifBlank { container.keyStore.apiModel.trim() }
                        val currentSettingsRevision = container.keyStore.cloudConfigRevision
                        val consumed = approvalStore.consumeConsentForCapture(
                            returnedCaptureId = returnedCaptureId,
                            currentBaseUrl = currentBaseUrl,
                            currentVisionModel = currentVisionModel,
                            currentSettingsRevision = currentSettingsRevision
                        )
                        consumedConsent = consumed
                        consumed != null
                    },
                    onConsentInvalid = {
                        withContext(Dispatchers.Main) {
                            pendingUnverifiedImage = null
                            statusHint = "انتهت صلاحية الموافقة أو تغيّرت إعدادات المزوّد؛ أعد المحاولة"
                        }
                    },
                    capturePreSnapshot = {
                        withContext(Dispatchers.Main) {
                            expanded = true
                            isWorking = true
                            result = null
                            pendingText = null
                            pendingUnverifiedImage = null
                            needsModelSetup = false
                            statusHint = "جارٍ التقاط المحتوى…"
                        }
                        val a11y = PrivaAccessibilityService.instance.value
                        a11yConnected = a11y != null
                        a11y?.captureSnapshot(
                            redactSensitive = true,
                            customBlockedPackages = container.keyStore.customBlockedPackages,
                            excludeOwnApp = true
                        )
                    },
                    canProceedPreCapture = { preSnap ->
                        if (PrivacyFirewall.isBlocked()) {
                            withContext(Dispatchers.Main) {
                                statusHint = "الوضع المحلي فقط يمنع إرسال صورة الشاشة للسحابة"
                            }
                            return@runScreenTranslateCaptureGuarded false
                        }
                        if (preSnap != null && (preSnap.blockedApp || preSnap.redactedCount > 0)) {
                            withContext(Dispatchers.Main) { statusHint = "هذا المحتوى محمي ولن يُرسل" }
                            return@runScreenTranslateCaptureGuarded false
                        }
                        val hasExplicitUnverified = consumedConsent?.hasExplicitUnverifiedApproval == true
                        if (!canUploadScreenTranslateImage(a11yConnected, preSnap, hasExplicitUnverified)) {
                            val nextId = approvalStore.startNewCapture()
                            val latestBaseUrl = container.keyStore.apiBaseUrl
                            val latestVisionModel = container.keyStore.cloudModelForRole(ModelRole.VISION, latestBaseUrl)
                                .ifBlank { container.keyStore.apiModel.trim() }
                            val latestRevision = container.keyStore.cloudConfigRevision
                            withContext(Dispatchers.Main) {
                                pendingUnverifiedImage = UnverifiedImageDisclosure(
                                    captureId = nextId,
                                    cloudBase = latestBaseUrl,
                                    visionModel = latestVisionModel.ifBlank { "—" },
                                    settingsRevision = latestRevision
                                )
                                statusHint = "خدمة إمكانية الوصول غير مفعّلة للتحقق من الشاشة"
                            }
                            return@runScreenTranslateCaptureGuarded false
                        }
                        profile = container.refreshHardwareProfile()
                        if (!container.orchestrator.supportsRoleVision(profile)) {
                            withContext(Dispatchers.Main) { statusHint = "اضبط نموذج رؤية سحابي متوافق الأول" }
                            return@runScreenTranslateCaptureGuarded false
                        }
                        true
                    },
                    initProjection = {
                        withContext(Dispatchers.Main) {
                            initMediaProjection(resultCode, dataIntent)
                        }
                    },
                    onProjectionInitFailed = {
                        withContext(Dispatchers.Main) {
                            statusHint = "تعذّر بدء مشاركة الشاشة؛ حاول مجددًا"
                        }
                    },
                    captureFrameFile = {
                        val reader = imageReader ?: return@runScreenTranslateCaptureGuarded null
                        // Drop queued consent/overlay frames before waiting for a clean current frame.
                        withContext(Dispatchers.Main) { overlayView?.alpha = 0f }
                        try {
                            runCatching { reader.acquireLatestImage()?.close() }
                            delay(320L)
                            withTimeoutOrNull(1_200L) {
                                var captured = captureProjectionJpeg(reader)
                                while (captured == null) {
                                    delay(40L)
                                    captured = captureProjectionJpeg(reader)
                                }
                                captured
                            }
                        } finally {
                            withContext(Dispatchers.Main.immediate + NonCancellable) {
                                overlayView?.alpha = 1f
                            }
                        }
                    },
                    onCaptureFailed = {
                        withContext(Dispatchers.Main) {
                            statusHint = "لم تُلتقط صورة للشاشة؛ حاول مجددًا"
                        }
                    },
                    capturePostSnapshot = {
                        PrivaAccessibilityService.instance.value?.captureSnapshot(
                            redactSensitive = true,
                            customBlockedPackages = container.keyStore.customBlockedPackages,
                            excludeOwnApp = true
                        )
                    },
                    shouldAbortPostCapture = { preSnap, postSnap ->
                        shouldAbortPostCaptureUpload(
                            localOnlyBlocked = PrivacyFirewall.isBlocked(),
                            preSnap = preSnap,
                            postSnap = postSnap,
                            hasExplicitUnverifiedApprovalForCapture = consumedConsent?.hasExplicitUnverifiedApproval == true
                        )
                    },
                    onPostCaptureAborted = {
                        withContext(Dispatchers.Main) {
                            statusHint = "تغيّرت الشاشة إلى محتوى محمي؛ تم حذف الصورة وإلغاء الإرسال"
                        }
                    },
                    upload = { file ->
                        val pinned = consumedConsent ?: throw IllegalStateException("Consent missing")
                        withContext(Dispatchers.Main) { statusHint = "جارٍ قراءة الصورة بالمزوّد السحابي…" }
                        val raw = collectTranslation(
                            container.orchestrator.runPrompt(
                                userPrompt = ScreenTranslatorEngine.buildVisionTranslatePrompt(language),
                                profile = profile,
                                includeRag = false,
                                includeTools = false,
                                screenshotFile = file,
                                modeOverride = PreferredAiMode.CLOUD_OPENAI,
                                modelRole = ModelRole.VISION,
                                expectedCloudBaseUrl = pinned.pinnedBaseUrl,
                                expectedCloudModel = pinned.pinnedVisionModel
                            )
                        )
                        val lines = raw.lineSequence().filter { it.contains("=>") }.joinToString("\n")
                        val translated = ScreenTranslatorEngine.parseVisionTranslationLines(lines, language)
                        withContext(Dispatchers.Main) {
                            result = translated.takeIf { it.blocks.isNotEmpty() }
                            statusHint = if (result == null) "الصورة مفيهاش نص مقروء في النتيجة" else "تمت قراءة وترجمة الصورة"
                        }
                    },
                    cleanupProjection = {
                        withContext(Dispatchers.Main.immediate) {
                            cleanupProjection()
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    statusHint = e.message?.take(100) ?: "تعذر إكمال الترجمة"
                }
            }
        }
    }

    private enum class CaptureMode { DICTIONARY, LOCAL_TEXT, CLOUD_TEXT, GOOGLE, CLOUD_IMAGE }

    private fun triggerCaptureAndTranslate(
        mode: CaptureMode,
        requestedCaptureId: Long? = null,
        requireRecordedApproval: Boolean = false
    ) {
        if (!workInProgress.compareAndSet(false, true)) {
            if (requestedCaptureId != null) approvalStore.invalidateIfMatching(requestedCaptureId)
            return
        }
        val container = (application as PrivaGptApplication).container
        val language = targetLang
        val cloudBaseUrl = container.keyStore.apiBaseUrl
        val resolvedVisionModel = container.keyStore.cloudModelForRole(ModelRole.VISION, cloudBaseUrl)
            .ifBlank { container.keyStore.apiModel.trim() }
        val settingsRevision = container.keyStore.cloudConfigRevision
        expanded = true
        isWorking = true
        result = null
        pendingText = null
        pendingUnverifiedImage = null
        needsModelSetup = false
        val source = sourceLang
        statusHint = "جارٍ التقاط المحتوى…"

        translateJob = serviceScope.launch {
            try {
                if (mode == CaptureMode.CLOUD_IMAGE) {
                    val activeCaptureId = requestedCaptureId ?: approvalStore.startNewCapture()
                    if (PrivacyFirewall.isBlocked()) {
                        approvalStore.invalidateAll()
                        withContext(Dispatchers.Main) {
                            statusHint = "الوضع المحلي فقط يمنع إرسال صورة الشاشة للسحابة"
                        }
                        return@launch
                    }
                    if (requireRecordedApproval &&
                        !approvalStore.isRecordedApprovalValid(
                            captureId = activeCaptureId,
                            currentBaseUrl = cloudBaseUrl,
                            currentVisionModel = resolvedVisionModel,
                            currentSettingsRevision = settingsRevision
                        )
                    ) {
                        approvalStore.invalidateAll()
                        withContext(Dispatchers.Main) {
                            statusHint = "تغيّرت إعدادات المزوّد أو النموذج؛ أعد المحاولة للتأكيد"
                        }
                        return@launch
                    }
                    val a11y = PrivaAccessibilityService.instance.value
                    val snap = a11y?.captureSnapshot(
                        redactSensitive = true,
                        customBlockedPackages = container.keyStore.customBlockedPackages,
                        excludeOwnApp = true
                    )
                    if (snap != null && (snap.blockedApp || snap.redactedCount > 0)) {
                        approvalStore.invalidateAll()
                        withContext(Dispatchers.Main) { statusHint = "هذا المحتوى محمي ولن يُرسل" }
                        return@launch
                    }
                    val validApproval = approvalStore.isRecordedApprovalValid(
                        captureId = activeCaptureId,
                        currentBaseUrl = cloudBaseUrl,
                        currentVisionModel = resolvedVisionModel,
                        currentSettingsRevision = settingsRevision
                    )
                    if (!canUploadScreenTranslateImage(a11y != null, snap, validApproval)) {
                        approvalStore.invalidateAll()
                        withContext(Dispatchers.Main) {
                            pendingUnverifiedImage = UnverifiedImageDisclosure(
                                captureId = activeCaptureId,
                                cloudBase = cloudBaseUrl,
                                visionModel = resolvedVisionModel.ifBlank { "—" },
                                settingsRevision = settingsRevision
                            )
                            statusHint = "خدمة إمكانية الوصول غير مفعّلة للتحقق من الشاشة"
                        }
                        return@launch
                    }
                    val profile = container.refreshHardwareProfile()
                    if (!container.orchestrator.supportsRoleVision(profile)) {
                        approvalStore.invalidateAll()
                        withContext(Dispatchers.Main) { statusHint = "اضبط نموذج رؤية سحابي متوافق الأول" }
                        return@launch
                    }
                    val launchBaseUrl = container.keyStore.apiBaseUrl
                    val launchVisionModel = container.keyStore.cloudModelForRole(ModelRole.VISION, launchBaseUrl)
                        .ifBlank { container.keyStore.apiModel.trim() }
                    val launchSettingsRevision = container.keyStore.cloudConfigRevision
                    val launchResult = withContext(Dispatchers.Main) {
                        launchConsentWithApprovalGuard(
                            store = approvalStore,
                            captureId = activeCaptureId,
                            currentBaseUrl = launchBaseUrl,
                            currentVisionModel = launchVisionModel,
                            requireExistingApproval = requireRecordedApproval,
                            currentSettingsRevision = launchSettingsRevision,
                            launchConsentActivity = { id ->
                                ScreenTranslateConsentActivity.launch(this@ScreenTranslateOverlayService, id)
                            }
                        )
                    }
                    withContext(Dispatchers.Main) {
                        statusHint = when (launchResult) {
                            ConsentLaunchResult.LAUNCHED ->
                                "اختر مشاركة الشاشة كاملةً للترجمة باستخدام صورة الشاشة"
                            ConsentLaunchResult.APPROVAL_MISMATCH ->
                                "تغيّرت إعدادات المزوّد أو النموذج؛ أعد المحاولة للتأكيد"
                            ConsentLaunchResult.CONSENT_LAUNCH_FAILED ->
                                "تعذّر فتح نافذة إذن التقاط الشاشة؛ حاول مجددًا"
                        }
                    }
                    return@launch
                }

                val live = PrivaAccessibilityService.instance.value?.captureSnapshot(
                    redactSensitive = true,
                    customBlockedPackages = container.keyStore.customBlockedPackages,
                    excludeOwnApp = true
                )
                val snapshot = live?.takeIf { it.blockedApp || (it.nodes.isNotEmpty() && it.pkg != packageName && it.pkg != "unknown") }
                    ?: if (container.shizukuExecutor.state.value.userServiceBound) {
                        container.shizukuExecutor.captureFreshUiSnapshot(
                            redactSensitive = true,
                            customBlockedPackages = container.keyStore.customBlockedPackages
                        )?.takeIf { it.blockedApp || (it.nodes.isNotEmpty() && it.pkg != packageName && it.pkg != "unknown") }
                    } else null

                if (snapshot == null || snapshot.blockedApp) {
                    withContext(Dispatchers.Main) {
                        statusHint = if (snapshot?.blockedApp == true) "هذا المحتوى محمي"
                            else "لا يتوفر نص مقروء في الشاشة؛ استخدم تطبيقًا آخر أو خيار الصورة"
                    }
                    return@launch
                }

                val bounded = screenTextForTranslation(snapshot.nodes.mapNotNull { n ->
                    n.text?.takeUnless { n.editable || n.isPassword }
                })
                val instantBase = ScreenTranslatorEngine.translateSnapshotInstant(snapshot.copy(
                    nodes = bounded.mapNotNull { t ->
                        snapshot.nodes.firstOrNull { n -> !n.editable && !n.isPassword && n.text?.trim() == t }?.copy(text = t)
                    }
                ), language)
                val instant = instantBase.copy(blocks = bounded.mapIndexed { i, t ->
                    instantBase.blocks.firstOrNull { it.original == t }?.copy(index = i + 1)
                        ?: TranslatedScreenBlock(i + 1, t, ScreenTranslatorEngine.translateSingleTextInstant(t, language))
                })
                withContext(Dispatchers.Main) {
                    if (bounded.isEmpty()) {
                        statusHint = "لا يوجد نص قابل للترجمة"
                    } else if (mode == CaptureMode.LOCAL_TEXT &&
                        container.keyStore.localModelForRole(ModelRole.TRANSLATION).isBlank() &&
                        container.keyStore.selectedLocalModelPath.isBlank()) {
                        needsModelSetup = true
                        statusHint = "اختار نموذج ترجمة على الجهاز أولًا"
                    } else if (mode == CaptureMode.CLOUD_TEXT || mode == CaptureMode.GOOGLE) {
                        val keys = container.keyStore
                        val configured = validCloudTranslation(keys.apiBaseUrl, keys.apiModel,
                            keys.cloudModelForRole(ModelRole.TRANSLATION), keys.hasApiKeyForUrl(keys.apiBaseUrl))
                        if (mode == CaptureMode.CLOUD_TEXT && !configured) {
                            needsModelSetup = true
                            statusHint = "اضبط نموذج الترجمة السحابي ومفتاحه أولًا"
                        } else {
                            pendingText = ReviewedTranslation(mode, instant, source, cloudBaseUrl)
                            statusHint = "راجع النص قبل إرساله خارج الجهاز"
                        }
                    } else {
                        result = instant
                        statusHint = if (mode == CaptureMode.LOCAL_TEXT) "جارٍ الترجمة على الجهاز…" else "نتيجة القاموس"
                    }
                }
                if (mode == CaptureMode.LOCAL_TEXT && instant.blocks.isNotEmpty() &&
                    (container.keyStore.localModelForRole(ModelRole.TRANSLATION).isNotBlank() ||
                        container.keyStore.selectedLocalModelPath.isNotBlank())) {
                    refineWithAiBatch(container, instant, source, PreferredAiMode.LOCAL_GGUF, null)
                }
            } catch (e: CancellationException) {
                if (mode == CaptureMode.CLOUD_IMAGE) approvalStore.invalidateAll()
                throw e
            } catch (e: Exception) {
                if (mode == CaptureMode.CLOUD_IMAGE) approvalStore.invalidateAll()
                withContext(Dispatchers.Main) {
                    statusHint = e.message?.take(100) ?: "تعذر إكمال الترجمة"
                }
            } finally {
                workInProgress.set(false)
                withContext(Dispatchers.Main.immediate + NonCancellable) {
                    overlayView?.alpha = 1f
                    isWorking = false
                }
            }
        }
    }

    private suspend fun collectTranslation(events: kotlinx.coroutines.flow.Flow<AiStreamEvent>): String {
        val sb = StringBuilder()
        var error: String? = null
        val raw = withTimeoutOrNull(45_000L) {
            events.collect { ev ->
                when (ev) {
                    is AiStreamEvent.Token -> sb.append(ev.delta)
                    is AiStreamEvent.Completed -> if (ev.fullText.isNotBlank()) {
                        sb.clear()
                        sb.append(ev.fullText)
                    }
                    is AiStreamEvent.Error -> error = ev.message
                    else -> Unit
                }
            }
            sb.toString().trim()
        } ?: throw IllegalStateException("انتهت مهلة النموذج؛ حاول مجددًا")
        error?.let { throw IllegalStateException(it) }
        return raw
    }

    private suspend fun refineWithAiBatch(
        container: com.privagpt.mobile.AppContainer,
        instant: ScreenTranslationResult,
        source: String?,
        mode: PreferredAiMode,
        expectedBase: String?
    ) {
        val originals = instant.blocks.map { it.original }
        val raw = collectTranslation(
            container.orchestrator.runPrompt(
                userPrompt = buildString {
                    if (source != null) appendLine("The source language is " + LanguageCatalog.byName(source).name + ".")
                    append(ScreenTranslatorEngine.buildBatchAiPrompt(originals, instant.targetLanguage))
                },
                profile = container.refreshHardwareProfile(),
                includeRag = false,
                includeTools = false,
                resetContextBeforeRun = true,
                modeOverride = mode,
                modelRole = ModelRole.TRANSLATION,
                expectedCloudBaseUrl = expectedBase
            )
        )
        val blocks = ScreenTranslatorEngine.parseBatchAiResponse(raw, originals)
        val merged = blocks.zip(instant.blocks).map { (model, fallback) ->
            if (model.original == model.translated) fallback else model
        }
        val changed = blocks.count { it.original != it.translated }
        withContext(Dispatchers.Main) {
            result = instant.copy(blocks = merged)
            statusHint = if (changed > 0) "النموذج ترجم $changed من ${originals.size} سطر"
                else "لم ينتج النموذج ترجمة قابلة للعرض؛ هذه نتيجة القاموس"
        }
    }

    private fun validCloudTranslation(base: String, generalModel: String, roleModel: String, hasKey: Boolean): Boolean {
        return EndpointOriginPolicy.validateRequestTransport(base) == null &&
            (roleModel.isNotBlank() || generalModel.isNotBlank()) &&
            (hasKey || ProviderErrorClassifier.isLocalOrLanUrl(base))
    }

    private fun approveTextHandoff() {
        val approved = pendingText ?: return
        if (approved.mode == CaptureMode.GOOGLE) {
            if (openGoogleTranslateWeb(approved)) {
                pendingText = null
                expanded = false
            }
            return
        }
        pendingText = null
        val container = (application as PrivaGptApplication).container
        if (container.keyStore.apiBaseUrl != approved.cloudBase) {
            statusHint = "المزوّد اتغيّر. التقط النص وراجعه من جديد."
            return
        }
        if (!workInProgress.compareAndSet(false, true)) return
        isWorking = true
        statusHint = "جارٍ الترجمة عند المزوّد السحابي…"
        translateJob = serviceScope.launch {
            try {
                refineWithAiBatch(container, approved.snapshot, approved.source, PreferredAiMode.CLOUD_OPENAI, approved.cloudBase)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { statusHint = "تعذّرت الترجمة السحابية. راجع إعداد المزوّد." }
            } finally {
                workInProgress.set(false)
                withContext(NonCancellable + Dispatchers.Main) { isWorking = false }
            }
        }
    }

    private fun googleTranslateShare(text: String) = Intent(Intent.ACTION_SEND)
        .setPackage(GOOGLE_TRANSLATE_PACKAGE)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun approveGoogleTranslateApp() {
        if (PrivacyFirewall.deny("external_translation")) {
            statusHint = "العزل المحلي يمنع إرسال النص لخدمة خارجية."
            return
        }
        val approved = pendingText?.takeIf { it.mode == CaptureMode.GOOGLE } ?: return
        val text = approved.snapshot.blocks.joinToString("\n") { it.original }
        if (text.isBlank()) return
        val share = googleTranslateShare(text)
        if (share.resolveActivity(packageManager) != null && runCatching { startActivity(share) }.isSuccess) {
            pendingText = null
            expanded = false
        } else {
            statusHint = "لم يستقبل التطبيق النص المُشارك. استخدم خيار المتصفح."
        }
    }

    private fun openGoogleTranslateWeb(approved: ReviewedTranslation): Boolean {
        if (PrivacyFirewall.deny("external_translation")) {
            statusHint = "العزل المحلي يمنع إرسال النص لخدمة خارجية."
            return false
        }
        val text = approved.snapshot.blocks.joinToString("\n") { it.original }
        if (text.isBlank()) return false
        val source = approved.source?.let { LanguageCatalog.byName(it).code }.orEmpty()
        val target = LanguageCatalog.byName(approved.snapshot.targetLanguage).code
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(googleTranslateWebUrl(text, source, target)))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        // Resolve a neutral host locally (no request) to find browsers rather than a
        // Translate app-link handler that may launch without honoring URL parameters.
        val browserProbe = Intent(Intent.ACTION_VIEW, Uri.parse("https://priva-browser-selection.invalid/"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val browsers = packageManager.queryIntentActivities(browserProbe, PackageManager.MATCH_DEFAULT_ONLY)
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .filter { it != GOOGLE_TRANSLATE_PACKAGE }
            .map { Intent(web).setPackage(it) }
            .filter { it.resolveActivity(packageManager) != null }
        val defaultBrowser = browserProbe.resolveActivity(packageManager)?.packageName
        val preferred = browsers.firstOrNull { it.`package` == defaultBrowser }
        val launch = preferred ?: when (browsers.size) {
            0 -> null
            1 -> browsers.first()
            else -> Intent.createChooser(browsers.first(), "اختر متصفحًا").apply {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, browsers.drop(1).take(2).toTypedArray())
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        if (launch != null && runCatching { startActivity(launch) }.isSuccess) return true
        statusHint = "تعذّر فتح متصفح للنص واللغتين. راجع المتصفح الافتراضي."
        return false
    }

    private fun captureProjectionJpeg(reader: ImageReader): File? {
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return null
        var paddedBitmap: Bitmap? = null
        var croppedBitmap: Bitmap? = null
        return try {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = (rowStride - pixelStride * image.width).coerceAtLeast(0)
            val paddedWidth = image.width + (rowPadding / pixelStride.coerceAtLeast(1))
            paddedBitmap = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
            paddedBitmap.copyPixelsFromBuffer(buffer)
            croppedBitmap = Bitmap.createBitmap(paddedBitmap, 0, 0, image.width, image.height)
            val bytes = BitmapStudioProcessor.compressToJpegBytes(croppedBitmap, 82)
            val dir = File(cacheDir, "screentranslate").apply { mkdirs() }
            File.createTempFile("translate_capture_", ".jpg", dir).apply { writeBytes(bytes) }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { image.close() }
            runCatching { croppedBitmap?.recycle() }
            runCatching { paddedBitmap?.recycle() }
        }
    }

    private fun copyAll() {
        val r = result ?: return
        val md = ScreenTranslatorEngine.formatMarkdownExport(r)
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Screen Translation", md))
        statusHint = "Copied ✓"
    }

    private fun saveToFiles() {
        val r = result ?: return
        serviceScope.launch {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            val md = ScreenTranslatorEngine.formatMarkdownExport(r)
            (application as PrivaGptApplication).container.ragStore.indexDocument(
                title = "Screen Translate ${r.appPackage} $stamp".take(64),
                sourceUri = "screentranslate://$stamp",
                content = md
            )
            withContext(Dispatchers.Main) {
                statusHint = "Saved to Files ✓"
            }
        }
    }

    private fun attachOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            @Suppress("RtlHardcoded")
            gravity = Gravity.TOP or Gravity.RIGHT
            x = positionPrefs.getInt("x", 16)
            y = positionPrefs.getInt("y", (168 * resources.displayMetrics.density).roundToInt())
        }

        val owner = OverlayComposeLifecycleOwner()
        val view = ComposeView(this).apply {
            setContent {
                PrivaGptTheme {
                    val configuration = LocalConfiguration.current
                    var chooseLanguage by remember { mutableStateOf(false) }
                    var showOriginal by remember { mutableStateOf(false) }
                    var extraActions by remember { mutableStateOf(false) }
                    val app = application as PrivaGptApplication
                    var choosingSource by remember { mutableStateOf(false) }
                    val drag = Modifier.pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = {
                                measuredPosition?.let {
                                    positionPrefs.edit().putInt("x", it.desiredX).putInt("y", it.desiredY).apply()
                                }
                            }
                        ) { change, amount ->
                            change.consume()
                            measuredPosition?.drag(-amount.x.roundToInt(), amount.y.roundToInt())
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(if (expanded) 24.dp else 30.dp),
                        shadowElevation = 10.dp,
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width((configuration.screenWidthDp - 24).coerceIn(180, 560).dp)
                    ) {
                        if (!expanded) {
                            Row(
                                modifier = drag.padding(horizontal = 5.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(modifier = Modifier.weight(1f), onClick = { expanded = true }) {
                                    Text("ترجمة الشاشة · " + LanguageCatalog.byName(targetLang).code.uppercase(Locale.US),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { stopSelf() }) {
                                    Icon(Icons.Default.Close, contentDescription = "إغلاق الترجمة")
                                }
                            }
                        } else {
                            Column(Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) {
                                Row(
                                    modifier = drag.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "ترجمة الشاشة",
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    TextButton(enabled = !isWorking, onClick = {
                                        chooseLanguage = !chooseLanguage; choosingSource = false; extraActions = false; pendingText = null
                                    }) {
                                        val from = sourceLang?.let { LanguageCatalog.byName(it).code.uppercase(Locale.US) } ?: "تلقائي"
                                        Text("$from → " + LanguageCatalog.byName(targetLang).code.uppercase(Locale.US))
                                    }
                                    IconButton(modifier = Modifier.size(42.dp), onClick = { expanded = false; pendingText = null }) {
                                        Text("−", style = MaterialTheme.typography.titleLarge)
                                    }
                                    IconButton(modifier = Modifier.size(42.dp), onClick = { stopSelf() }) {
                                        Icon(Icons.Default.Close, contentDescription = "إغلاق الترجمة")
                                    }
                                }
                                if (chooseLanguage) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                        TextButton(onClick = { choosingSource = true }) {
                                            Text(if (choosingSource) "✓ من لغة" else "من لغة")
                                        }
                                        TextButton(onClick = { choosingSource = false }) {
                                            Text(if (!choosingSource) "✓ إلى لغة" else "إلى لغة")
                                        }
                                    }
                                    Column(
                                        Modifier.fillMaxWidth().heightIn(max = 132.dp).verticalScroll(rememberScrollState())
                                    ) {
                                        if (choosingSource) TextButton(onClick = {
                                            sourceLang = null; chooseLanguage = false; result = null
                                        }) { Text("اكتشاف اللغة تلقائيًا") }
                                        LanguageCatalog.options.forEach { language ->
                                            TextButton(
                                                modifier = Modifier.fillMaxWidth(),
                                                onClick = {
                                                    chooseLanguage = false
                                                    if (choosingSource) sourceLang = language.name
                                                    else {
                                                        targetLang = language.name
                                                        app.container.keyStore.targetSubtitleLanguage = language.name
                                                    }
                                                    result = null
                                                    statusHint = "اختار طريقة الترجمة"
                                                }
                                            ) { Text(language.locale.getDisplayLanguage(language.locale)) }
                                        }
                                    }
                                }
                                if (!chooseLanguage) Text(
                                    statusHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                                if (needsModelSetup && !chooseLanguage) {
                                    TextButton(onClick = {
                                        val settings = Intent(this@ScreenTranslateOverlayService, MainActivity::class.java)
                                            .putExtra(MainActivity.EXTRA_OPEN_MODELS, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        if (runCatching { startActivity(settings) }.isSuccess) expanded = false
                                    }) { Text("إعداد النماذج") }
                                }
                                pendingUnverifiedImage?.takeUnless { chooseLanguage }?.let { disclosure ->
                                    Text(
                                        "تنبيه خصوصية: خدمة إمكانية الوصول غير مفعّلة للتحقق من وجود بيانات حساسة على الشاشة. " +
                                            "سيتم إرسال لقطة الشاشة إلى ${EndpointOriginPolicy.normalizeOrigin(disclosure.cloudBase)} " +
                                            "(${disclosure.visionModel}).",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Button(enabled = !isWorking, onClick = {
                                            val approval = PendingUnverifiedImageApproval(
                                                captureId = disclosure.captureId,
                                                cloudBaseUrl = disclosure.cloudBase,
                                                visionModel = disclosure.visionModel,
                                                settingsRevision = disclosure.settingsRevision
                                            )
                                            pendingUnverifiedImage = null
                                            approvalStore.recordUnverifiedApproval(approval)
                                            triggerCaptureAndTranslate(
                                                mode = CaptureMode.CLOUD_IMAGE,
                                                requestedCaptureId = disclosure.captureId,
                                                requireRecordedApproval = true
                                            )
                                        }) {
                                            Text("تأكيد إرسال الصورة")
                                        }
                                        TextButton(onClick = {
                                            pendingUnverifiedImage = null
                                            approvalStore.invalidateAll()
                                            statusHint = "تم إلغاء إرسال صورة الشاشة"
                                        }) { Text("إلغاء") }
                                    }
                                }
                                pendingText?.takeUnless { chooseLanguage }?.let { review ->
                                    Text(
                                        if (review.mode == CaptureMode.GOOGLE) {
                                            val ar = Locale.forLanguageTag("ar")
                                            val sourceLabel = review.source?.let {
                                                LanguageCatalog.byName(it).locale.getDisplayLanguage(ar)
                                            } ?: "كشف تلقائي"
                                            val targetLabel = LanguageCatalog.byName(review.snapshot.targetLanguage)
                                                .locale.getDisplayLanguage(ar)
                                            "Google Translate: من $sourceLabel إلى $targetLabel"
                                        } else "إرسال النص الظاهر أدناه إلى " +
                                            EndpointOriginPolicy.normalizeOrigin(review.cloudBase) + ":",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(
                                        review.snapshot.blocks.joinToString("\n") { it.original },
                                        modifier = Modifier.fillMaxWidth().heightIn(max = 96.dp).verticalScroll(rememberScrollState()),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    val google = review.mode == CaptureMode.GOOGLE
                                    if (google) Text(
                                        "المتصفح هيفتح Google Translate بالنص واللغتين. ممكن يحفظ الرابط في السجل.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Button(onClick = ::approveTextHandoff) {
                                            Text(if (google) "إرسال وفتح المتصفح" else "إرسال النص")
                                        }
                                        TextButton(onClick = { pendingText = null; statusHint = "الإرسال اتلغى" }) { Text("إلغاء") }
                                    }
                                    if (google && googleTranslateShare("").resolveActivity(packageManager) != null) {
                                        TextButton(onClick = ::approveGoogleTranslateApp) {
                                            Text("شارك النص في التطبيق • اختار اللغتين هناك")
                                        }
                                    }
                                }
                                if (isWorking) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp).height(3.dp))
                                }

                                result?.takeUnless { chooseLanguage || extraActions }?.let { current ->
                                    Column(
                                        modifier = Modifier.fillMaxWidth()
                                            .heightIn(max = (configuration.screenHeightDp * 0.16f).coerceIn(56f, 150f).dp)
                                            .verticalScroll(rememberScrollState()).padding(top = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        current.blocks.forEach { block ->
                                            Card(
                                                shape = RoundedCornerShape(12.dp),
                                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                            ) {
                                                Column(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 4.dp)) {
                                                    Text(
                                                        text = block.translated,
                                                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                    if (showOriginal && block.original != block.translated) {
                                                        Text(
                                                            text = block.original,
                                                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (!chooseLanguage && pendingText == null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        FilledTonalButton(
                                            enabled = !isWorking, contentPadding = PaddingValues(horizontal = 8.dp),
                                            onClick = { extraActions = false; triggerCaptureAndTranslate(CaptureMode.LOCAL_TEXT) }
                                        ) { Text("محلي", maxLines = 1) }
                                        OutlinedButton(
                                            enabled = !isWorking, contentPadding = PaddingValues(horizontal = 8.dp),
                                            onClick = { extraActions = false; triggerCaptureAndTranslate(CaptureMode.CLOUD_TEXT) }
                                        ) { Text("Cloud API", maxLines = 1) }
                                        OutlinedButton(
                                            enabled = !isWorking, contentPadding = PaddingValues(horizontal = 8.dp),
                                            onClick = { extraActions = false; triggerCaptureAndTranslate(CaptureMode.GOOGLE) }
                                        ) { Text("Google", maxLines = 1) }
                                        TextButton(
                                            onClick = { extraActions = !extraActions },
                                            contentPadding = PaddingValues(horizontal = 6.dp)
                                        ) { Text("المزيد") }
                                    }
                                }
                                if (extraActions) {
                                    Column(
                                        Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState())
                                    ) {
                                        TextButton(modifier = Modifier.fillMaxWidth(), enabled = !isWorking, onClick = {
                                            extraActions = false
                                            triggerCaptureAndTranslate(CaptureMode.DICTIONARY)
                                        }) { Text("قاموس") }
                                        TextButton(
                                            modifier = Modifier.fillMaxWidth(),
                                            enabled = !isWorking,
                                            onClick = {
                                                extraActions = false
                                                triggerCaptureAndTranslate(CaptureMode.CLOUD_IMAGE)
                                            }
                                        ) { Text("أرسل صورة الشاشة للمزوّد السحابي") }
                                        TextButton(
                                            modifier = Modifier.fillMaxWidth(),
                                            enabled = result != null,
                                            onClick = { showOriginal = !showOriginal; extraActions = false }
                                        ) { Text(if (showOriginal) "إخفاء النص الأصلي" else "إظهار النص الأصلي") }
                                        TextButton(
                                            modifier = Modifier.fillMaxWidth(),
                                            enabled = result != null,
                                            onClick = { extraActions = false; copyAll() }
                                        ) { Text("نسخ الترجمة") }
                                        TextButton(
                                            modifier = Modifier.fillMaxWidth(),
                                            enabled = result != null,
                                            onClick = { extraActions = false; saveToFiles() }
                                        ) { Text("حفظ في ملفاتي") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        owner.attachTo(view)
        lifecycleOwner = owner
        val position = MeasuredOverlayPosition(
            view, wm, params, OverlayPositionClamping.Alignment.EDGE
        ) { stopSelf() }
        measuredPosition = position
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> position.restore() }
        wm.addView(view, params)
        overlayView = view
    }

    private fun cleanupProjection() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayView?.post {
            if (Settings.canDrawOverlays(this)) measuredPosition?.restore() else stopSelf()
        }
    }

    override fun onDestroy() {
        getSystemService(AppOpsManager::class.java)?.let { appOps ->
            runCatching { appOps.stopWatchingMode(overlayPermissionListener) }
        }
        approvalStore.invalidateAll()
        pendingUnverifiedImage = null
        workInProgress.set(false)
        measuredPosition = null
        _isRunning.value = false
        configRevisionObserverJob?.cancel()
        configRevisionObserverJob = null
        translateJob?.cancel()
        cleanupProjection()
        overlayView?.let { runCatching { windowManager?.removeViewImmediate(it) } }
        overlayView = null
        lifecycleOwner?.destroy()
        lifecycleOwner = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.fgs_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                    description = getString(R.string.fgs_channel_desc)
                }
            )
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(this, 301, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this,
            302,
            Intent(this, ScreenTranslateOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("PrivaGPT Screen Translator")
            .setContentText("Floating 🌍 Translate bubble active")
            .setContentIntent(openApp)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val GOOGLE_TRANSLATE_PACKAGE = "com.google.android.apps.translate"
        const val ACTION_START = "com.privagpt.mobile.START_SCREEN_TRANSLATE_OVERLAY"
        const val ACTION_STOP = "com.privagpt.mobile.STOP_SCREEN_TRANSLATE_OVERLAY"
        const val ACTION_CONSENT_DECLINED = "com.privagpt.mobile.SCREEN_TRANSLATE_CONSENT_DECLINED"
        const val NO_CAPTURE_ID = -1L
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA_INTENT = "data_intent"
        private const val EXTRA_CAPTURE_ID = "capture_id"
        private const val CHANNEL_ID = "privagpt_active_services"
        private const val NOTIF_ID = 4104

        private val _isRunning = MutableStateFlow(false)
        val isRunning = _isRunning.asStateFlow()

        fun start(context: Context) {
            context.startForegroundService(
                Intent(context, ScreenTranslateOverlayService::class.java).apply {
                    action = ACTION_START
                }
            )
        }

        fun startWithProjection(context: Context, resultCode: Int, data: Intent, captureId: Long) {
            context.startForegroundService(
                Intent(context, ScreenTranslateOverlayService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_RESULT_CODE, resultCode)
                    putExtra(EXTRA_DATA_INTENT, data)
                    putExtra(EXTRA_CAPTURE_ID, captureId)
                }
            )
        }

        fun notifyConsentDeclined(context: Context, captureId: Long = NO_CAPTURE_ID) {
            if (!_isRunning.value) return
            runCatching {
                context.startForegroundService(
                    Intent(context, ScreenTranslateOverlayService::class.java).apply {
                        action = ACTION_CONSENT_DECLINED
                        putExtra(EXTRA_CAPTURE_ID, captureId)
                    }
                )
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ScreenTranslateOverlayService::class.java)) }
        }
    }
}
