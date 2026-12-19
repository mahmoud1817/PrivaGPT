package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.R
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.ai.translation.FastTranslationRouter
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.features.photostudio.BitmapStudioProcessor
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.service.overlay.OverlayComposeLifecycleOwner
import com.privagpt.mobile.ui.theme.LocalReducedMotion
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

internal data class PendingVisionApproval(
    val question: String,
    val cloudHost: String,
    val cloudBaseUrl: String,
    val visionModel: String,
    val selectionId: Long
)

internal enum class CircleVisionDecision {
    ALLOW_LOCAL,
    BLOCK_LOCAL_ONLY,
    REQUIRE_CLOUD_CONFIRMATION,
    ALLOW_CLOUD_PINNED
}

internal data class CircleVisionPlan(
    val decision: CircleVisionDecision,
    val effectiveMode: PreferredAiMode,
    val expectedCloudBaseUrl: String? = null,
    val expectedCloudModel: String? = null
)

internal fun normalizeCircleVisionBaseUrl(rawUrl: String): String {
    val origin = com.privagpt.mobile.core.security.EndpointOriginPolicy.normalizeOrigin(rawUrl)
    if (origin.isBlank()) return ""
    val trimmed = rawUrl.trim()
    val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
    val uri = runCatching { java.net.URI(withScheme) }.getOrNull() ?: return ""
    val path = uri.rawPath?.trimEnd('/').orEmpty()
    val query = uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
    return "$origin$path$query"
}

internal fun isCircleVisionApprovalValid(
    approval: PendingVisionApproval?,
    currentSelectionId: Long,
    cloudBaseUrl: String,
    visionModel: String
): Boolean {
    if (approval == null) return false
    if (approval.selectionId != currentSelectionId) return false
    val approvedBaseUrl = normalizeCircleVisionBaseUrl(approval.cloudBaseUrl)
    val currentBaseUrl = normalizeCircleVisionBaseUrl(cloudBaseUrl)
    if (approvedBaseUrl.isBlank() || approvedBaseUrl != currentBaseUrl) return false
    val approvedModel = approval.visionModel.trim()
    val currentModel = visionModel.trim()
    if (approvedModel.isBlank() || currentModel.isBlank()) return false
    return approvedModel == currentModel
}

internal fun evaluateCircleVisionPrivacyGate(
    useImage: Boolean,
    activeMode: PreferredAiMode,
    localOnlyBlocked: Boolean,
    cloudBaseUrl: String,
    visionModel: String,
    approved: PendingVisionApproval? = null,
    currentSelectionId: Long = 0L
): CircleVisionPlan {
    if (localOnlyBlocked) {
        return CircleVisionPlan(
            decision = CircleVisionDecision.BLOCK_LOCAL_ONLY,
            effectiveMode = activeMode
        )
    }
    if (!useImage) {
        return CircleVisionPlan(
            decision = CircleVisionDecision.ALLOW_LOCAL,
            effectiveMode = activeMode
        )
    }
    if (activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD || activeMode == PreferredAiMode.CLOUD_OPENAI) {
        val valid = isCircleVisionApprovalValid(
            approval = approved,
            currentSelectionId = currentSelectionId,
            cloudBaseUrl = cloudBaseUrl,
            visionModel = visionModel
        )
        return CircleVisionPlan(
            decision = if (valid) {
                CircleVisionDecision.ALLOW_CLOUD_PINNED
            } else {
                CircleVisionDecision.REQUIRE_CLOUD_CONFIRMATION
            },
            effectiveMode = PreferredAiMode.CLOUD_OPENAI,
            expectedCloudBaseUrl = if (valid) approved?.cloudBaseUrl else cloudBaseUrl,
            expectedCloudModel = if (valid) approved?.visionModel else visionModel
        )
    }
    return CircleVisionPlan(
        decision = CircleVisionDecision.ALLOW_LOCAL,
        effectiveMode = activeMode
    )
}

/**
 * Circle selects from a frozen, current default-display frame. The image on the drawing
 * canvas and the file sent to vision are derived from the same buffer and coordinates.
 */
class CircleToSearchOverlayService : Service() {

    private data class DisplayState(val width: Int, val height: Int, val rotation: Int)
    private data class FrozenFrame(val bitmap: Bitmap, val display: DisplayState, val snapshot: ScreenSnapshot?) {
        val geometry = CircleFrameGeometry(display.width, display.height, bitmap.width, bitmap.height, display.rotation)
        val presentation = CircleLassoFrame(bitmap, geometry)
    }
    private data class Viewport(val x: Int, val y: Int, val width: Int, val height: Int) {
        val bounds get() = BoundingBoxPx(x, y, x + width, y + height)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var captureJob: Job? = null
    private var cropJob: Job? = null
    private var cropRevision = 0L
    private var isCropping by mutableStateOf(false)
    private var activeActionJob: Job? = null

    private var windowManager: WindowManager? = null
    private var overlayView: FrameLayout? = null
    private var bubble: CircleBubbleOverlay? = null
    private var overlayMode = CircleOverlayMode.DIRECT_LASSO
    private var unregisterBack: (() -> Unit)? = null
    private var permissionWatcher: AppOpsManager? = null
    private val overlayPermissionChanged = AppOpsManager.OnOpChangedListener { op, pkg ->
        if (op == AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW && pkg == packageName) {
            scope.launch {
                if (!Settings.canDrawOverlays(this@CircleToSearchOverlayService)) stopSelf()
            }
        }
    }
    private var lifecycleOwner: OverlayComposeLifecycleOwner? = null

    private val strokePoints = mutableStateListOf<LassoPoint>()
    private var capturedFrame by mutableStateOf<FrozenFrame?>(null)
    private var croppedCircleFile by mutableStateOf<File?>(null)
    private var croppedCircleBitmap by mutableStateOf<Bitmap?>(null)
    private var viewport by mutableStateOf<Viewport?>(null)
    private var gestureViewport: Viewport? = null
    private var selectionDisplayPath by mutableStateOf<List<LassoPoint>?>(null)

    private var activeBox by mutableStateOf<BoundingBoxPx?>(null)
    private var summary by mutableStateOf<CircledSelectionSummary?>(null)
    private var phase by mutableStateOf(CircleOverlayPhase.CAPTURING)
    private var needsAccessibility by mutableStateOf(false)
    private var editableQuery by mutableStateOf("")
    private var resultText by mutableStateOf("")
    private var isWorking by mutableStateOf(false)
    private var googleImageTarget by mutableStateOf<String?>(null)
    private var pendingVisionApproval by mutableStateOf<PendingVisionApproval?>(null)
    private var statusHint by mutableStateOf("جارٍ التقاط الشاشة…")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != ACTION_START && action != ACTION_BUBBLE) {
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        if (!Settings.canDrawOverlays(this@CircleToSearchOverlayService)) {
            Toast.makeText(this, "فعّل إذن الظهور فوق التطبيقات لتشغيل دائرة البحث", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        if (windowManager == null) {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            permissionWatcher = runCatching {
                getSystemService(AppOpsManager::class.java)?.also {
                    it.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, overlayPermissionChanged)
                }
            }.getOrNull()
            // The old capture path left a fixed full-screen file behind; no longer retain it.
            File(cacheDir, "circle_search_full.jpg").delete()
            googleImageTarget = listOf(GOOGLE_LENS_PACKAGE, GOOGLE_APP_PACKAGE).firstOrNull(::canReceiveImage)
            scope.launch(Dispatchers.IO) { clearExpiredCropShares() }
        }

        _isRunning.value = true
        if (action == ACTION_BUBBLE) returnToBubble()
        else beginLasso(fromBubble = false)
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!Settings.canDrawOverlays(this@CircleToSearchOverlayService)) {
            stopSelf()
            return
        }
        if (overlayMode == CircleOverlayMode.BUBBLE) {
            if (bubble?.restoreAfterConfigurationChange() != true) stopSelf()
        } else if (overlayView != null) captureUnderlyingScreenAndFrame()
    }

    private fun beginLasso(fromBubble: Boolean) {
        if (!Settings.canDrawOverlays(this) || bubble?.hide() == false) {
            stopSelf()
            return
        }
        overlayMode = if (fromBubble) CircleOverlayMode.LASSO_ACTIVE else CircleOverlayMode.DIRECT_LASSO
        if (overlayView == null && !runCatching { attachOverlay() }.isSuccess) {
            stopSelf()
            return
        }
        captureUnderlyingScreenAndFrame()
    }

    private fun returnToBubble() {
        overlayMode = CircleOverlayMode.BUBBLE
        captureJob?.cancel()
        captureJob = null
        resetSelectionState()
        capturedFrame = null
        viewport = null
        if (!detachOverlay() || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val wm = windowManager ?: return stopSelf()
        val floating = bubble ?: CircleBubbleOverlay(this, wm) {
            if (overlayMode == CircleOverlayMode.BUBBLE) beginLasso(fromBubble = true)
        }.also { bubble = it }
        if (!floating.show()) stopSelf()
    }

    private fun closeSelection() {
        if (overlayMode.returnsToBubble) returnToBubble() else stopSelf()
    }

    private fun detachOverlay(): Boolean {
        unregisterBack?.invoke()
        unregisterBack = null
        val view = overlayView
        if (view != null) {
            view.visibility = View.GONE
            runCatching { windowManager?.removeViewImmediate(view) }
            if (view.isAttachedToWindow) return false
        }
        overlayView = null
        lifecycleOwner?.destroy()
        lifecycleOwner = null
        return true
    }

    private fun resetSelectionState() {
        activeActionJob?.cancel()
        cropJob?.cancel()
        cropRevision++
        pendingVisionApproval = null
        isCropping = false
        croppedCircleFile?.delete()
        strokePoints.clear()
        gestureViewport = null
        selectionDisplayPath = null
        activeBox = null
        summary = null
        editableQuery = ""
        resultText = ""
        isWorking = false
        croppedCircleFile = null
        // Compose may still be drawing a previous Bitmap. Drop the reference; let GC reclaim it.
        croppedCircleBitmap = null
    }

    @Suppress("DEPRECATION")
    private fun defaultDisplayState(): DisplayState? {
        val display = overlayView?.display ?: windowManager?.defaultDisplay ?: return null
        if (display.displayId != Display.DEFAULT_DISPLAY) return null
        val size = Point()
        display.getRealSize(size)
        return if (size.x > 1 && size.y > 1) DisplayState(size.x, size.y, display.rotation) else null
    }

    private fun captureUnderlyingScreenAndFrame() {
        captureJob?.cancel()
        if (overlayMode == CircleOverlayMode.BUBBLE || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        phase = CircleOverlayPhase.CAPTURING
        needsAccessibility = false
        resetSelectionState()
        capturedFrame = null
        viewport = null
        overlayView?.visibility = View.GONE
        captureJob = scope.launch {
            var failure = "لم نلتقط الشاشة. يمكنك كتابة عبارة بحث يدويًا."
            try {
                run capture@{
                    // Let the launcher/shade transition complete and the hidden overlay leave the display.
                    delay(360L)
                    val a11y = PrivaAccessibilityService.instance.value
                    val display = defaultDisplayState()
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                        failure = "التحديد البصري يحتاج Android 11 أو أحدث."
                        return@capture
                    }
                    if (a11y == null) {
                        needsAccessibility = true
                        failure = "فعّل إمكانية الوصول لرسم دائرة على الشاشة."
                        return@capture
                    }
                    if (display == null) return@capture
                    val container = (application as PrivaGptApplication).container
                    val blockedPackages = container.keyStore.customBlockedPackages
                    val redact = container.keyStore.redactSensitiveNodes
                    val before = withContext(Dispatchers.IO) {
                        a11y.captureSnapshot(redact, blockedPackages, excludeOwnApp = false, retainCircleSelectionText = true)
                    }
                    if (before == null || before.pkg == packageName || before.pkg == "com.android.systemui" || before.pkg == "unknown") {
                        failure = "افتح الشاشة المطلوبة ثم استدعِ دائرة البحث من الإعدادات السريعة."
                        return@capture
                    }
                    if (before.blockedApp || before.redactedCount > 0 || PrivacyRedactor.isSensitivePackage(before.pkg, blockedPackages)) {
                        failure = "تم منع التقاط هذه الشاشة لحماية البيانات الحساسة."
                        return@capture
                    }
                    val bitmap = captureDefaultDisplay(a11y) ?: return@capture
                    val after = withContext(Dispatchers.IO) {
                        a11y.captureSnapshot(redact, blockedPackages, excludeOwnApp = false, retainCircleSelectionText = true)
                    }
                    if (display != defaultDisplayState() || after == null || before.pkg != after.pkg || after.blockedApp || after.redactedCount > 0) {
                        bitmap.recycle()
                        failure = "تغيّرت الشاشة أثناء الالتقاط. حاول من جديد."
                        return@capture
                    }
                    // Same package/title alone cannot detect scrolls or changing widget labels.
                    val stableLabels = CircleSearchEngine.stableCircleLabels(before, after)
                        ?.takeIf { it.nodes.isNotEmpty() }
                        ?: after
                    val frame = FrozenFrame(bitmap, display, stableLabels)
                    if (frame.geometry.mapDisplayBounds(BoundingBoxPx(0, 0, display.width, display.height)) == null) {
                        bitmap.recycle()
                        failure = "أبعاد اللقطة لا تطابق الشاشة. حاول من جديد."
                        return@capture
                    }
                    capturedFrame = frame
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Keep the manual browser search available even if screen capture was denied.
            }
            if (!Settings.canDrawOverlays(this@CircleToSearchOverlayService)) {
                capturedFrame = null
                stopSelf()
                return@launch
            }
            phase = circlePhaseAfterCapture(capturedFrame != null)
            statusHint = if (phase == CircleOverlayPhase.DRAWING) "ارسم حول الجزء المطلوب" else failure
            overlayView?.apply {
                visibility = View.VISIBLE
                requestFocus()
            }
        }
    }

    private fun redrawSelection() {
        if (capturedFrame == null) {
            captureUnderlyingScreenAndFrame()
            return
        }
        phase = CircleOverlayPhase.DRAWING
        resetSelectionState()
        statusHint = "ارسم حول الجزء المطلوب"
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(intent) }.isSuccess) stopSelf()
        else statusHint = "افتح إعدادات Android لتفعيل إمكانية الوصول."
    }

    private fun appendLassoPoint(position: Offset, minDistance: Float = 1.5f) {
        val view = gestureViewport ?: return
        if (!position.x.isFinite() || !position.y.isFinite()) return
        val next = Offset(position.x.coerceIn(0f, view.width.toFloat()), position.y.coerceIn(0f, view.height.toFloat()))
        val prior = strokePoints.lastOrNull()
        if (prior == null || (next - Offset(prior.x, prior.y)).getDistance() > minDistance) {
            strokePoints.add(LassoPoint(next.x, next.y))
        }
    }

    private fun processLassoSelection() {
        if (phase != CircleOverlayPhase.DRAWING) return
        val frame = capturedFrame ?: return
        val view = viewport ?: return
        if (defaultDisplayState() != frame.display) {
            captureUnderlyingScreenAndFrame()
            return
        }
        val minimumSpan = 8f * resources.displayMetrics.density
        val selection = if (view == gestureViewport) {
            CircleSelectionGeometry.fromGesture(strokePoints, view.bounds, minimumSpan)
        } else null
        val mask = selection?.mapToPixels(frame.geometry)
        if (selection == null || mask == null) {
            strokePoints.clear()
            gestureViewport = null
            statusHint = "ارسم حول العنصر بدل الضغط أو رسم خط."
            return
        }
        selectionDisplayPath = selection.displayPoints
        activeBox = selection.overlayBounds
        val nodes = frame.snapshot?.let {
            CircleSearchEngine.extractSmartCircledNodes(it, selection, frame.display.width, frame.display.height)
        }.orEmpty()
        val sel = CircleSearchEngine.summarizeCircledContent(nodes, frame.snapshot?.pkg ?: "screen")
        summary = sel
        editableQuery = sel.combinedText.ifBlank { sel.topSearchQuery }
        phase = CircleOverlayPhase.RESULTS

        val revision = ++cropRevision
        isCropping = true
        statusHint = "جارٍ تجهيز الجزء المحدد…"
        cropJob = scope.launch {
            var output: File? = null
            try {
                val crop = withContext(Dispatchers.IO) {
                    val piece = createCircleMaskedCrop(frame.bitmap, mask)
                    val file = File.createTempFile("circle_crop_", ".jpg", cacheDir)
                    output = file
                    file.writeBytes(BitmapStudioProcessor.compressToJpegBytes(piece, 90))
                    check(file.length() > 0L)
                    piece
                }
                if (revision == cropRevision && capturedFrame === frame) {
                    croppedCircleBitmap = crop
                    croppedCircleFile = output
                    output = null
                    statusHint = if (sel.combinedText.isBlank()) {
                        "لم يظهر نص كامل قابل للاستخراج داخل الرسم. ابحث بالصورة أو اكتب استعلامك."
                    } else "راجع الجزء المحدد قبل البحث."
                } else {
                    crop.recycle()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                if (revision == cropRevision) statusHint = "تعذّر تجهيز الصورة. يمكنك البحث بالنص."
            } finally {
                output?.delete()
                if (revision == cropRevision) isCropping = false
            }
        }
    }

    private fun runTranslateSelection(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        activeActionJob?.cancel()
        val container = (application as PrivaGptApplication).container
        val targetLang = container.keyStore.targetSubtitleLanguage.ifBlank { "Auto" }
        isWorking = true
        resultText = ""
        activeActionJob = scope.launch(Dispatchers.IO) {
            try {
                val profile = container.refreshHardwareProfile()
                val translated = FastTranslationRouter.translateFast(
                    text = clean,
                    targetLanguage = targetLang,
                    autoFlipSameLang = true,
                    fallbackOrchestrator = container.orchestrator,
                    profile = profile
                )
                withContext(Dispatchers.Main) {
                    val valid = translated.isNotBlank() && !translated.trim().equals(clean, ignoreCase = true) &&
                        !Regex("^\\[[a-z]{2,3}(-[A-Za-z]{2,4})?]").containsMatchIn(translated.trim())
                    resultText = if (valid) translated else ""
                    statusHint = if (valid) "تمت الترجمة" else "لم تتوفر ترجمة جديدة لهذا النص."
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    statusHint = "تعذرت الترجمة — تحقق من الاتصال"
                }
            } finally {
                withContext(Dispatchers.Main) { isWorking = false }
            }
        }
    }

    private fun runAiExplainSelection(
        question: String,
        useImage: Boolean,
        confirmedApproval: PendingVisionApproval? = null
    ) {
        val container = (application as PrivaGptApplication).container
        pendingVisionApproval = null
        if (PrivacyFirewall.isBlocked()) {
            statusHint = "الوضع المحلي فقط يمنع إرسال الطلب للسحابة • Local-only mode blocks cloud upload."
            return
        }
        val cropFile = if (useImage) croppedCircleFile?.takeIf { it.isFile && it.length() > 0L } else null
        val currentSelectionId = cropRevision
        // Accessibility labels can change independently of the pixels. Do not mix them into vision requests.
        val selectionText = if (useImage) "" else summary?.combinedText.orEmpty().trim()
        val effectiveQuestion = question.trim()
            .takeUnless { it == summary?.combinedText || (useImage && it == summary?.topSearchQuery) }
            .orEmpty()
        if (useImage && (isCropping || cropFile == null)) {
            statusHint = "لا توجد صورة جاهزة. أعد تحديد الجزء أولاً."
            return
        }
        if (cropFile == null && selectionText.isBlank() && question.isBlank()) {
            statusHint = "لم ألتقط صورة أو نصًا من التحديد. أعد المحاولة."
            return
        }
        val activeMode = container.keyStore.activeAiMode
        val cloudBaseUrl = container.keyStore.apiBaseUrl.trim()
        val resolvedVisionModel = container.keyStore.cloudModelForRole(ModelRole.VISION, cloudBaseUrl)
            .ifBlank { container.keyStore.apiModel.trim() }
        val isLanCloud = com.privagpt.mobile.ai.provider.ProviderErrorClassifier.isLocalOrLanUrl(cloudBaseUrl)
        val cloudReadyForVision = cloudBaseUrl.isNotBlank() &&
            resolvedVisionModel.isNotBlank() &&
            (isLanCloud || container.keyStore.hasApiKeyForUrl(cloudBaseUrl))
        // When user explicitly taps "اسأل عن الصورة", allow routing to their configured Cloud Vision provider
        // AFTER explicit confirmation even if global chat mode was set to LOCAL_GGUF.
        val gateMode = if (cropFile != null && activeMode == PreferredAiMode.LOCAL_GGUF && cloudReadyForVision) {
            PreferredAiMode.HYBRID_LOCAL_CLOUD
        } else {
            activeMode
        }
        val visionPlan = evaluateCircleVisionPrivacyGate(
            useImage = cropFile != null,
            activeMode = gateMode,
            localOnlyBlocked = PrivacyFirewall.isBlocked(),
            cloudBaseUrl = cloudBaseUrl,
            visionModel = resolvedVisionModel,
            approved = confirmedApproval,
            currentSelectionId = currentSelectionId
        )
        when (visionPlan.decision) {
            CircleVisionDecision.BLOCK_LOCAL_ONLY -> {
                val msg = "الوضع المحلي فقط يمنع إرسال الصورة للسحابة • أوقف وضع «محلي فقط» لتحليل الصور سحابيًا."
                statusHint = msg
                resultText = msg
                return
            }
            CircleVisionDecision.REQUIRE_CLOUD_CONFIRMATION -> {
                if (!cloudReadyForVision) {
                    val msg = "لتحليل الصور بالذكاء الاصطناعي، اضبط مزوّد الذكاء الأونلاين (الرابط والمفتاح والنموذج) في إعدادات التطبيق أولاً."
                    statusHint = msg
                    resultText = msg
                    return
                }
                val host = runCatching { java.net.URI(cloudBaseUrl).host }.getOrNull().orEmpty().ifBlank { cloudBaseUrl }
                pendingVisionApproval = PendingVisionApproval(
                    question = question,
                    cloudHost = host,
                    cloudBaseUrl = cloudBaseUrl,
                    visionModel = resolvedVisionModel.ifBlank { "—" },
                    selectionId = currentSelectionId
                )
                statusHint = "أكّد إرسال القصاصة إلى $host ($resolvedVisionModel)"
                return
            }
            CircleVisionDecision.ALLOW_LOCAL,
            CircleVisionDecision.ALLOW_CLOUD_PINNED -> Unit
        }
        val mode = visionPlan.effectiveMode

        activeActionJob?.cancel()
        isWorking = true
        resultText = ""
        activeActionJob = scope.launch(Dispatchers.IO) {
            try {
                val profile = container.refreshHardwareProfile()
                val supportsVision = cropFile == null ||
                    (mode == PreferredAiMode.CLOUD_OPENAI && cloudReadyForVision && container.orchestrator.supportsRoleVision(profile))
                if (!supportsVision) {
                    withContext(Dispatchers.Main) {
                        val msg = "تحليل الصور يتطلب ضبط مزوّد ذكاء أونلاين يدعم الرؤية (مثل Gemini أو GPT-4o أو Qwen-VL) في إعدادات المحرك."
                        statusHint = msg
                        resultText = msg
                    }
                    return@launch
                }
                val prompt = buildString {
                    if (cropFile != null) {
                        if (effectiveQuestion.isNotBlank()) {
                            append(effectiveQuestion)
                        } else {
                            append("اشرح ما يظهر في صورة الجزء المحدد من الشاشة بوضوح وإيجاز.")
                        }
                    } else if (selectionText.isNotBlank()) {
                        append("اشرح النص المحدد من الشاشة بإيجاز.\nالنص المستخرج: ").append(selectionText)
                        if (effectiveQuestion.isNotBlank()) append("\nسؤال المستخدم: ").append(effectiveQuestion)
                    } else {
                        append(question.trim().ifBlank { "أجب عن السؤال بإيجاز." })
                    }
                }
                val sb = StringBuilder()
                var failure: String? = null
                var completed = false
                withTimeout(25_000L) {
                    container.orchestrator.runPrompt(
                        userPrompt = prompt,
                        profile = profile,
                        screenSnapshot = null,
                        includeRag = false,
                        includeTools = false,
                        screenshotFile = cropFile,
                        modeOverride = mode,
                        modelRole = if (cropFile != null) ModelRole.VISION else null,
                        expectedCloudBaseUrl = visionPlan.expectedCloudBaseUrl,
                        expectedCloudModel = visionPlan.expectedCloudModel
                    ).collect { ev ->
                        when (ev) {
                            is AiStreamEvent.Token -> {
                                sb.append(ev.delta)
                                withContext(Dispatchers.Main) { resultText = sb.toString() }
                            }
                            is AiStreamEvent.Completed -> {
                                completed = true
                                if (ev.fullText.isNotBlank()) {
                                    sb.clear(); sb.append(ev.fullText)
                                    withContext(Dispatchers.Main) { resultText = sb.toString().trim() }
                                }
                            }
                            is AiStreamEvent.Error -> { failure = ev.message }
                            is AiStreamEvent.ToolCallsDetected -> Unit
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    statusHint = if (completed && failure == null && sb.isNotBlank()) "✨ تم التحليل ✓" else "لم يكتمل التحليل."
                    failure?.let { resultText = it }
                }
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                withContext(Dispatchers.Main) { statusHint = "انتهت مهلة التحليل." }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    statusHint = "تعذّر إكمال التحليل."
                }
            } finally {
                withContext(Dispatchers.Main) { isWorking = false }
            }
        }
    }

    private fun openTextSearch(query: String, provider: CircleSearchProvider) {
        when (dispatchCircleTextSearch(this, query, provider)) {
            CircleTextSearchOutcome.Empty -> Unit
            CircleTextSearchOutcome.TooLong -> statusHint = "النص أطول من رابط البحث. اختصره أو انسخ التحديد كاملًا."
            CircleTextSearchOutcome.Opened -> closeSelection()
            CircleTextSearchOutcome.Unavailable -> statusHint = "تعذّر فتح البحث. تأكد من وجود تطبيق البحث أو متصفح."
        }
    }

    private fun canReceiveImage(target: String): Boolean = runCatching {
        Intent(Intent.ACTION_SEND).setType("image/jpeg").setPackage(target)
            .resolveActivity(packageManager) != null
    }.getOrDefault(false)

    private fun clearExpiredCropShares() {
        val now = System.currentTimeMillis()
        File(cacheDir, CIRCLE_SHARE_DIR).listFiles().orEmpty().forEach { f ->
            if (f.name.startsWith("circle-") && now - f.lastModified() >= CROP_SHARE_RETENTION_MS) {
                f.delete()
            }
        }
    }

    private fun shareSelectedCrop(targetPackage: String? = null) {
        if (PrivacyFirewall.deny("external_image_share")) return
        val crop = croppedCircleFile?.takeIf { it.isFile && it.length() > 0L } ?: return
        val revision = cropRevision
        activeActionJob?.cancel()
        isWorking = true
        activeActionJob = scope.launch {
            var exported: File? = null
            var shared = false
            try {
                val copy = withContext(Dispatchers.IO) {
                    // The bubble may stay active across many selections without a service restart.
                    clearExpiredCropShares()
                    val dir = File(cacheDir, CIRCLE_SHARE_DIR).apply { mkdirs() }
                    val file = File.createTempFile("circle-", ".jpg", dir)
                    exported = file
                    crop.inputStream().use { input -> file.outputStream().use { output -> input.copyTo(output) } }
                    file
                }
                if (cropRevision != revision || croppedCircleFile != crop) return@launch
                val uri = FileProvider.getUriForFile(this@CircleToSearchOverlayService, "$packageName.circlecrop", copy)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("Circle crop", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (targetPackage != null) {
                    if (targetPackage in listOf(GOOGLE_LENS_PACKAGE, GOOGLE_APP_PACKAGE) && canReceiveImage(targetPackage)) {
                        send.setPackage(targetPackage)
                        shared = runCatching { startActivity(send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                    }
                    if (!shared) {
                        googleImageTarget = null
                        statusHint = "لم يستقبل تطبيق Google الصورة. استخدم خيار مشاركة القصاصة لاختيار تطبيق آخر."
                    }
                } else {
                    val chooser = Intent.createChooser(send, "مشاركة الجزء المقصوص فقط")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(chooser)
                    shared = true
                }
                if (shared) closeSelection()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                statusHint = "تعذّرت مشاركة القصاصة."
            } finally {
                // The receiving app may open the URI only after this service has stopped.
                if (!shared) exported?.delete()
                if (cropRevision == revision) isWorking = false
            }
        }
    }

    private fun attachOverlay() {
        val wm = checkNotNull(windowManager)

        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        val owner = OverlayComposeLifecycleOwner()
        val root = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) closeSelection()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            visibility = View.GONE
            isFocusableInTouchMode = true
        }
        val view = ComposeView(this).apply {
            setContent {
                PrivaGptTheme {
                    val reduceMotion = LocalReducedMotion.current || !ValueAnimator.areAnimatorsEnabled()
                    val sheetMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.55f).coerceIn(160f, 520f).dp
                    val edgeAlpha = remember { Animatable(0f) }
                    val sheetProgress = remember { Animatable(1f) }
                    val selectionReady = activeBox != null
                    val selectionReveal = remember(selectionReady, reduceMotion) { Animatable(if (reduceMotion) 1f else 0f) }
                    LaunchedEffect(selectionReveal, selectionReady, reduceMotion) {
                        if (selectionReady && !reduceMotion) {
                            selectionReveal.animateTo(1f, tween(430, easing = FastOutSlowInEasing))
                        }
                    }
                    LaunchedEffect(phase, reduceMotion) {
                        when (phase) {
                            CircleOverlayPhase.DRAWING -> {
                                edgeAlpha.snapTo(if (reduceMotion) 0.52f else 0.92f)
                                if (!reduceMotion) edgeAlpha.animateTo(0.52f, tween(420, easing = FastOutSlowInEasing))
                            }
                            CircleOverlayPhase.RESULTS, CircleOverlayPhase.MANUAL -> {
                                sheetProgress.snapTo(if (reduceMotion) 1f else 0f)
                                if (!reduceMotion) sheetProgress.animateTo(1f, tween(185, easing = FastOutSlowInEasing))
                            }
                            else -> Unit
                        }
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { layout ->
                                    val origin = layout.localToScreen(Offset.Zero)
                                    viewport = if (origin != Offset.Unspecified && origin.x.isFinite() && origin.y.isFinite()) {
                                        Viewport(origin.x.roundToInt(), origin.y.roundToInt(), layout.size.width, layout.size.height)
                                    } else null
                                }
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        orientationLock = null,
                                        onDragStart = { down, slop, _ ->
                                            if (phase == CircleOverlayPhase.DRAWING && capturedFrame != null) {
                                                resetSelectionState()
                                                gestureViewport = viewport
                                                appendLassoPoint(down.position, minDistance = 0f)
                                                appendLassoPoint(slop.position, minDistance = 0f)
                                            }
                                        },
                                        onDragEnd = { up ->
                                            appendLassoPoint(up.position, minDistance = 0f)
                                            processLassoSelection()
                                        },
                                        onDragCancel = {
                                            strokePoints.clear()
                                            gestureViewport = null
                                        }
                                    ) { change, _ ->
                                        if (phase == CircleOverlayPhase.DRAWING && capturedFrame != null) {
                                            change.consume()
                                            appendLassoPoint(change.position)
                                        }
                                    }
                                }
                        ) {
                            val currentViewport = viewport
                            val finalPoints = selectionDisplayPath
                            val displayStroke = if (finalPoints != null && currentViewport != null) {
                                finalPoints.map { LassoPoint(it.x - currentViewport.x, it.y - currentViewport.y) }
                            } else strokePoints
                            drawCircleLasso(
                                frame = capturedFrame?.presentation,
                                viewportBounds = viewport?.bounds,
                                isDrawing = phase == CircleOverlayPhase.DRAWING,
                                edgeAlpha = edgeAlpha.value,
                                strokePoints = displayStroke,
                                hasSelection = activeBox != null,
                                selectionReveal = selectionReveal.value,
                            )
                        }

                        // A compact status never opens the result panel before a valid selection.
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            shadowElevation = 5.dp,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 34.dp, start = 12.dp, end = 12.dp)
                        ) {
                            Column(Modifier.padding(start = 12.dp, end = 4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = statusHint,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    IconButton(onClick = ::closeSelection, modifier = Modifier.size(44.dp)) {
                                        Icon(Icons.Default.Close, contentDescription = "إغلاق", modifier = Modifier.size(17.dp))
                                    }
                                }
                                if (phase == CircleOverlayPhase.UNAVAILABLE) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(onClick = {
                                            if (needsAccessibility) openAccessibilitySettings()
                                            else captureUnderlyingScreenAndFrame()
                                        }) {
                                            Text(if (needsAccessibility) "إعدادات إمكانية الوصول" else "حاول مجددًا",
                                                style = MaterialTheme.typography.labelSmall)
                                        }
                                        TextButton(onClick = {
                                            resetSelectionState()
                                            phase = CircleOverlayPhase.MANUAL
                                            statusHint = "اكتب عبارة البحث"
                                        }) {
                                            Text("بحث يدوي", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }

                        // The branch removes the sheet synchronously on redraw (no exit animation/input occlusion).
                        if (phase.showsSheet) {
                            val sel = summary
                            Surface(
                                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                                shadowElevation = 14.dp,
                                color = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .graphicsLayer {
                                        val t = if (reduceMotion) 1f else sheetProgress.value
                                        alpha = 0.70f + 0.30f * t
                                        translationY = (1f - t) * 30.dp.toPx()
                                    }
                                    .fillMaxWidth()
                                    .imePadding()
                                    .navigationBarsPadding()
                                    .heightIn(max = sheetMaxHeight)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        modifier = Modifier.align(Alignment.CenterHorizontally).size(width = 34.dp, height = 4.dp)
                                    ) {}
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if ((sel?.matchedNodeCount ?: 0) > 0) {
                                                "⭕ المحدد (${sel?.matchedNodeCount})"
                                            } else {
                                                if (capturedFrame != null) "تحديد بصري" else "بحث يدوي"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedButton(
                                                modifier = Modifier.height(28.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                                onClick = ::redrawSelection
                                            ) {
                                                Text(if (capturedFrame == null) "أعد الالتقاط" else "ارسم من جديد", style = MaterialTheme.typography.labelSmall)
                                            }
                                            IconButton(
                                                modifier = Modifier.size(28.dp),
                                                onClick = ::closeSelection
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }

                                    croppedCircleBitmap?.let { bmp ->
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "الجزء المحدد داخل المسار",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(100.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color.Black.copy(alpha = 0.35f))
                                        )
                                    }

                                    if (sel != null && sel.candidateChips.size > 1) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            sel.candidateChips.forEach { chipText ->
                                                FilterChip(
                                                    selected = editableQuery.trim().equals(chipText, ignoreCase = true),
                                                    onClick = { editableQuery = chipText },
                                                    label = {
                                                        Text(chipText.take(26), maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    pendingVisionApproval?.let { approval ->
                                        Card(
                                            colors = CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "إرسال القصاصة المحددة مع سؤالك إلى ${approval.cloudHost} (${approval.visionModel})؟",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        enabled = !isWorking,
                                                        onClick = {
                                                            pendingVisionApproval = null
                                                            runAiExplainSelection(
                                                                question = approval.question,
                                                                useImage = true,
                                                                confirmedApproval = approval
                                                            )
                                                        }
                                                    ) { Text("تأكيد وإرسال الصورة") }
                                                    TextButton(
                                                        onClick = { pendingVisionApproval = null }
                                                    ) { Text("إلغاء") }
                                                }
                                            }
                                        }
                                    }

                                    if (isWorking) {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }

                                    if (resultText.isNotBlank()) {
                                        Card(colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )) {
                                            Text(
                                                text = resultText,
                                                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = editableQuery,
                                            onValueChange = { editableQuery = it },
                                            label = {
                                                Text(
                                                    if (croppedCircleFile != null) "النص المحدّد أو اكتب سؤالك عن الصورة"
                                                    else "النص المحدّد أو سؤال تكتبه",
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            },
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                            keyboardActions = KeyboardActions(
                                                onSend = {
                                                    if (!isCropping && !isWorking) {
                                                        runAiExplainSelection(editableQuery, useImage = croppedCircleFile != null)
                                                    }
                                                }
                                            ),
                                            minLines = 1,
                                            maxLines = 3,
                                            modifier = Modifier.weight(1f)
                                        )
                                        FilledIconButton(
                                            enabled = !isCropping && !isWorking && (croppedCircleFile != null || editableQuery.isNotBlank()),
                                            onClick = {
                                                runAiExplainSelection(editableQuery, useImage = croppedCircleFile != null)
                                            }
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.Send,
                                                contentDescription = "إرسال مع الصورة"
                                            )
                                        }
                                    }

                                    val activeText = editableQuery.trim()
                                    val completeSelection = sel?.combinedText.orEmpty()
                                    Text("اسأل الذكاء الاصطناعي", style = MaterialTheme.typography.titleSmall)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            modifier = Modifier.weight(1f),
                                            enabled = !isCropping && !isWorking && croppedCircleFile != null,
                                            onClick = { runAiExplainSelection(editableQuery, useImage = true) }
                                        ) { Text("اسأل عن الصورة", style = MaterialTheme.typography.labelMedium) }
                                        FilledTonalButton(
                                            modifier = Modifier.weight(1f),
                                            enabled = !isWorking && activeText.isNotBlank(),
                                            onClick = { runAiExplainSelection(editableQuery, useImage = false) }
                                        ) { Text("اسأل عن النص فقط", style = MaterialTheme.typography.labelMedium) }
                                    }

                                    Text("بحث بالنص", style = MaterialTheme.typography.titleSmall)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            modifier = Modifier.weight(1f),
                                            enabled = activeText.isNotBlank(),
                                            onClick = { openTextSearch(activeText, CircleSearchProvider.GOOGLE) }
                                        ) { Text("Google") }
                                        OutlinedButton(
                                            modifier = Modifier.weight(1f),
                                            enabled = activeText.isNotBlank(),
                                            onClick = { openTextSearch(activeText, CircleSearchProvider.BING) }
                                        ) { Text("Bing") }
                                    }
                                    if (croppedCircleFile != null) {
                                        Text("بحث ومشاركة الصورة", style = MaterialTheme.typography.titleSmall)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            googleImageTarget?.let { target ->
                                                OutlinedButton(enabled = !isWorking, onClick = { shareSelectedCrop(target) }) {
                                                    Text(if (target == GOOGLE_LENS_PACKAGE) "Google Lens" else "مشاركة مع Google")
                                                }
                                            }
                                            OutlinedButton(enabled = !isWorking, onClick = { shareSelectedCrop() }) {
                                                Text("مشاركة القصاصة")
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        AssistChip(
                                            enabled = !isWorking && (completeSelection.isNotBlank() || activeText.isNotBlank()),
                                            onClick = { runTranslateSelection(completeSelection.ifBlank { activeText }) },
                                            label = { Text("ترجمة") }
                                        )
                                        AssistChip(
                                            enabled = completeSelection.isNotBlank() || activeText.isNotBlank(),
                                            onClick = {
                                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("Circle Search", completeSelection.ifBlank { activeText }))
                                                statusHint = "تم نسخ النص كاملًا"
                                            },
                                            label = { Text("نسخ النص كاملًا") }
                                        )
                                    }

                                }
                            }
                        }
                    }
                }
            }
        }

        root.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        owner.attachTo(root)
        overlayView = root
        lifecycleOwner = owner
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                    view.findOnBackInvokedDispatcher()?.let { dispatcher ->
                        val callback = OnBackInvokedCallback { closeSelection() }
                        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
                        unregisterBack = { dispatcher.unregisterOnBackInvokedCallback(callback) }
                    }
                }

                override fun onViewDetachedFromWindow(view: View) {
                    unregisterBack?.invoke()
                    unregisterBack = null
                }
            })
        }
        wm.addView(root, params)
    }

    override fun onDestroy() {
        _isRunning.value = false
        permissionWatcher?.let { runCatching { it.stopWatchingMode(overlayPermissionChanged) } }
        permissionWatcher = null
        captureJob?.cancel()
        activeActionJob?.cancel()
        cropRevision++
        croppedCircleFile?.delete()
        croppedCircleBitmap = null
        capturedFrame = null
        cropJob?.cancel()
        bubble?.hide()
        bubble = null
        detachOverlay()
        scope.cancel()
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
        val openApp = PendingIntent.getActivity(this, 420, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this,
            421,
            Intent(this, CircleToSearchOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("PrivaGPT دائرة البحث")
            .setContentText("ارسم دائرة حول أي عنصر أو نص على الشاشة")
            .setContentIntent(openApp)
            .addAction(0, "إغلاق", stop)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_START = "com.privagpt.mobile.START_CIRCLE_SEARCH"
        private const val ACTION_BUBBLE = "com.privagpt.mobile.START_CIRCLE_BUBBLE"
        const val ACTION_STOP = "com.privagpt.mobile.STOP_CIRCLE_SEARCH"
        private const val CHANNEL_ID = "privagpt_active_services"
        private const val NOTIF_ID = 4105
        private const val GOOGLE_APP_PACKAGE = "com.google.android.googlequicksearchbox"
        private const val GOOGLE_LENS_PACKAGE = "com.google.ar.lens"
        private const val CIRCLE_SHARE_DIR = "circle-share"
        private const val CROP_SHARE_RETENTION_MS = 30L * 60L * 1000L

        private val _isRunning = MutableStateFlow(false)
        val isRunning = _isRunning.asStateFlow()

        fun start(context: Context) = launch(context, ACTION_START)

        fun showBubble(context: Context) = launch(context, ACTION_BUBBLE)

        private fun launch(context: Context, serviceAction: String) {
            context.startForegroundService(
                Intent(context, CircleToSearchOverlayService::class.java).apply {
                    action = serviceAction
                }
            )
            val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
                .filterIsInstance<Activity>()
                .firstOrNull()
            if (activity != null && activity !is CircleSearchEntryActivity && Settings.canDrawOverlays(activity)) {
                activity.moveTaskToBack(true)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, CircleToSearchOverlayService::class.java).apply {
                    action = ACTION_STOP
                }
            )
        }
    }
}
