package com.privagpt.mobile.features.directchat

import android.content.Context
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Single-shot, deterministic "prepare a WhatsApp message" macro.
 *
 * The model calls `whatsapp_message(target, message)` ONCE; everything below runs in Kotlin with
 * no further model round-trips:
 *  1. Fast path: resolve the contact locally (Contacts permission) and open the chat with the text
 *     pre-filled through a WhatsApp deep link.
 *  2. Fallback: open WhatsApp, use its own search, pick the best matching row and type the message
 *     with ACTION_SET_TEXT, waiting for each node instead of sleeping blindly.
 *
 * It never presses Send on its own. When the draft is ready it shows the "Confirm send" overlay;
 * only the user's tap on that overlay presses WhatsApp's Send button.
 */
object WhatsAppSendMacro {
    const val TAG = "PrivaWA"

    private val ENTRY_IDS = listOf("entry")
    private val SEND_IDS = listOf("send")
    private val TITLE_IDS = listOf("conversation_contact_name", "conversation_contact_name_container")
    private val SEARCH_BUTTON_IDS = listOf("search_bar_inner_layout", "menuitem_search", "my_search_bar", "search_bar", "search_holder", "search_bar_container")
    private val SEARCH_FIELD_IDS = listOf("search_input", "search_src_text", "search_edit_text")
    private val RESULT_NAME_IDS = listOf("conversations_row_contact_name", "contact_row_container", "contactpicker_row_name", "result_title")
    private val SEARCH_DESC_NEEDLES = listOf("search", "بحث", "ابحث")

    data class Outcome(val success: Boolean, val message: String, val route: String)

    // ---------------------------------------------------------------- pure helpers (unit-tested)

    /**
     * Picks the contact for the fast Intent path: a unique exact name match, or a uniquely
     * top-scoring strong match (e.g. "أمي" -> "أمي ❤️"). Ambiguous names return null so the
     * WhatsApp in-app search fallback (with user confirmation) is used instead of guessing.
     */
    internal fun pickContact(target: String, candidates: List<ContactPhoneMatch>): ContactPhoneMatch? {
        val clean = target.trim()
        if (clean.isEmpty() || candidates.isEmpty()) return null
        val unique = candidates.distinctBy { it.normalizedDigits }
        unique.filter { DirectChatEngine.normalizeArabicName(it.displayName) == DirectChatEngine.normalizeArabicName(clean) }
            .singleOrNull()?.let { return it }
        val scored = unique.map { it to DirectChatEngine.scoreContactMatch(clean, it.displayName) }
            .filter { it.second >= STRONG_MATCH }
            .sortedByDescending { it.second }
        if (scored.isEmpty()) return null
        val best = scored.first()
        if (scored.size > 1 && scored[1].second == best.second) return null
        return best.first
    }

    internal fun draftMatches(fieldText: CharSequence?, message: String): Boolean {
        val have = fieldText?.toString()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val want = message.replace(Regex("\\s+"), " ").trim()
        return want.isNotEmpty() && have.contains(want)
    }

    private const val STRONG_MATCH = 78

    // ---------------------------------------------------------------- entry point

    suspend fun prepare(
        context: Context,
        target: String,
        message: String,
        autoSendOverride: Boolean? = null
    ): Outcome {
        val t0 = SystemClock.elapsedRealtime()
        fun ms() = SystemClock.elapsedRealtime() - t0
        if (PrivacyFirewall.deny("whatsapp_message")) {
            return Outcome(false, pick("الوضع المحلي فقط يمنع تمرير الرسالة إلى واتساب.",
                "Local-only mode blocks sharing this message with WhatsApp."), "blocked")
        }
        val cleanTarget = target.trim()
        val cleanMsg = message.trim()
        if (cleanTarget.isEmpty() || cleanMsg.isEmpty()) {
            return Outcome(false, pick("لازم اسم جهة الاتصال ونص الرسالة. لم يُرسل شيء.",
                "A recipient and message are required. Nothing was sent."), "invalid")
        }
        val waPkg = WhatsAppAutomationManager.resolveInstalledWhatsAppPackage(context)
            ?: return Outcome(false, pick("واتساب غير مثبت. لم يُرسل شيء.", "WhatsApp is not installed. Nothing was sent."), "no_whatsapp")
        val pkgs = setOf(waPkg)
        val a11y = PrivaAccessibilityService.instance.value
        val autoSend = autoSendOverride ?: (context.applicationContext as? PrivaGptApplication)?.container?.keyStore?.let {
            it.globalAutoApproveAllActions || it.whatsappAutoApproveSend
        } ?: false
        Log.i(TAG, "macro start target_len=${cleanTarget.length} msg_len=${cleanMsg.length} a11y=${a11y != null} autoSend=$autoSend contactsPerm=${WhatsAppAutomationManager.hasContactsPermission(context)}")

        // 1) Fast path: local contact -> deep link with the text pre-filled.
        val contact = if (cleanTarget.none(Char::isLetter)) {
            WhatsAppAutomationManager.resolveBestContactOrPhone(context, cleanTarget)
        } else {
            pickContact(cleanTarget, WhatsAppAutomationManager.searchContacts(context, cleanTarget, limit = 10))
        }
        Log.i(TAG, "stage=contact_lookup found=${contact != null} ms=${ms()}")
        if (contact != null && openChatDeepLink(context, waPkg, contact.normalizedDigits, cleanMsg)) {
            Log.i(TAG, "stage=deeplink_opened ms=${ms()}")
            if (a11y == null) {
                return Outcome(true, pick(
                    "فتحت محادثة ${contact.displayName} في واتساب والرسالة مكتوبة. اضغط زر الإرسال في واتساب. لم تُرسل بعد.",
                    "Opened ${contact.displayName} in WhatsApp with the message typed. Tap Send in WhatsApp. Not sent yet."
                ), "intent_no_a11y")
            }
            val entry = waitForNode(a11y, pkgs, 6_000L) { root -> findById(root, waPkg, ENTRY_IDS) }
            if (entry != null && (draftMatches(entry.text, cleanMsg) || setText(entry, cleanMsg))) {
                val title = a11y.rootForPackages(pkgs)?.let { readTitle(it, waPkg) }
                Log.i(TAG, "stage=draft_ready route=intent autoSend=$autoSend ms=${ms()}")
                return ready(a11y, waPkg, title ?: contact.displayName, cleanMsg, title, "intent", ms(), autoSend)
            }
            Log.w(TAG, "stage=deeplink_no_entry ms=${ms()} -> falling back to in-app search")
        }

        // 2) Deterministic Accessibility fallback inside WhatsApp (no model calls).
        if (a11y == null) {
            return Outcome(false, pick(
                "لم أجد «$cleanTarget» في جهات الاتصال، والبحث داخل واتساب يحتاج تفعيل خدمة إمكانية الوصول لبريفا. لم يُرسل شيء.",
                "Couldn't find '$cleanTarget' in Contacts, and searching inside WhatsApp needs PrivaGPT Accessibility. Nothing was sent."
            ), "no_a11y")
        }
        return searchInsideWhatsApp(context, a11y, waPkg, contact?.displayName ?: cleanTarget, cleanMsg, t0, autoSend)
    }

    private suspend fun searchInsideWhatsApp(
        context: Context,
        a11y: PrivaAccessibilityService,
        waPkg: String,
        name: String,
        message: String,
        t0: Long,
        autoSend: Boolean
    ): Outcome {
        fun ms() = SystemClock.elapsedRealtime() - t0
        val pkgs = setOf(waPkg)
        fun fail(stage: String, ar: String, en: String): Outcome {
            Log.w(TAG, "stage=$stage FAILED ms=${ms()}")
            return Outcome(false, pick(ar, en), "a11y_$stage")
        }
        val launch = context.packageManager.getLaunchIntentForPackage(waPkg)
            ?: return fail("launch", "تعذّر فتح واتساب. لم يُرسل شيء.", "Couldn't open WhatsApp. Nothing was sent.")
        // CLEAR_TASK lands on WhatsApp's chat list even if another chat was left open.
        // Launch from AccessibilityService context when available so Android 14+ BAL does not block scheduled alarms.
        val launchIntent = launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val opened = runCatching { a11y.startActivity(launchIntent) }
            .recoverCatching { context.startActivity(launchIntent) }
            .isSuccess
        if (!opened) return fail("launch", "تعذّر فتح واتساب. لم يُرسل شيء.", "Couldn't open WhatsApp. Nothing was sent.")
        waitForNode(a11y, pkgs, 5_000L) { it }
            ?: return fail("launch", "واتساب لم يظهر على الشاشة. لم يُرسل شيء.", "WhatsApp didn't come to the foreground. Nothing was sent.")
        Log.i(TAG, "stage=a11y_whatsapp_foreground ms=${ms()}")

        // Open search and wait for its text field.
        var lastTap = 0L
        val field = waitForNode(a11y, pkgs, 6_000L) { root ->
            findSearchField(root, waPkg) ?: run {
                val now = SystemClock.elapsedRealtime()
                if (now - lastTap > 800L && tapSearchEntry(root, waPkg, a11y)) lastTap = now
                null
            }
        } ?: return fail("search_open", "لم أجد زر البحث في واتساب. لم يُرسل شيء.", "Couldn't find WhatsApp search. Nothing was sent.")
        if (!setText(field, name)) {
            return fail("search_type", "تعذّر كتابة الاسم في بحث واتساب. لم يُرسل شيء.", "Couldn't type the name in WhatsApp search. Nothing was sent.")
        }
        Log.i(TAG, "stage=a11y_search_typed ms=${ms()}")

        val row = waitForNode(a11y, pkgs, 5_000L) { root -> findResultRow(root, waPkg, name) }
            ?: return fail("search_result", "لم أجد «$name» في بحث واتساب. لم يُرسل شيء.", "No WhatsApp search result for '$name'. Nothing was sent.")
        click(row, a11y)
        Log.i(TAG, "stage=a11y_result_clicked ms=${ms()}")

        val entry = waitForNode(a11y, pkgs, 5_000L) { root -> findById(root, waPkg, ENTRY_IDS) }
            ?: return fail("chat_open", "فتحت النتيجة لكن خانة الرسالة لم تظهر. لم يُرسل شيء.", "Opened the result but the message box didn't appear. Nothing was sent.")
        if (!setText(entry, message)) {
            return fail("message_type", "تعذّر كتابة الرسالة. لم يُرسل شيء.", "Couldn't type the message. Nothing was sent.")
        }
        val title = a11y.rootForPackages(pkgs)?.let { readTitle(it, waPkg) }
        Log.i(TAG, "stage=draft_ready route=a11y_search autoSend=$autoSend ms=${ms()}")
        return ready(a11y, waPkg, title ?: name, message, title, "a11y_search", ms(), autoSend)
    }

    private suspend fun ready(
        a11y: PrivaAccessibilityService,
        waPkg: String,
        recipient: String,
        message: String,
        expectedTitle: String?,
        route: String,
        elapsedMs: Long,
        autoSend: Boolean
    ): Outcome {
        if (autoSend) {
            val pkgs = setOf(waPkg)
            val sendBtn = waitForNode(a11y, pkgs, 2_500L) { root ->
                val title = readTitle(root, waPkg)
                if (expectedTitle != null && title != null && title != expectedTitle) return@waitForNode null
                val entry = findEntry(root, waPkg) ?: return@waitForNode null
                if (!draftMatches(entry.text, message)) return@waitForNode null
                findSend(root, waPkg)
            }
            if (sendBtn != null && click(sendBtn, a11y)) {
                delay(650L)
                val after = runCatching { a11y.rootForPackages(pkgs)?.let { findEntry(it, waPkg) } }.getOrNull()
                val cleared = after == null || after.text.isNullOrBlank() || after.isShowingHintText
                Log.i(TAG, "stage=auto_send route=$route cleared=$cleared ms=$elapsedMs")
                return Outcome(
                    true,
                    if (cleared) pick(
                        "✅ تم إرسال الرسالة تلقائياً إلى $recipient (${elapsedMs}ms).",
                        "✅ Message automatically sent to $recipient (${elapsedMs}ms)."
                    ) else pick(
                        "ضغطت زر الإرسال تلقائياً إلى $recipient (${elapsedMs}ms)؛ تأكّد من ظهورها في المحادثة.",
                        "Automatically pressed Send for $recipient (${elapsedMs}ms); check the chat."
                    ),
                    "${route}_autosent"
                )
            }
            Log.w(TAG, "stage=auto_send_fallback_overlay route=$route")
        }
        withContext(Dispatchers.Main) {
            WhatsAppConfirmOverlay.show(a11y, waPkg, recipient, message, expectedTitle)
        }
        return Outcome(true, pick(
            "الرسالة جاهزة في محادثة $recipient (${elapsedMs}ms). اضغط «تأكيد الإرسال» في الشريط الظاهر فوق واتساب، أو زر الإرسال في واتساب. لم تُرسل بعد.",
            "Message ready in the chat with $recipient (${elapsedMs}ms). Tap \"Confirm send\" on the bar over WhatsApp, or WhatsApp's Send button. Not sent yet."
        ), route)
    }

    // ---------------------------------------------------------------- Accessibility helpers

    private fun openChatDeepLink(context: Context, waPkg: String, digits: String, message: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(DirectChatEngine.buildWhatsAppUrl(digits, message))).apply {
            setPackage(waPkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val launcherCtx = PrivaAccessibilityService.instance.value ?: context
        return runCatching { launcherCtx.startActivity(intent) }
            .recoverCatching { context.startActivity(intent) }
            .isSuccess
    }

    /** Polls the live WhatsApp window until [probe] returns a node (wait-for-node, no blind sleeps). */
    internal suspend fun waitForNode(
        a11y: PrivaAccessibilityService,
        pkgs: Set<String>,
        timeoutMs: Long,
        probe: (AccessibilityNodeInfo) -> AccessibilityNodeInfo?
    ): AccessibilityNodeInfo? {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val root = runCatching { a11y.rootForPackages(pkgs) }.getOrNull()
            if (root != null) runCatching { probe(root) }.getOrNull()?.let { return it }
            delay(120L)
        }
        return null
    }

    internal fun findById(root: AccessibilityNodeInfo, pkg: String, ids: List<String>): AccessibilityNodeInfo? {
        for (id in ids) {
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id")
                ?.firstOrNull { it.isVisibleToUser && hasArea(it) }
                ?.let { return it }
        }
        return null
    }

    internal fun readTitle(root: AccessibilityNodeInfo, pkg: String): String? =
        findById(root, pkg, TITLE_IDS)?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    internal fun findEntry(root: AccessibilityNodeInfo, pkg: String) = findById(root, pkg, ENTRY_IDS)

    internal fun findSend(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        findById(root, pkg, SEND_IDS)?.let { return it }
        return collect(root) { n ->
            val d = n.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val t = n.text?.toString()?.trim()?.lowercase().orEmpty()
            d == "send" || d == "إرسال" || d == "ارسال" || t == "send" || t == "إرسال"
        }.maxByOrNull { top(it) }
    }

    private fun findSearchField(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        findById(root, pkg, SEARCH_FIELD_IDS)?.takeIf { it.isEditable }?.let { return it }
        // Any editable field on the chat list that is not a chat compose box.
        return collect(root) { it.isEditable && it.viewIdResourceName?.endsWith(":id/entry") != true }.firstOrNull()
    }

    private fun tapSearchEntry(root: AccessibilityNodeInfo, pkg: String, a11y: PrivaAccessibilityService): Boolean {
        val node = findById(root, pkg, SEARCH_BUTTON_IDS)
            ?: collect(root) { n ->
                val d = n.contentDescription?.toString()?.lowercase().orEmpty()
                val t = n.text?.toString()?.lowercase().orEmpty()
                SEARCH_DESC_NEEDLES.any { d.contains(it) || (t.contains(it) && t.length < 60) }
            }.firstOrNull()
            ?: return false
        return click(node, a11y)
    }

    private fun findResultRow(root: AccessibilityNodeInfo, pkg: String, name: String): AccessibilityNodeInfo? {
        fun score(n: AccessibilityNodeInfo): Int {
            val label = n.text?.toString()?.takeIf { it.isNotBlank() } ?: n.contentDescription?.toString().orEmpty()
            if (label.contains("Meta AI", ignoreCase = true)) return 0
            return DirectChatEngine.scoreContactMatch(name, label)
        }
        val byId = RESULT_NAME_IDS.flatMap { id ->
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").orEmpty().filter { it.isVisibleToUser && hasArea(it) }
        }
        val pool = byId.ifEmpty {
            root.findAccessibilityNodeInfosByText(name).orEmpty()
                .filter { it.isVisibleToUser && hasArea(it) && !it.isEditable }
        }
        return pool.map { it to score(it) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<AccessibilityNodeInfo, Int>> { it.second }.thenBy { top(it.first) })
            .firstOrNull()?.first
    }

    internal fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    internal fun click(node: AccessibilityNodeInfo, a11y: PrivaAccessibilityService): Boolean {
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

    private fun collect(root: AccessibilityNodeInfo, max: Int = 400, pred: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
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

    private fun top(n: AccessibilityNodeInfo): Int = Rect().also { n.getBoundsInScreen(it) }.top

    private fun pick(ar: String, en: String) = AppLocale.pick(ar, en)
}
