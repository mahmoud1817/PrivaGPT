package com.privagpt.mobile.features.magicportal

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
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
import com.privagpt.mobile.features.writing.ProcessTextActivity
import com.privagpt.mobile.features.writing.WritingTransformAction
import com.privagpt.mobile.ui.theme.AppLocale

/**
 * Instant Floating Tooltip capsule bar over selected text using [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY].
 * Bypasses Android's buried "⋮ More" overflow menu with one-tap pills:
 * Translate • Rewrite • Summarize • Ask AI + Close,
 * while strictly failing closed for protected/sensitive apps, password/sensitive views, and null/unknown packages.
 */
object FloatingSmartPortalRail {

    private const val PREF_AUTO_RAIL = "smart_portal_auto_rail_enabled"
    private const val AUTO_DISMISS_MS = 7_500L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var attachedView: View? = null
    private var attachedWm: WindowManager? = null
    private var dismissRunnable: Runnable? = null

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

    fun onAccessibilityEvent(
        service: AccessibilityService,
        event: AccessibilityEvent,
        customBlockedPackages: Set<String>
    ) {
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg != service.packageName) dismiss()
            return
        }
        if (type != AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) return
        if (!isEnabled(service)) {
            dismiss()
            return
        }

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
            val selected = extractSafeSelectedText(event, source)
            if (selected.isNullOrBlank()) {
                dismiss()
                return
            }
            val anchorY = computeAnchorTopPx(service, source)
            mainHandler.post {
                showTooltip(service, selected, anchorY)
            }
        } finally {
            @Suppress("DEPRECATION")
            runCatching { source?.recycle() }
        }
    }

    private fun extractSafeSelectedText(event: AccessibilityEvent, node: AccessibilityNodeInfo?): String? {
        if (event.isPassword) return null
        if (node != null) {
            if (node.isPassword) return null
            if (android.os.Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive) return null
            val inputType = node.inputType
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            ) return null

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

    private fun computeAnchorTopPx(context: Context, node: AccessibilityNodeInfo?): Int {
        val dm = context.resources.displayMetrics
        val defaultY = (dm.heightPixels * 0.14f).toInt()
        if (node == null) return defaultY
        val rect = android.graphics.Rect()
        runCatching { node.getBoundsInScreen(rect) }
        if (rect.isEmpty) return defaultY
        val above = rect.top - dp(context, 64)
        return if (above >= dp(context, 48)) above
        else (rect.bottom + dp(context, 12)).coerceIn(dp(context, 48), (dm.heightPixels * 0.72f).toInt())
    }

    private fun launchQuickAction(service: AccessibilityService, selectedText: String, action: WritingTransformAction) {
        runCatching {
            service.startActivity(
                Intent(service, ProcessTextActivity::class.java).apply {
                    this.action = Intent.ACTION_PROCESS_TEXT
                    type = "text/plain"
                    putExtra(Intent.EXTRA_PROCESS_TEXT, selectedText)
                    putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
                    putExtra(ProcessTextActivity.EXTRA_AUTO_ACTION, action.name)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
        }
    }

    private fun showTooltip(service: AccessibilityService, selectedText: String, yPx: Int) {
        dismissInternal()
        val analysis = MagicPortalEngine.analyze(selectedText)
        if (analysis.isSensitive) return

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

        val maxWidth = (service.resources.displayMetrics.widthPixels * 0.94f).toInt()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = yPx
            width = WindowManager.LayoutParams.WRAP_CONTENT
        }
        shell.layoutParams = WindowManager.LayoutParams().apply { width = maxWidth }

        runCatching {
            wm.addView(shell, params)
            attachedView = shell
            attachedWm = wm
            val autoHide = Runnable { dismissInternal() }
            dismissRunnable = autoHide
            mainHandler.postDelayed(autoHide, AUTO_DISMISS_MS)
        }
    }

    fun dismiss() {
        mainHandler.post { dismissInternal() }
    }

    private fun dismissInternal() {
        dismissRunnable?.let { mainHandler.removeCallbacks(it) }
        dismissRunnable = null
        val v = attachedView
        val wm = attachedWm
        attachedView = null
        attachedWm = null
        if (v != null && wm != null) {
            runCatching { wm.removeViewImmediate(v) }
        }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()
}
