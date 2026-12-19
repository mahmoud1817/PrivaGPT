package com.privagpt.mobile.features.directchat

import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.MainThread
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.theme.AppLocale

/**
 * The final-step guardrail for WhatsApp: a small bar drawn over WhatsApp (as an Accessibility
 * overlay, so no extra permission) with "Confirm send" / "Cancel". PrivaGPT presses WhatsApp's Send
 * button only after the user taps "Confirm send", and only if the same chat is still open with a
 * non-empty draft.
 */
object WhatsAppConfirmOverlay {
    private const val TAG = WhatsAppSendMacro.TAG
    private const val AUTO_DISMISS_MS = 120_000L

    private val main = Handler(Looper.getMainLooper())
    private var current: View? = null
    private var currentService: PrivaAccessibilityService? = null
    private val autoDismiss = Runnable { dismiss() }

    @MainThread
    fun show(
        service: PrivaAccessibilityService,
        waPkg: String,
        recipient: String,
        message: String,
        expectedTitle: String?
    ) {
        dismiss()
        val wm = service.getSystemService(WindowManager::class.java) ?: return
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), service.resources.displayMetrics).toInt()
        val rtl = AppLocale.currentTag(service) == "ar"

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#F01F2C34"))
            }
            elevation = dp(8).toFloat()
        }
        card.addView(TextView(service).apply {
            text = AppLocale.pick("📨 الرسالة جاهزة للإرسال إلى $recipient", "📨 Message ready for $recipient")
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        card.addView(TextView(service).apply {
            text = "«${message.take(140)}»"
            setTextColor(Color.parseColor("#D0E0E0E0"))
            textSize = 13f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, dp(8))
        })
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancel = Button(service).apply {
            text = AppLocale.pick("إلغاء", "Cancel")
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#44FFFFFF")) }
            setOnClickListener {
                Log.i(TAG, "confirm_overlay action=cancel")
                dismiss()
            }
        }
        val confirm = Button(service).apply {
            text = AppLocale.pick("تأكيد الإرسال", "Confirm send")
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#25D366")) }
            setOnClickListener { confirmSend(service, waPkg, expectedTitle) }
        }
        row.addView(cancel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)).apply { marginEnd = dp(8) })
        row.addView(confirm, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)))
        card.addView(row)

        val wrapper = LinearLayout(service).apply {
            setPadding(dp(12), 0, dp(12), 0)
            addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP
            y = dp(96) // below WhatsApp's chat header so the recipient name stays visible
        }
        val added = runCatching { wm.addView(wrapper, lp) }
            .onFailure { Log.w(TAG, "confirm_overlay add failed: ${it.javaClass.simpleName}") }
            .isSuccess
        if (!added) return
        current = wrapper
        currentService = service
        main.postDelayed(autoDismiss, AUTO_DISMISS_MS)
        Log.i(TAG, "confirm_overlay shown")
    }

    @MainThread
    fun dismiss() {
        main.removeCallbacks(autoDismiss)
        val v = current ?: return
        val svc = currentService
        current = null
        currentService = null
        runCatching { svc?.getSystemService(WindowManager::class.java)?.removeView(v) }
    }

    @MainThread
    private fun confirmSend(service: PrivaAccessibilityService, waPkg: String, expectedTitle: String?) {
        fun abort(reason: String, ar: String, en: String) {
            Log.w(TAG, "confirm_overlay action=confirm result=aborted reason=$reason")
            Toast.makeText(service, AppLocale.pick(ar, en), Toast.LENGTH_LONG).show()
            dismiss()
        }
        val root = service.rootForPackages(setOf(waPkg))
            ?: return abort("not_foreground", "واتساب مش ظاهر على الشاشة. لم تُرسل الرسالة.", "WhatsApp isn't on screen. Not sent.")
        val title = WhatsAppSendMacro.readTitle(root, waPkg)
        if (expectedTitle != null && title != null && title != expectedTitle) {
            return abort("chat_changed", "المحادثة المفتوحة اتغيّرت. لم تُرسل الرسالة.", "A different chat is open now. Not sent.")
        }
        val entry = WhatsAppSendMacro.findEntry(root, waPkg)
        if (entry == null || entry.text.isNullOrBlank()) {
            return abort("empty_draft", "خانة الرسالة فاضية. لم يُرسل شيء.", "The message box is empty. Nothing was sent.")
        }
        val send = WhatsAppSendMacro.findSend(root, waPkg)
            ?: return abort("no_send_button", "لم أجد زر الإرسال في واتساب. اضغطه بنفسك.", "Couldn't find WhatsApp's Send button. Tap it yourself.")
        if (!WhatsAppSendMacro.click(send, service)) {
            return abort("click_failed", "تعذّر الضغط على زر الإرسال. اضغطه بنفسك.", "Couldn't press Send. Tap it yourself.")
        }
        dismiss()
        // Verify: WhatsApp clears the compose box after a successful send.
        main.postDelayed({
            val after = service.rootForPackages(setOf(waPkg))?.let { WhatsAppSendMacro.findEntry(it, waPkg) }
            val sent = after == null || after.text.isNullOrBlank() || after.isShowingHintText
            Log.i(TAG, "confirm_overlay action=confirm result=${if (sent) "sent" else "unverified"}")
            Toast.makeText(
                service,
                if (sent) AppLocale.pick("✅ تم إرسال الرسالة", "✅ Message sent")
                else AppLocale.pick("ضغطت إرسال؛ تأكّد من ظهور الرسالة في المحادثة.", "Pressed Send; check the message appears in the chat."),
                Toast.LENGTH_SHORT
            ).show()
        }, 700L)
    }
}
