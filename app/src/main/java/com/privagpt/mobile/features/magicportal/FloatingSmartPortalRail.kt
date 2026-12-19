package com.privagpt.mobile.features.magicportal

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.writing.ProcessTextActivity
import com.privagpt.mobile.features.writing.WritingTransformAction
import com.privagpt.mobile.ui.theme.AppLocale

/**
 * Instant Floating Tooltip capsule bar over selected or copied text using
 * [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY].
 * Bypasses Android's buried "⋮ More" overflow menu — including over browsers (Chrome/Firefox/WebViews)
 * via two fail-closed paths:
 *  (a) Accessibility text selection events (`TYPE_VIEW_TEXT_SELECTION_CHANGED`).
 *  (b) Instant Copy trigger (`OnPrimaryClipChangedListener` + browser Copy click/toast events).
 * Strictly fails closed for banking/protected apps, password/sensitive views, sensitive clipboard items,
 * and null/empty/unknown package names.
 */
object FloatingSmartPortalRail {

    private const val TAG = "FloatingSmartPortalRail"
    private const val PREF_AUTO_RAIL = "smart_portal_auto_rail_enabled"
    private const val PREF_COPY_TRIGGER = "smart_portal_copy_trigger_enabled"
    private const val AUTO_DISMISS_MS = 7_500L
    private const val COPY_DEBOUNCE_MS = 1_400L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var attachedView: View? = null
    private var attachedWm: WindowManager? = null
    private var dismissRunnable: Runnable? = null
    private var pendingCopyRunnable: Runnable? = null
    private var lastCopyTriggerElapsedMs: Long = 0L
    private var lastTriggeredClip: String? = null
    private var activeTooltipPackage: String? = null
    private var pendingCopyPackage: String? = null

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
            .getBoolean(PREF_AUTO_RAIL, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREF_AUTO_RAIL, enabled)
            .apply()
        if (!enabled) dismiss()
    }

    fun isCopyTriggerEnabled(context: Context): Boolean =
        context.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
            .getBoolean(PREF_COPY_TRIGGER, true)

    fun setCopyTriggerEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREF_COPY_TRIGGER, enabled)
            .apply()
        if (!enabled) cancelPendingCopyTrigger()
    }

    /** Fail-closed package gate: rejects null, empty, unknown, own app, SystemUI, and protected/banking apps. */
    internal fun shouldAllowTooltipForPackage(
        pkg: String?,
        ownPackage: String,
        customBlockedPackages: Set<String>
    ): Boolean {
        val clean = pkg?.trim().orEmpty()
        if (clean.isEmpty()) return false
        if (clean.equals("unknown", ignoreCase = true)) return false
        if (clean == ownPackage || clean == "com.android.systemui" || clean == "android") return false
        if (PrivacyRedactor.isSensitivePackage(clean, customBlockedPackages)) return false
        return true
    }

    /** Recognizes explicit "Copy" button labels in browser/OS selection bars (Chrome, Firefox, WebViews). */
    internal fun isCopyActionLabel(label: CharSequence?): Boolean {
        val normalized = label?.toString()?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty() || normalized.length > 32) return false
        return normalized == "copy" ||
            normalized == "copy text" ||
            normalized == "نسخ" ||
            normalized == "نسخ النص" ||
            normalized == "copier" ||
            normalized == "kopieren" ||
            normalized == "copiar"
    }

    /** Recognizes clipboard confirmation announcements/toasts from browsers or OS. */
    internal fun isCopyConfirmationAnnouncement(text: CharSequence?): Boolean {
        val normalized = text?.toString()?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty() || normalized.length > 80) return false
        return normalized.contains("copied") ||
            normalized.contains("تم النسخ") ||
            normalized.contains("تم نسخ") ||
            normalized.contains("نُسخ")
    }

    /** Pure policy check for clipboard payload safety before showing the tooltip. */
    internal fun isSafeClipboardPayload(
        foregroundPkg: String?,
        ownPackage: String,
        customBlockedPackages: Set<String>,
        isClipboardFlaggedSensitive: Boolean,
        isFocusedNodeSensitive: Boolean,
        clipText: String?
    ): Boolean {
        if (!shouldAllowTooltipForPackage(foregroundPkg, ownPackage, customBlockedPackages)) return false
        if (isClipboardFlaggedSensitive || isFocusedNodeSensitive) return false
        if (clipText != null) {
            val trimmed = clipText.trim()
            if (trimmed.length < 2) return false
            if (MagicPortalEngine.analyze(trimmed, isClipboardFlaggedSensitive = false).isSensitive) return false
        }
        return true
    }

    internal fun hasNonEmptySelectionRange(
        fromIndex: Int,
        toIndex: Int,
        nodeSelectionStart: Int,
        nodeSelectionEnd: Int
    ): Boolean {
        if (fromIndex >= 0 && toIndex > fromIndex) return true
        if (nodeSelectionStart >= 0 && nodeSelectionEnd >= 0 && nodeSelectionStart != nodeSelectionEnd) return true
        return false
    }

    fun onAccessibilityEvent(
        service: AccessibilityService,
        event: AccessibilityEvent,
        customBlockedPackages: Set<String>,
        foregroundPackageProvider: () -> String? = { event.packageName?.toString() }
    ) {
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()?.trim().orEmpty()
            val blockedOrUnknown = pkg.isEmpty() ||
                pkg.equals("unknown", ignoreCase = true) ||
                PrivacyRedactor.isSensitivePackage(pkg, customBlockedPackages)
            val sameAppPopupTransition = !blockedOrUnknown &&
                pkg != service.packageName &&
                (pkg == activeTooltipPackage || pkg == pendingCopyPackage)
            if (!sameAppPopupTransition && pkg != service.packageName) {
                cancelPendingCopyTrigger()
                dismiss()
            }
            return
        }
        if (!isEnabled(service)) {
            cancelPendingCopyTrigger()
            dismiss()
            return
        }

        // Path (a): Direct text selection event (standard Android EditText / TextView / Browser WebView)
        if (type == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
            val eventPkg = event.packageName?.toString()
            if (!shouldAllowTooltipForPackage(eventPkg, service.packageName, customBlockedPackages)) {
                dismiss()
                return
            }
            val source = runCatching { event.source }.getOrNull()
            try {
                val nodePkg = source?.packageName?.toString()
                if (nodePkg != null && !shouldAllowTooltipForPackage(nodePkg, service.packageName, customBlockedPackages)) {
                    dismiss()
                    return
                }
                if (event.isPassword || (source != null && isSensitiveNode(source)) || hasSensitiveFocusedNode(service)) {
                    dismiss()
                    return
                }
                val selected = extractSafeSelectedText(event, source)
                val hasRange = hasNonEmptySelectionRange(
                    fromIndex = event.fromIndex,
                    toIndex = event.toIndex,
                    nodeSelectionStart = source?.textSelectionStart ?: -1,
                    nodeSelectionEnd = source?.textSelectionEnd ?: -1
                )
                if (selected.isNullOrBlank() && !hasRange) {
                    dismiss()
                    return
                }
                val anchorY = computeAnchorTopPx(service, source)
                val safePkg = nodePkg?.takeIf { it.isNotBlank() } ?: eventPkg
                mainHandler.post {
                    showTooltip(service, selected, anchorY, safePkg)
                }
            } finally {
                @Suppress("DEPRECATION")
                runCatching { source?.recycle() }
            }
            return
        }

        // Path (b): Instant Copy trigger over browsers (Chrome/Firefox/WebViews) & non-sensitive apps
        if (!isCopyTriggerEnabled(service)) return

        var isCopyClick = false
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            isCopyClick = isCopyActionLabel(event.contentDescription) ||
                event.text.orEmpty().any { isCopyActionLabel(it) }
            if (!isCopyClick) {
                val src = runCatching { event.source }.getOrNull()
                if (src != null) {
                    try {
                        isCopyClick = isCopyActionLabel(src.text) || isCopyActionLabel(src.contentDescription)
                    } finally {
                        @Suppress("DEPRECATION")
                        runCatching { src.recycle() }
                    }
                }
            }
        }
        val isCopyToast = (type == AccessibilityEvent.TYPE_ANNOUNCEMENT ||
            type == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) &&
            event.text.orEmpty().any { isCopyConfirmationAnnouncement(it) }

        if (!isCopyClick && !isCopyToast) return

        val candidatePkg = event.packageName?.toString()?.trim().orEmpty()
        val resolvedPkg = if (candidatePkg.isEmpty() || candidatePkg == "com.android.systemui" || candidatePkg == "android") {
            foregroundPackageProvider()
        } else {
            candidatePkg
        }
        if (!shouldAllowTooltipForPackage(resolvedPkg, service.packageName, customBlockedPackages)) {
            dismiss()
            return
        }
        if (hasSensitiveFocusedNode(service)) {
            dismiss()
            return
        }
        val anchorY = computeDefaultBrowserAnchorPx(service)
        scheduleCopyTooltip(service, resolvedPkg, customBlockedPackages, anchorY, delayMs = if (isCopyClick) 140L else 60L)
    }

    /** Called by [PrivaAccessibilityService]'s clipboard listener when a copy occurs. */
    fun onClipboardChanged(
        service: AccessibilityService,
        foregroundPkg: String?,
        customBlockedPackages: Set<String>
    ) {
        if (!isEnabled(service) || !isCopyTriggerEnabled(service)) return
        if (!shouldAllowTooltipForPackage(foregroundPkg, service.packageName, customBlockedPackages)) {
            dismiss()
            return
        }
        if (hasSensitiveFocusedNode(service)) {
            dismiss()
            return
        }
        val anchorY = computeDefaultBrowserAnchorPx(service)
        scheduleCopyTooltip(service, foregroundPkg, customBlockedPackages, anchorY, delayMs = 60L)
    }

    private fun scheduleCopyTooltip(
        service: AccessibilityService,
        foregroundPkg: String?,
        customBlockedPackages: Set<String>,
        anchorY: Int,
        delayMs: Long
    ) {
        cancelPendingCopyTrigger()
        pendingCopyPackage = foregroundPkg
        val runnable = Runnable {
            pendingCopyRunnable = null
            pendingCopyPackage = null
            if (!isEnabled(service) || !isCopyTriggerEnabled(service)) return@Runnable
            if (!shouldAllowTooltipForPackage(foregroundPkg, service.packageName, customBlockedPackages)) {
                dismissInternal()
                return@Runnable
            }
            if (hasSensitiveFocusedNode(service)) {
                dismissInternal()
                return@Runnable
            }

            val cm = service.getSystemService(ClipboardManager::class.java)
            val clip = runCatching { cm?.primaryClip }.getOrNull()
            val clipSensitive = clip != null && PrivacyRedactor.isClipboardMarkedSensitive(clip)
            val clipText = if (clip != null && clip.itemCount > 0 && !clipSensitive) {
                SmartPortalEntry.limit(clip.getItemAt(0)?.coerceToText(service)?.toString().orEmpty().trim())
                    .takeIf { it.isNotBlank() }
            } else null

            if (!isSafeClipboardPayload(
                    foregroundPkg = foregroundPkg,
                    ownPackage = service.packageName,
                    customBlockedPackages = customBlockedPackages,
                    isClipboardFlaggedSensitive = clipSensitive,
                    isFocusedNodeSensitive = false,
                    clipText = clipText
                )
            ) {
                dismissInternal()
                return@Runnable
            }

            val now = SystemClock.elapsedRealtime()
            val dedupKey = clipText ?: "deferred:$foregroundPkg"
            if (now - lastCopyTriggerElapsedMs < COPY_DEBOUNCE_MS && lastTriggeredClip == dedupKey) {
                return@Runnable
            }
            lastCopyTriggerElapsedMs = now
            lastTriggeredClip = dedupKey

            // If clipText is null (Android 10-16 background clipboard gate), tooltip pills hand off
            // to focused ProcessTextActivity which safely reads & checks clipboard onWindowFocusChanged(true).
            showTooltip(service, clipText, anchorY, foregroundPkg)
        }
        pendingCopyRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelPendingCopyTrigger() {
        pendingCopyRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingCopyRunnable = null
        pendingCopyPackage = null
    }

    private fun hasSensitiveFocusedNode(service: AccessibilityService): Boolean {
        val focused = runCatching {
            service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        }.getOrNull() ?: return false
        return try {
            isSensitiveNode(focused)
        } finally {
            @Suppress("DEPRECATION")
            runCatching { focused.recycle() }
        }
    }

    private fun isSensitiveNode(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        if (android.os.Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive) return true
        val variation = node.inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }

    private fun extractSafeSelectedText(event: AccessibilityEvent, node: AccessibilityNodeInfo?): String? {
        if (event.isPassword) return null
        if (node != null) {
            if (isSensitiveNode(node)) return null

            val nodeText = node.text?.toString().orEmpty()
            val selStart = node.textSelectionStart
            val selEnd = node.textSelectionEnd
            if (nodeText.isNotEmpty() && selStart >= 0 && selEnd >= 0 && selStart != selEnd) {
                val lo = minOf(selStart, selEnd).coerceIn(0, nodeText.length)
                val hi = maxOf(selStart, selEnd).coerceIn(lo, nodeText.length)
                val sub = SmartPortalEntry.limit(nodeText.substring(lo, hi).trim())
                if (sub.length >= 2) return sub
            }
        }
        val evText = event.text?.firstOrNull()?.toString().orEmpty()
        val from = event.fromIndex
        val to = event.toIndex
        if (evText.isNotEmpty() && from >= 0 && to > from && to <= evText.length) {
            val sub = SmartPortalEntry.limit(evText.substring(from, to).trim())
            if (sub.length >= 2) return sub
        }
        return null
    }

    private fun computeDefaultBrowserAnchorPx(context: Context): Int {
        val dm = context.resources.displayMetrics
        return (dm.heightPixels * 0.14f).toInt()
    }

    private fun computeAnchorTopPx(context: Context, node: AccessibilityNodeInfo?): Int {
        val dm = context.resources.displayMetrics
        val defaultY = computeDefaultBrowserAnchorPx(context)
        if (node == null) return defaultY
        val rect = android.graphics.Rect()
        runCatching { node.getBoundsInScreen(rect) }
        if (rect.isEmpty) return defaultY
        val above = rect.top - dp(context, 64)
        return if (above >= dp(context, 48)) above
        else (rect.bottom + dp(context, 12)).coerceIn(dp(context, 48), (dm.heightPixels * 0.72f).toInt())
    }

    private fun launchQuickAction(service: AccessibilityService, selectedText: String?, action: WritingTransformAction) {
        runCatching {
            val intent = Intent(service, ProcessTextActivity::class.java).apply {
                if (!selectedText.isNullOrBlank()) {
                    this.action = Intent.ACTION_PROCESS_TEXT
                    type = "text/plain"
                    putExtra(Intent.EXTRA_PROCESS_TEXT, selectedText)
                    putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
                } else {
                    SuperToolActivity.attachInternalAuth(service, this)
                    putExtra(ProcessTextActivity.EXTRA_UNIVERSAL_WRITING, true)
                    putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                }
                putExtra(ProcessTextActivity.EXTRA_AUTO_ACTION, action.name)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            service.startActivity(intent)
        }
    }

    private fun showTooltip(service: AccessibilityService, selectedText: String?, yPx: Int, targetPkg: String? = null) {
        dismissInternal()
        if (selectedText != null) {
            val analysis = MagicPortalEngine.analyze(selectedText)
            if (analysis.isSensitive) return
        }
        if (!Settings.canDrawOverlays(service)) {
            Log.e(TAG, "Cannot display Floating Tooltip: Settings.canDrawOverlays() is false")
            return
        }

        val wm = service.getSystemService(WindowManager::class.java) ?: return
        val isAr = AppLocale.isArabic(service)

        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val padH = dp(service, 6)
            val padV = dp(service, 5)
            setPadding(padH, padV, padH, padV)
        }

        fun addPill(label: String, accentHex: String, onClick: () -> Unit) {
            val btn = TextView(service).apply {
                text = label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#F8FAFC"))
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(service, 10), dp(service, 6), dp(service, 10), dp(service, 6))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(service, 999).toFloat()
                    setColor(Color.parseColor(accentHex))
                }
                setOnClickListener {
                    dismiss()
                    onClick()
                }
            }
            row.addView(
                btn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(service, 3)
                    marginEnd = dp(service, 3)
                }
            )
        }

        // Instant Tooltip actions: Translate • Rewrite • Summarize • Ask AI • Close
        addPill(if (isAr) "🌐 ترجمة" else "🌐 Translate", "#115E59") {
            launchQuickAction(service, selectedText, WritingTransformAction.TRANSLATE_AR_EN)
        }
        addPill(if (isAr) "✏️ إعادة صياغة" else "✏️ Rewrite", "#1E3A5F") {
            launchQuickAction(service, selectedText, WritingTransformAction.FORMAL)
        }
        addPill(if (isAr) "📝 تلخيص" else "📝 Summarize", "#3B2F63") {
            launchQuickAction(service, selectedText, WritingTransformAction.SUMMARIZE)
        }
        addPill(if (isAr) "✨ اسأل AI" else "✨ Ask AI", "#0F4C81") {
            launchQuickAction(service, selectedText, WritingTransformAction.ASK_AI)
        }
        addPill("✕", "#3B1D2A") { }

        val shell = HorizontalScrollView(service).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(service, 999).toFloat()
                setColor(Color.parseColor("#F40E1726"))
                setStroke(dp(service, 1), Color.parseColor("#9910B981"))
            }
            elevation = dp(service, 12).toFloat()
            addView(row)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = yPx
            width = WindowManager.LayoutParams.WRAP_CONTENT
        }

        try {
            wm.addView(shell, params)
            attachedView = shell
            attachedWm = wm
            activeTooltipPackage = targetPkg
            val autoHide = Runnable { dismissInternal() }
            dismissRunnable = autoHide
            mainHandler.postDelayed(autoHide, AUTO_DISMISS_MS)
        } catch (t: Throwable) {
            Log.e(TAG, "WindowManager.addView failed for Floating Tooltip (TYPE_APPLICATION_OVERLAY)", t)
            attachedView = null
            attachedWm = null
            activeTooltipPackage = null
        }
    }

    fun dismiss() {
        mainHandler.post {
            cancelPendingCopyTrigger()
            dismissInternal()
        }
    }

    private fun dismissInternal() {
        dismissRunnable?.let { mainHandler.removeCallbacks(it) }
        dismissRunnable = null
        val v = attachedView
        val wm = attachedWm
        attachedView = null
        attachedWm = null
        activeTooltipPackage = null
        if (v != null && wm != null) {
            try {
                wm.removeViewImmediate(v)
            } catch (t: Throwable) {
                Log.e(TAG, "WindowManager.removeViewImmediate failed for Floating Tooltip", t)
            }
        }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()
}
