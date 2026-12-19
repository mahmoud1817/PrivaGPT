package com.privagpt.mobile.features.directchat

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.delay

/**
 * Single-shot deterministic Telegram message macro.
 * Handles "Saved Messages" (الرسائل المحفوظة) and named chats using Accessibility
 * wait-for-node steps without extra LLM round-trips.
 *
 * When globalAutoApproveAllActions is enabled, it clicks Telegram's Send button and verifies
 * the draft cleared. Otherwise it leaves the draft typed for the user to review and send.
 */
object TelegramSendMacro {
    const val TAG = "PrivaTG"

    private val TELEGRAM_PACKAGES = listOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram"
    )
    private val SEARCH_DESC_NEEDLES = listOf("search", "بحث", "ابحث")
    private val MENU_DESC_NEEDLES = listOf("open navigation menu", "navigation menu", "القائمة")
    private val SAVED_LABELS = listOf("Saved Messages", "الرسائل المحفوظة", "المحفوظة")
    private val SEND_DESC_NEEDLES = listOf("send", "إرسال", "ارسال")

    data class Outcome(val success: Boolean, val message: String, val route: String)

    internal fun isSavedMessagesTarget(target: String): Boolean {
        val norm = target.trim().lowercase().replace(Regex("\\s+"), " ")
        return norm.isBlank() ||
            norm in setOf(
                "saved", "saved messages", "saved message", "me", "self", "my notes",
                "الرسائل المحفوظة", "رسائل محفوظة", "المحفوظات", "المحفوظة", "نفسي", "لنفسي"
            ) ||
            norm.contains("saved message") ||
            norm.contains("رسائل محفوظ")
    }

    fun resolveInstalledTelegramPackage(context: Context): String? =
        TELEGRAM_PACKAGES.firstOrNull { pkg ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
        }

    suspend fun prepare(
        context: Context,
        rawTarget: String,
        rawMessage: String,
        autoSendOverride: Boolean? = null
    ): Outcome {
        val t0 = SystemClock.elapsedRealtime()
        fun ms() = SystemClock.elapsedRealtime() - t0
        val cleanMsg = rawMessage.trim()
        val isSaved = isSavedMessagesTarget(rawTarget)
        val cleanTarget = if (isSaved) "Saved Messages" else rawTarget.trim()
        if (cleanMsg.isEmpty()) {
            return Outcome(
                false,
                AppLocale.pick("نص الرسالة مطلوب. لم يُرسل شيء.", "A message text is required. Nothing was sent."),
                "invalid"
            )
        }
        val tgPkg = resolveInstalledTelegramPackage(context)
            ?: return Outcome(
                false,
                AppLocale.pick("تطبيق تيليجرام غير مثبت. لم يُرسل شيء.", "Telegram is not installed. Nothing was sent."),
                "no_telegram"
            )
        val a11y = PrivaAccessibilityService.instance.value
            ?: return Outcome(
                false,
                AppLocale.pick(
                    "إرسال رسالة تيليجرام يحتاج تفعيل خدمة إمكانية الوصول لبريفا. لم يُرسل شيء.",
                    "Sending a Telegram message needs PrivaGPT Accessibility enabled. Nothing was sent."
                ),
                "no_a11y"
            )
        val autoSend = autoSendOverride
            ?: (context.applicationContext as? PrivaGptApplication)?.container?.keyStore?.globalAutoApproveAllActions
            ?: false
        val pkgs = setOf(tgPkg)
        Log.i(TAG, "macro start isSaved=$isSaved msg_len=${cleanMsg.length} autoSend=$autoSend pkg=$tgPkg")

        // Launch Telegram fresh to its main screen so search / drawer is deterministic.
        val launch = context.packageManager.getLaunchIntentForPackage(tgPkg)
            ?: return Outcome(
                false,
                AppLocale.pick("تعذّر فتح تيليجرام.", "Couldn't open Telegram."),
                "launch_failed"
            )
        val launchIntent = launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val launched = runCatching { a11y.startActivity(launchIntent) }
            .recoverCatching { context.startActivity(launchIntent) }
            .isSuccess
        if (!launched) {
            return Outcome(false, AppLocale.pick("تعذّر فتح تيليجرام.", "Couldn't open Telegram."), "launch_failed")
        }

        waitForNode(a11y, pkgs, 5_000L) { it }
            ?: return Outcome(false, AppLocale.pick("تيليجرام لم يظهر على الشاشة.", "Telegram didn't appear on screen."), "no_fg")
        Log.i(TAG, "stage=tg_foreground ms=${ms()}")

        // Try opening Saved Messages via the navigation drawer first (fastest and most reliable in Telegram).
        var chatOpened = false
        if (isSaved) {
            chatOpened = openSavedViaDrawer(a11y, pkgs)
            Log.i(TAG, "stage=drawer_saved opened=$chatOpened ms=${ms()}")
        }

        // Fallback (and primary path for named contacts): Telegram in-app search.
        if (!chatOpened) {
            chatOpened = openChatViaSearch(a11y, pkgs, if (isSaved) SAVED_LABELS else listOf(cleanTarget))
            Log.i(TAG, "stage=search_chat opened=$chatOpened ms=${ms()}")
        }

        if (!chatOpened) {
            return Outcome(
                false,
                AppLocale.pick(
                    "فتحت تيليجرام لكن لم أتمكن من فتح محادثة «$cleanTarget» تلقائياً.",
                    "Opened Telegram, but couldn't open '$cleanTarget' automatically."
                ),
                "chat_not_found"
            )
        }

        // Wait for the message compose box and type the message.
        val entry = waitForNode(a11y, pkgs, 5_000L) { root -> findComposeBox(root) }
            ?: return Outcome(
                false,
                AppLocale.pick("فتحت المحادثة لكن خانة كتابة الرسالة لم تظهر.", "Opened the chat but the message box didn't appear."),
                "no_entry"
            )
        if (!setText(entry, cleanMsg)) {
            return Outcome(
                false,
                AppLocale.pick("تعذّر كتابة الرسالة داخل تيليجرام.", "Couldn't type the message in Telegram."),
                "set_text_failed"
            )
        }
        Log.i(TAG, "stage=draft_typed ms=${ms()}")

        if (!autoSend) {
            return Outcome(
                true,
                AppLocale.pick(
                    "جهّزت الرسالة في محادثة «$cleanTarget» على تيليجرام (${ms()}ms). اضغط إرسال للتأكيد، أو فعّل «الموافقة التلقائية لكل المهام» للإرسال الفوري.",
                    "Prepared the message in Telegram '$cleanTarget' (${ms()}ms). Tap Send, or enable \"Auto-approve all system actions\" to send automatically."
                ),
                "draft_ready"
            )
        }

        val sendBtn = waitForNode(a11y, pkgs, 2_500L) { root -> findSendButton(root) }
            ?: return Outcome(
                true,
                AppLocale.pick(
                    "كتبت الرسالة في «$cleanTarget» لكن لم أجد زر الإرسال. اضغطه يدوياً.",
                    "Typed the message in '$cleanTarget', but couldn't find the Send button. Tap it manually."
                ),
                "no_send_btn"
            )
        if (!click(sendBtn, a11y)) {
            return Outcome(
                true,
                AppLocale.pick("كتبت الرسالة لكن تعذّر الضغط على زر الإرسال.", "Typed the message, but couldn't tap Send."),
                "send_click_failed"
            )
        }
        delay(650L)
        val after = runCatching { a11y.rootForPackages(pkgs)?.let { findComposeBox(it) } }.getOrNull()
        val cleared = after == null || after.text.isNullOrBlank() || after.isShowingHintText
        Log.i(TAG, "stage=auto_send cleared=$cleared ms=${ms()}")
        return Outcome(
            true,
            if (cleared) AppLocale.pick(
                "✅ تم إرسال الرسالة تلقائياً إلى «$cleanTarget» في تيليجرام (${ms()}ms).",
                "✅ Message sent automatically to Telegram '$cleanTarget' (${ms()}ms)."
            ) else AppLocale.pick(
                "ضغطت زر الإرسال في «$cleanTarget» (${ms()}ms)؛ تأكّد من وصولها.",
                "Pressed Send in '$cleanTarget' (${ms()}ms); check that it was sent."
            ),
            "autosent"
        )
    }

    private suspend fun openSavedViaDrawer(a11y: PrivaAccessibilityService, pkgs: Set<String>): Boolean {
        var tappedMenu = false
        val savedItem = waitForNode(a11y, pkgs, 3_500L) { root ->
            findMatchingTextOrDesc(root, SAVED_LABELS)?.let { return@waitForNode it }
            if (!tappedMenu) {
                val menu = findMatchingDesc(root, MENU_DESC_NEEDLES)
                if (menu != null && click(menu, a11y)) {
                    tappedMenu = true
                }
            }
            null
        } ?: return false
        return click(savedItem, a11y)
    }

    private suspend fun openChatViaSearch(
        a11y: PrivaAccessibilityService,
        pkgs: Set<String>,
        queries: List<String>
    ): Boolean {
        var lastTap = 0L
        val field = waitForNode(a11y, pkgs, 4_500L) { root ->
            findEditableSearchField(root) ?: run {
                val now = SystemClock.elapsedRealtime()
                if (now - lastTap > 800L) {
                    val searchBtn = findMatchingDesc(root, SEARCH_DESC_NEEDLES)
                    if (searchBtn != null && click(searchBtn, a11y)) lastTap = now
                }
                null
            }
        } ?: return false

        for (q in queries) {
            if (!setText(field, q)) continue
            val hit = waitForNode(a11y, pkgs, 3_000L) { root ->
                collect(root) { n ->
                    !n.isEditable && hasArea(n) && (
                        n.text?.toString()?.contains(q, ignoreCase = true) == true ||
                            n.contentDescription?.toString()?.contains(q, ignoreCase = true) == true
                        )
                }.firstOrNull()
            }
            if (hit != null && click(hit, a11y)) return true
        }
        return false
    }

    private fun findComposeBox(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val editables = collect(root) { it.isEditable || it.className?.toString()?.contains("EditText", true) == true }
        if (editables.isEmpty()) return null
        // Compose box is typically near the bottom of the screen.
        return editables.maxByOrNull { Rect().also { r -> it.getBoundsInScreen(r) }.bottom }
    }

    private fun findEditableSearchField(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val editables = collect(root) { it.isEditable || it.className?.toString()?.contains("EditText", true) == true }
        return editables.minByOrNull { Rect().also { r -> it.getBoundsInScreen(r) }.top }
            ?.takeIf { Rect().also { r -> it.getBoundsInScreen(r) }.top < 450 }
    }

    private fun findSendButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val candidates = collect(root) { n ->
            val d = n.contentDescription?.toString()?.lowercase().orEmpty()
            val t = n.text?.toString()?.lowercase().orEmpty()
            SEND_DESC_NEEDLES.any { needle -> d == needle || d.contains(needle) || t == needle }
        }
        return candidates.maxByOrNull { Rect().also { r -> it.getBoundsInScreen(r) }.bottom }
    }

    private fun findMatchingDesc(root: AccessibilityNodeInfo, needles: List<String>): AccessibilityNodeInfo? =
        collect(root) { n ->
            val d = n.contentDescription?.toString()?.lowercase().orEmpty()
            needles.any { d.contains(it) }
        }.firstOrNull()

    private fun findMatchingTextOrDesc(root: AccessibilityNodeInfo, needles: List<String>): AccessibilityNodeInfo? =
        collect(root) { n ->
            val t = n.text?.toString().orEmpty()
            val d = n.contentDescription?.toString().orEmpty()
            needles.any { t.equals(it, ignoreCase = true) || d.equals(it, ignoreCase = true) }
        }.firstOrNull()

    private suspend fun waitForNode(
        a11y: PrivaAccessibilityService,
        pkgs: Set<String>,
        timeoutMs: Long,
        probe: (AccessibilityNodeInfo) -> AccessibilityNodeInfo?
    ): AccessibilityNodeInfo? {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val root = runCatching { a11y.rootForPackages(pkgs) }.getOrNull()
            if (root != null) runCatching { probe(root) }.getOrNull()?.let { return it }
            delay(150L)
        }
        return null
    }

    private fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun click(node: AccessibilityNodeInfo, a11y: PrivaAccessibilityService): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            cur = cur.parent
            depth++
        }
        val r = Rect().also { node.getBoundsInScreen(it) }
        return r.width() > 0 && r.height() > 0 && a11y.tapCoordinates(r.centerX(), r.centerY())
    }

    private fun collect(root: AccessibilityNodeInfo, max: Int = 450, pred: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var visited = 0
        while (queue.isNotEmpty() && visited < max) {
            val n = queue.removeFirst()
            visited++
            if (n.isVisibleToUser && hasArea(n) && pred(n)) out += n
            for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
        }
        return out
    }

    private fun hasArea(n: AccessibilityNodeInfo): Boolean {
        val r = Rect().also { n.getBoundsInScreen(it) }
        return r.width() > 0 && r.height() > 0
    }
}
