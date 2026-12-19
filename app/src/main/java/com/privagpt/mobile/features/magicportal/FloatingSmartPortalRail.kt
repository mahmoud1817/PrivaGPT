package com.privagpt.mobile.features.magicportal

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.features.writing.ProcessTextActivity
import com.privagpt.mobile.ui.theme.AppLocale

/**
 * Honor Magic Portal-inspired instant floating capsule rail using [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY].
 * Appears directly over non-sensitive apps when the user selects text—eliminating the need to hunt inside
 * Android's "More (⋮)" overflow menu—while never stealing window/IME focus or reading password/sensitive fields.
 */
object FloatingSmartPortalRail {

    private const val PREF_AUTO_RAIL = "smart_portal_auto_rail_enabled"
    private const val AUTO_DISMISS_MS = 6_500L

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

        val pkg = event.packageName?.toString()?.trim().orEmpty()
        if (pkg.isEmpty() || pkg == service.packageName || pkg == "com.android.systemui" ||
            PrivacyRedactor.isSensitivePackage(pkg, customBlockedPackages)
        ) {
            dismiss()
            return
        }

        val source = runCatching { event.source }.getOrNull()
        try {
            val selected = extractSafeSelectedText(event, source)
            if (selected.isNullOrBlank()) {
                dismiss()
                return
            }
            val anchorY = computeAnchorTopPx(service, source)
            mainHandler.post {
                showRail(service, selected, anchorY)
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
        val above = rect.top - dp(context, 62)
        return if (above >= dp(context, 48)) above
        else (rect.bottom + dp(context, 12)).coerceIn(dp(context, 48), (dm.heightPixels * 0.72f).toInt())
    }

    private fun showRail(service: AccessibilityService, selectedText: String, yPx: Int) {
        dismissInternal()
        val wm = service.getSystemService(WindowManager::class.java) ?: return
        val isAr = AppLocale.isArabic(service)
        val analysis = MagicPortalEngine.analyze(selectedText)

        val container = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val padH = dp(service, 8)
            val padV = dp(service, 6)
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(service, 999).toFloat()
                setColor(Color.parseColor("#F2101A2B"))
                setStroke(dp(service, 1), Color.parseColor("#8810B981"))
            }
            elevation = dp(service, 10).toFloat()
        }

        fun addCapsule(label: String, accentHex: String, onClick: () -> Unit) {
            val btn = TextView(service).apply {
                text = label
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#F1F5F9"))
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(service, 11), dp(service, 7), dp(service, 11), dp(service, 7))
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
            container.addView(btn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(service, 3)
                marginEnd = dp(service, 3)
            })
        }

        // 1. Open full visual Smart Portal Dock
        addCapsule(if (isAr) "⚡ البوابة" else "⚡ Portal", "#263D5A") {
            runCatching {
                service.startActivity(
                    Intent(service, MagicPortalActivity::class.java).apply {
                        putExtra(MagicPortalActivity.EXTRA_INITIAL_TEXT, selectedText)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                )
            }
        }

        // 2. Direct AI Translate / Rewrite
        if (!analysis.isSensitive) {
            addCapsule(if (isAr) "🌐 ترجم / صياغة" else "🌐 AI / Translate", "#12473F") {
                runCatching {
                    service.startActivity(
                        Intent(service, ProcessTextActivity::class.java).apply {
                            action = Intent.ACTION_PROCESS_TEXT
                            type = "text/plain"
                            putExtra(Intent.EXTRA_PROCESS_TEXT, selectedText)
                            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            }

            // 3. Context-detected smart shortcut (WhatsApp / Maps / Link / Web Search)
            val contextual = analysis.actions.firstOrNull {
                it.kind in setOf(
                    MagicActionKind.WHATSAPP_DIRECT,
                    MagicActionKind.OPEN_MAPS,
                    MagicActionKind.OPEN_URL,
                    MagicActionKind.WEB_SEARCH
                )
            }
            if (contextual != null && !PrivacyFirewall.isBlocked()) {
                val ctxLabel = when (contextual.kind) {
                    MagicActionKind.WHATSAPP_DIRECT -> if (isAr) "💬 واتساب" else "💬 WhatsApp"
                    MagicActionKind.OPEN_MAPS -> if (isAr) "🗺️ خرائط" else "🗺️ Maps"
                    MagicActionKind.OPEN_URL -> if (isAr) "🔗 فتح" else "🔗 Open"
                    else -> if (isAr) "🔍 بحث" else "🔍 Search"
                }
                addCapsule(ctxLabel, "#1E3A5F") {
                    runCatching {
                        service.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(contextual.payload))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
        }

        // 4. Close button
        addCapsule("✕", "#2A1F2D") { }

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
        }

        runCatching {
            wm.addView(container, params)
            attachedView = container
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
