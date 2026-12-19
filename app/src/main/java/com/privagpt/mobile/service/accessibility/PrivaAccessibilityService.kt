package com.privagpt.mobile.service.accessibility

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.perception.ScreenContextBus
import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import com.privagpt.mobile.features.assistanttrigger.AssistantShortcutPolicy
import com.privagpt.mobile.features.assistanttrigger.DoublePressKeyDetector
import com.privagpt.mobile.features.assistanttrigger.ShortcutDispatcher
import com.privagpt.mobile.features.assistanttrigger.ShortcutTargetAction
import com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Native Android AccessibilityService providing < 5ms live UI tree capture,
 * Arabic/Unicode text injection via ACTION_SET_TEXT, and non-own-app UI interaction.
 */
class PrivaAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val gestureCbThread by lazy {
        HandlerThread("PrivaA11yGestureCb").apply { start() }
    }
    private val gestureCbHandler by lazy { Handler(gestureCbThread.looper) }
    @Volatile
    private var gestureThreadInitialized = false
    private val autoCaptureExecutor = Executors.newSingleThreadExecutor()
    private val keyDetector = DoublePressKeyDetector()
    private var shortcutRevision = -1L
    private var a11yButtonCallback: AccessibilityButtonController.AccessibilityButtonCallback? = null
    private var clipboardListener: ClipboardManager.OnPrimaryClipChangedListener? = null

    @Volatile
    private var lastAutoCaptureMs = 0L
    private val autoCaptureInFlight = AtomicBoolean(false)

    override fun onServiceConnected() {
        super.onServiceConnected()
        _instance.value = this
        _isConnected.value = true
        runCatching {
            getSharedPreferences(com.privagpt.mobile.core.security.SecureKeyStore.PUBLIC_PREFS, MODE_PRIVATE)
                .edit()
                .putBoolean("accessibility_was_enabled", true)
                .apply()
        }
        runCatching {
            val controller = accessibilityButtonController
            val cb = object : AccessibilityButtonController.AccessibilityButtonCallback() {
                override fun onClicked(controller: AccessibilityButtonController?) {
                    ShortcutDispatcher.dispatchSystemShortcut(this@PrivaAccessibilityService, ShortcutTargetAction.ASSISTANT_POPUP)
                }
            }
            a11yButtonCallback = cb
            controller.registerAccessibilityButtonCallback(cb, mainHandler)
        }
        runCatching {
            val cm = getSystemService(ClipboardManager::class.java)
            if (cm != null && clipboardListener == null) {
                val listener = ClipboardManager.OnPrimaryClipChangedListener {
                    val ks = (applicationContext as? PrivaGptApplication)?.container?.keyStore
                    val fgPkg = runCatching {
                        getForegroundPackage(excludeOwnApp = true).ifBlank {
                            rootInActiveWindow?.packageName?.toString().orEmpty()
                        }
                    }.getOrNull()
                    FloatingSmartPortalRail.onClipboardChanged(
                        service = this@PrivaAccessibilityService,
                        foregroundPkg = fgPkg,
                        customBlockedPackages = ks?.customBlockedPackages ?: emptySet()
                    )
                }
                clipboardListener = listener
                cm.addPrimaryClipChangedListener(listener)
            }
        }
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        val revisionAtKey = AssistantShortcutPolicy.revision.value
        if (shortcutRevision != revisionAtKey) {
            shortcutRevision = revisionAtKey
            keyDetector.reset()
        }
        if (!AssistantShortcutPolicy.isEnabled(this)) {
            keyDetector.reset()
            return false
        }
        val (volUpAction, volDownAction, aiKeyAction) = ShortcutDispatcher.readShortcutSettings(this)
        keyDetector.windowMs = ShortcutDispatcher.readWindowMs(this)
        val triggered = keyDetector.onKeyEvent(
            keyCode = event.keyCode,
            action = event.action,
            eventTimeMs = event.eventTime,
            repeatCount = event.repeatCount,
            volUpAction = volUpAction,
            volDownAction = volDownAction,
            aiKeyAction = aiKeyAction
        )
        if (triggered != null) {
            mainHandler.post {
                if (revisionAtKey == AssistantShortcutPolicy.revision.value) {
                    ShortcutDispatcher.dispatchSystemShortcut(this@PrivaAccessibilityService, triggered)
                }
            }
            return true
        }
        return super.onKeyEvent(event)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val ksImmediate = (applicationContext as? PrivaGptApplication)?.container?.keyStore
        FloatingSmartPortalRail.onAccessibilityEvent(
            service = this,
            event = event,
            customBlockedPackages = ksImmediate?.customBlockedPackages ?: emptySet(),
            foregroundPackageProvider = {
                runCatching {
                    getForegroundPackage(excludeOwnApp = true).ifBlank {
                        rootInActiveWindow?.packageName?.toString().orEmpty()
                    }
                }.getOrNull()
            }
        )
        val pkg = event.packageName?.toString()?.trim().orEmpty()
        if (pkg.isEmpty() || pkg == packageName || pkg == "com.android.systemui") return

        val now = SystemClock.elapsedRealtime()
        if (now - lastAutoCaptureMs < 700L) return
        if (!autoCaptureInFlight.compareAndSet(false, true)) return

        autoCaptureExecutor.execute {
            try {
                val ks = (applicationContext as? PrivaGptApplication)?.container?.keyStore
                val snap = captureSnapshot(
                    redactSensitive = ks?.redactSensitiveNodes ?: true,
                    customBlockedPackages = ks?.customBlockedPackages ?: emptySet(),
                    excludeOwnApp = true
                )
                if (snap != null && snap.nodes.isNotEmpty() && snap.pkg != "unknown") {
                    lastAutoCaptureMs = SystemClock.elapsedRealtime()
                    ScreenContextBus.publish(snap)
                }
            } catch (_: Throwable) {
                // Ignore transient window transitions while foreground app changes.
            } finally {
                autoCaptureInFlight.set(false)
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        FloatingSmartPortalRail.dismiss()
        clipboardListener?.let { listener ->
            runCatching { getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(listener) }
        }
        clipboardListener = null
        a11yButtonCallback?.let { cb ->
            runCatching { accessibilityButtonController.unregisterAccessibilityButtonCallback(cb) }
        }
        a11yButtonCallback = null
        if (_instance.value === this) {
            _instance.value = null
            _isConnected.value = false
        }
        runCatching { autoCaptureExecutor.shutdownNow() }
        if (gestureThreadInitialized) {
            runCatching { gestureCbThread.quitSafely() }
        }
        super.onDestroy()
    }

    fun isOwnAppForeground(): Boolean {
        val ownPkg = packageName
        val hasExternalWindow = windows.orEmpty().any { win ->
            (win.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                win.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER) &&
                win.root?.packageName?.toString()?.let { it.isNotBlank() && it != ownPkg && it != "com.android.systemui" } == true
        }
        if (hasExternalWindow) return false
        return rootInActiveWindow?.packageName?.toString() == ownPkg
    }

    fun captureSnapshot(
        redactSensitive: Boolean = true,
        customBlockedPackages: Set<String> = emptySet(),
        excludeOwnApp: Boolean = true,
        retainCircleSelectionText: Boolean = false,
        requireVerifiedWindows: Boolean = false,
        assistantForegroundOnly: Boolean = false,
        yieldedAssistantPopup: Boolean = false
    ): ScreenSnapshot? {
        val startNs = SystemClock.elapsedRealtimeNanos()
        val roots = if (assistantForegroundOnly) {
            listOf(assistantForegroundRoot(yieldedAssistantPopup) ?: return null)
        } else if (requireVerifiedWindows) {
            val appWindows = windows.orEmpty()
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.layer }
            if (appWindows.isEmpty()) return null
            val rawRoots = appWindows.map { it.root ?: return null }
            val verifiedCollection = collectCandidateRootsFailClosed(
                windowRoots = rawRoots,
                activeRoot = null,
                ownPackage = packageName,
                excludeOwnApp = excludeOwnApp,
                packageOf = { it.packageName?.toString() }
            )
            if (verifiedCollection.rejection == CandidateRootRejection.UNKNOWN_PACKAGE) {
                return ScreenSnapshot(
                    pkg = "unknown",
                    ts = System.currentTimeMillis(),
                    extractionMs = 0L,
                    source = ScreenSource.ASSIST_STRUCTURE,
                    nodes = emptyList(),
                    blockedApp = true
                )
            }
            verifiedCollection.roots
        } else {
            val collectedRoots = collectCandidateRootsFailClosed(
                windowRoots = orderedApplicationWindowRoots(),
                activeRoot = rootInActiveWindow,
                ownPackage = packageName,
                excludeOwnApp = excludeOwnApp,
                packageOf = { it.packageName?.toString() }
            )
            if (collectedRoots.rejection == CandidateRootRejection.UNKNOWN_PACKAGE) {
                return ScreenSnapshot(
                    pkg = "unknown",
                    ts = System.currentTimeMillis(),
                    extractionMs = 0L,
                    source = ScreenSource.ASSIST_STRUCTURE,
                    nodes = emptyList(),
                    blockedApp = true
                )
            }
            collectedRoots.roots
        }
        val primaryRoot = roots.firstOrNull() ?: return null
        val pkg = primaryRoot.packageName?.toString()?.takeIf { it.isNotBlank() } ?: "unknown"
        // Blocking applies to every window before reading any titles or nodes, independent
        // of whether optional text redaction is enabled.
        if (roots.any {
                val candidate = it.packageName?.toString()?.trim().orEmpty()
                candidate.isBlank() ||
                    candidate.equals("unknown", ignoreCase = true) ||
                    PrivacyRedactor.isSensitivePackage(candidate, customBlockedPackages)
            }
        ) {
            return ScreenSnapshot(
                pkg = pkg,
                ts = System.currentTimeMillis(),
                extractionMs = 0L,
                source = ScreenSource.ASSIST_STRUCTURE,
                nodes = emptyList(),
                blockedApp = true
            )
        }
        val title = if (assistantForegroundOnly) "" else findWindowTitle(pkg)
        val collected = ArrayList<ScreenNode>(48)
        val circleBudget = if (retainCircleSelectionText) CircleTextBudget() else null

        var primaryNodeCount = 0
        for ((index, root) in roots.withIndex()) {
            if (collected.size >= MAX_NODES) break
            collectScreenNodes(
                root, collected, circleBudget,
                verifiedPackage = root.packageName?.toString().takeIf { requireVerifiedWindows || assistantForegroundOnly },
                strictAssistant = assistantForegroundOnly
            )
            if (index == 0) primaryNodeCount = collected.size
        }

        if (assistantForegroundOnly) {
            val current = assistantForegroundRoot(yieldedAssistantPopup) ?: return null
            if (current.windowId != primaryRoot.windowId || current.packageName?.toString() != pkg) return null
        }
        val elapsedMs = ((SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val raw = ScreenSnapshot(
            pkg = pkg,
            title = title,
            ts = System.currentTimeMillis(),
            extractionMs = elapsedMs,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = collected,
            verifiedWindows = requireVerifiedWindows || assistantForegroundOnly
        )
        val safe = PrivacyRedactor.redactSnapshot(
            raw, redactSensitive || retainCircleSelectionText, customBlockedPackages
        )
        // Keep all roots in capture's privacy check; only foreground-window labels may
        // populate Circle's query. Hidden labels from a covered window are not pixels.
        return if (retainCircleSelectionText) safe.copy(nodes = safe.nodes.take(primaryNodeCount)) else safe
    }

    fun tapText(needle: String, excludeOwnApp: Boolean = true): Pair<Boolean, String> {
        val cleanNeedle = needle.trim()
        if (cleanNeedle.isBlank()) return false to "Empty target text"

        val customBlocked = currentCustomBlockedPackages()
        val resolution = resolveTapTextCandidateRoots(
            windowRoots = orderedApplicationWindowRoots(),
            activeRoot = rootInActiveWindow,
            ownPackage = packageName,
            excludeOwnApp = excludeOwnApp,
            customBlocked = customBlocked,
            packageOf = { it.packageName?.toString() }
        )
        when (resolution.rejection) {
            CandidateRootRejection.EMPTY -> return false to "No active UI window found"
            CandidateRootRejection.UNKNOWN_PACKAGE,
            CandidateRootRejection.BLOCKED_PACKAGE ->
                return false to formatTapTextResult(found = false, success = false, viaGesture = false, blocked = true)
            CandidateRootRejection.NONE -> Unit
        }
        val roots = resolution.roots

        val matches = mutableListOf<NodeCandidate>()
        for (root in roots) {
            collectMatchingNodes(root, cleanNeedle, matches)
        }

        if (matches.isEmpty()) {
            return false to formatTapTextResult(found = false, success = false, viaGesture = false, blocked = false)
        }

        val best = matches.sortedWith(
            compareByDescending<NodeCandidate> { it.exactMatch }
                .thenByDescending { it.hasTextOrDescMatch }
                .thenByDescending { it.isClickableOrHasClickableParent }
        ).first()

        val targetToClick = best.clickableTarget ?: best.node
        if (targetToClick.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true to formatTapTextResult(found = true, success = true, viaGesture = false, blocked = false)
        }
        val gestured = tapCoordinates(best.bounds.centerX(), best.bounds.centerY())
        return if (gestured) {
            true to formatTapTextResult(found = true, success = true, viaGesture = true, blocked = false)
        } else {
            false to formatTapTextResult(found = true, success = false, viaGesture = false, blocked = false)
        }
    }

    fun tapFirstMatchingIdOrText(
        resourceIdSuffixes: List<String>,
        textOrDescNeedles: List<String>,
        excludeOwnApp: Boolean = true
    ): Pair<Boolean, String> {
        val customBlocked = currentCustomBlockedPackages()
        val resolution = resolveTapTextCandidateRoots(
            windowRoots = orderedApplicationWindowRoots(),
            activeRoot = rootInActiveWindow,
            ownPackage = packageName,
            excludeOwnApp = excludeOwnApp,
            customBlocked = customBlocked,
            packageOf = { it.packageName?.toString() }
        )
        when (resolution.rejection) {
            CandidateRootRejection.EMPTY -> return false to "No active window"
            CandidateRootRejection.UNKNOWN_PACKAGE,
            CandidateRootRejection.BLOCKED_PACKAGE ->
                return false to formatTapTextResult(found = false, success = false, viaGesture = false, blocked = true)
            CandidateRootRejection.NONE -> Unit
        }
        val roots = resolution.roots

        for (idSuffix in resourceIdSuffixes) {
            for (root in roots) {
                val node = findNodeByResourceIdSuffix(root, idSuffix)
                if (node != null) {
                    val clickable = findClickableSelfOrAncestor(node) ?: node
                    val rect = Rect().also { clickable.getBoundsInScreen(it) }
                    if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
                        (rect.width() > 0 && rect.height() > 0 && tapCoordinates(rect.centerX(), rect.centerY()))
                    ) {
                        return true to "Tapped view '$idSuffix'"
                    }
                }
            }
        }

        for (needle in textOrDescNeedles) {
            val res = tapText(needle, excludeOwnApp = excludeOwnApp)
            if (res.first) return res
        }
        return false to "No matching view found"
    }

    fun tapCoordinates(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat().coerceAtLeast(1f), y.toFloat().coerceAtLeast(1f)) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        return dispatchSyncGesture(GestureDescription.Builder().addStroke(stroke).build())
    }

    fun swipeCoordinates(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 280): Boolean {
        val path = Path().apply {
            moveTo(x1.toFloat().coerceAtLeast(1f), y1.toFloat().coerceAtLeast(1f))
            lineTo(x2.toFloat().coerceAtLeast(1f), y2.toFloat().coerceAtLeast(1f))
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.toLong().coerceIn(80L, 2500L))
        return dispatchSyncGesture(GestureDescription.Builder().addStroke(stroke).build())
    }

    /**
     * Semantic screen scroll ("down", "up", "left", "right") that adapts to actual display dimensions
     * instead of forcing the LLM to guess raw pixel coordinates.
     */
    fun scrollDirection(direction: String, excludeOwnApp: Boolean = true): Pair<Boolean, String> {
        val dir = direction.trim().lowercase(java.util.Locale.ROOT)
        val roots = getCandidateRoots(excludeOwnApp = excludeOwnApp)
        val dm = resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(720)
        val h = dm.heightPixels.coerceAtLeast(1280)

        // Try native AccessibilityNodeInfo scroll action first when a scrollable container is found
        val action = when (dir) {
            "down", "forward", "next" -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            "up", "backward", "prev" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> null
        }
        if (action != null && roots.isNotEmpty()) {
            val scrollable = findFirstScrollable(roots.first())
            if (scrollable != null && scrollable.performAction(action)) {
                return true to "Scrolled $dir via Accessibility container"
            }
        }

        val ok = when (dir) {
            "down", "forward", "next" -> swipeCoordinates(w / 2, (h * 0.75f).toInt(), w / 2, (h * 0.28f).toInt(), 320)
            "up", "backward", "prev" -> swipeCoordinates(w / 2, (h * 0.28f).toInt(), w / 2, (h * 0.75f).toInt(), 320)
            "left" -> swipeCoordinates((w * 0.80f).toInt(), h / 2, (w * 0.20f).toInt(), h / 2, 280)
            "right" -> swipeCoordinates((w * 0.20f).toInt(), h / 2, (w * 0.80f).toInt(), h / 2, 280)
            else -> return false to "Unsupported scroll direction '$direction' (use down, up, left, or right)"
        }
        return ok to if (ok) "Scrolled $dir" else "Scroll $dir failed"
    }

    private fun assistantForegroundRoot(yieldedPopup: Boolean): AccessibilityNodeInfo? {
        // Strict path: no cache, no inherited active root, no other split-screen panes.
        if (getSystemService(KeyguardManager::class.java)?.isDeviceLocked != false) return null
        val apps = windows.orEmpty().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedByDescending { it.layer }
        val top = apps.filter { it.isActive || it.isFocused }
            .maxWithOrNull(compareBy<AccessibilityWindowInfo> { it.isFocused }.thenBy { it.layer })
        var root = top?.root
        // A translucent Activity can still be marked active after yielding. Only the
        // known popup caller may settle on the sole directly underlying application.
        if (yieldedPopup && root?.packageName?.toString() == packageName && apps.size == 2 &&
            top?.id == apps[0].id) {
            root = apps[1].root
        }
        root ?: return null
        val pkg = root.packageName?.toString()?.takeIf(String::isNotBlank) ?: return null
        if (pkg in setOf(packageName, "android", "com.android.systemui")) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && root.isAccessibilityDataSensitive) return null
        return root
    }

    /** One user-triggered semantic scroll. No coordinate, shell, or global-action fallback. */
    fun scrollAssistantForeground(down: Boolean, blockedPackages: Set<String>, yieldedPopup: Boolean): Boolean {
        val root = assistantForegroundRoot(yieldedPopup) ?: return false
        val pkg = root.packageName?.toString() ?: return false
        if (PrivacyRedactor.isSensitivePackage(pkg, blockedPackages)) return false
        val scrollable = findFirstScrollable(root, verifiedPackage = pkg) ?: return false
        // If the window changed while resolving the node, do not direct the action to an old screen.
        val current = assistantForegroundRoot(yieldedPopup) ?: return false
        if (current.windowId != root.windowId || current.packageName?.toString() != pkg) return false
        return scrollable.performAction(
            if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        )
    }

    private fun findFirstScrollable(
        node: AccessibilityNodeInfo, verifiedPackage: String? = null, depth: Int = 0
    ): AccessibilityNodeInfo? {
        if (verifiedPackage != null && (depth > 40 || !node.isVisibleToUser ||
            node.packageName?.toString() != verifiedPackage || node.isPassword ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && node.isAccessibilityDataSensitive))) return null
        if (node.isVisibleToUser && node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = findFirstScrollable(child, verifiedPackage, depth + 1)
            if (hit != null) return hit
        }
        return null
    }

    fun inputTextIntoFocusedOrFirstEditable(
        text: String,
        targetHint: String? = null,
        resourceIdSuffixes: List<String> = emptyList(),
        excludeOwnApp: Boolean = true
    ): Pair<Boolean, String> {
        val customBlocked = currentCustomBlockedPackages()
        val fgPkg = getForegroundPackage(excludeOwnApp = excludeOwnApp)
        if (fgPkg.isNotBlank() && PrivacyRedactor.isSensitivePackage(fgPkg, customBlocked)) {
            return false to "Blocked: sensitive app or protected password field"
        }
        val roots = getCandidateRoots(excludeOwnApp = excludeOwnApp)

        var targetNode: AccessibilityNodeInfo? = null
        for (idSuffix in resourceIdSuffixes) {
            for (root in roots) {
                val found = findNodeByResourceIdSuffix(root, idSuffix)
                if (found != null && (found.isEditable || isEditTextClass(found))) {
                    targetNode = found
                    break
                }
            }
            if (targetNode != null) break
        }

        if (targetNode == null) {
            val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && (!excludeOwnApp || focused.packageName?.toString() != packageName)) {
                targetNode = focused
            }
        }

        if (targetNode == null) {
            val editables = mutableListOf<AccessibilityNodeInfo>()
            for (root in roots) {
                collectEditableNodes(root, editables)
            }
            targetNode = if (!targetHint.isNullOrBlank()) {
                editables.firstOrNull { n ->
                    n.text?.toString()?.contains(targetHint, true) == true ||
                        n.hintText?.toString()?.contains(targetHint, true) == true ||
                        n.contentDescription?.toString()?.contains(targetHint, true) == true
                } ?: editables.firstOrNull()
            } else {
                editables.firstOrNull()
            }
        }

        if (targetNode == null) {
            return false to "No editable input field found on screen"
        }

        if (isBlockedOrSensitiveNode(targetNode, customBlocked)) {
            return false to "Blocked: sensitive app or protected password field"
        }

        targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (ok) {
            true to "Entered '${text.take(40)}' directly via Accessibility"
        } else {
            false to "ACTION_SET_TEXT rejected by target field"
        }
    }

    fun readActiveEditableText(excludeOwnApp: Boolean = true): String? {
        val ks = (application as? PrivaGptApplication)?.container?.keyStore
        val customBlocked = ks?.customBlockedPackages.orEmpty()
        val shouldRedact = ks?.redactSensitiveNodes ?: true
        val fgPkg = getForegroundPackage(excludeOwnApp = excludeOwnApp)
        if (fgPkg.isNotBlank() && PrivacyRedactor.isSensitivePackage(fgPkg, customBlocked)) {
            return null
        }

        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && (!excludeOwnApp || focused.packageName?.toString() != packageName)) {
            if (isBlockedOrSensitiveNode(focused, customBlocked)) return null
            if (!focused.isShowingHintText) {
                val t = focused.text?.toString()?.trim()
                val hint = focused.hintText?.toString()?.trim()
                if (!t.isNullOrBlank() && t != hint) {
                    return if (shouldRedact) PrivacyRedactor.redactText(t).first else t
                }
            }
        }
        val roots = getCandidateRoots(excludeOwnApp = excludeOwnApp)
        val editables = mutableListOf<AccessibilityNodeInfo>()
        for (root in roots) {
            collectEditableNodes(root, editables)
        }
        val raw = editables.firstNotNullOfOrNull { n ->
            if (isBlockedOrSensitiveNode(n, customBlocked)) return@firstNotNullOfOrNull null
            if (n.isShowingHintText) return@firstNotNullOfOrNull null
            n.text?.toString()?.trim()?.takeIf { it.isNotBlank() && it != n.hintText?.toString()?.trim() }
        } ?: return null
        return if (shouldRedact) PrivacyRedactor.redactText(raw).first else raw
    }

    private fun currentCustomBlockedPackages(): Set<String> =
        (application as? PrivaGptApplication)?.container?.keyStore?.customBlockedPackages.orEmpty()

    private fun isBlockedOrSensitiveNode(node: AccessibilityNodeInfo?, customBlocked: Set<String>): Boolean {
        if (node == null) return true
        if (PrivacyRedactor.isSensitivePackage(node.packageName?.toString().orEmpty(), customBlocked)) return true
        if (node.isPassword || PrivacyRedactor.isPasswordInputType(node.inputType)) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && node.isAccessibilityDataSensitive) {
            return true
        }
        return false
    }

    fun getForegroundPackage(excludeOwnApp: Boolean = false): String {
        val roots = getCandidateRoots(excludeOwnApp = excludeOwnApp)
        return roots.firstOrNull()?.packageName?.toString().orEmpty()
    }

    fun performGlobal(action: Int): Boolean = performGlobalAction(action)

    /**
     * Live root of the top application window owned by one of [packages], or null when none is
     * showing (or the device is locked). Used by deterministic macros that target one known app.
     */
    fun rootForPackages(packages: Set<String>): AccessibilityNodeInfo? {
        if (getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true) return null
        return orderedApplicationWindowRoots().firstOrNull { it.packageName?.toString() in packages }
            ?: rootInActiveWindow?.takeIf { it.packageName?.toString() in packages }
    }

    fun captureScreenshotFile(targetFile: File, jpegQuality: Int = 82): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val latch = CountDownLatch(1)
        val outRef = AtomicReference<File?>(null)
        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                autoCaptureExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        runCatching {
                            val hw = screenshot.hardwareBuffer
                            try {
                                val hwBmp = Bitmap.wrapHardwareBuffer(hw, screenshot.colorSpace)
                                    ?: return@runCatching
                                val swBmp = hwBmp.copy(Bitmap.Config.ARGB_8888, false)
                                hwBmp.recycle()
                                try {
                                    targetFile.parentFile?.mkdirs()
                                    FileOutputStream(targetFile).use { fos ->
                                        swBmp.compress(
                                            Bitmap.CompressFormat.JPEG,
                                            jpegQuality.coerceIn(30, 100),
                                            fos
                                        )
                                    }
                                    outRef.set(targetFile)
                                } finally {
                                    swBmp.recycle()
                                }
                            } finally {
                                hw.close()
                            }
                        }
                        latch.countDown()
                    }

                    override fun onFailure(errorCode: Int) {
                        latch.countDown()
                    }
                }
            )
        }.onFailure {
            latch.countDown()
        }
        latch.await(2500, TimeUnit.MILLISECONDS)
        return outRef.get()
    }

    private fun dispatchSyncGesture(gesture: GestureDescription): Boolean {
        val latch = CountDownLatch(1)
        val success = AtomicBoolean(false)
        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                success.set(true)
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                success.set(false)
                latch.countDown()
            }
        }
        gestureThreadInitialized = true
        val cbHandler = gestureCbHandler
        val dispatched = if (Looper.myLooper() == Looper.getMainLooper()) {
            dispatchGesture(gesture, callback, cbHandler)
        } else {
            var res = false
            val postLatch = CountDownLatch(1)
            mainHandler.post {
                res = dispatchGesture(gesture, callback, cbHandler)
                postLatch.countDown()
            }
            postLatch.await(1500, TimeUnit.MILLISECONDS)
            res
        }
        if (!dispatched) return false
        latch.await(2500, TimeUnit.MILLISECONDS)
        return success.get()
    }

    private fun orderedApplicationWindowRoots(): List<AccessibilityNodeInfo> =
        windows.orEmpty()
            .filter { win ->
                win.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                    win.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER
            }
            .sortedByDescending { it.layer }
            .mapNotNull { it.root }

    private fun getCandidateRoots(
        excludeOwnApp: Boolean
    ): List<AccessibilityNodeInfo> = collectCandidateRootsFailClosed(
        windowRoots = orderedApplicationWindowRoots(),
        activeRoot = rootInActiveWindow,
        ownPackage = packageName,
        excludeOwnApp = excludeOwnApp,
        packageOf = { it.packageName?.toString() }
    ).roots

    private fun findWindowTitle(targetPkg: String): String {
        return windows.orEmpty()
            .firstOrNull { it.root?.packageName?.toString() == targetPkg }
            ?.title?.toString()?.trim().orEmpty()
    }

    private class CircleTextBudget {
        private var remaining = 80_000
        fun collect(value: CharSequence?): String? {
            if (remaining <= 0 || value == null) return null
            val text = value.take(remaining.coerceAtMost(12_000)).toString().trim()
            remaining -= text.length
            return text.takeIf(String::isNotEmpty)
        }
    }

    private fun collectScreenNodes(
        node: AccessibilityNodeInfo,
        out: MutableList<ScreenNode>,
        circleBudget: CircleTextBudget? = null,
        verifiedPackage: String? = null,
        strictAssistant: Boolean = false,
        depth: Int = 0
    ) {
        if (strictAssistant && (depth > 40 || node.isPassword || node.isEditable ||
            PrivacyRedactor.isPasswordInputType(node.inputType) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && node.isAccessibilityDataSensitive))
        ) return
        if (out.size >= MAX_NODES ||
            (verifiedPackage != null && (node.packageName?.toString() != verifiedPackage || !node.isVisibleToUser))
        ) return

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val dm = resources.displayMetrics
        val onScreen = rect.width() > 0 && rect.height() > 0 &&
            rect.right > 0 && rect.bottom > 0 &&
            rect.left < dm.widthPixels && rect.top < dm.heightPixels

        val text = if (circleBudget != null) {
            if (node.isVisibleToUser && onScreen) circleBudget.collect(node.text) else null
        } else listOfNotNull(
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() },
            node.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != node.text?.toString()?.trim() },
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                node.stateDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            } else null
        ).joinToString(" • ").take(MAX_TEXT_CHARS).takeIf { it.isNotEmpty() }

        val desc = if (circleBudget != null) {
            if (node.isVisibleToUser && onScreen && text == null) circleBudget.collect(node.contentDescription) else null
        } else listOfNotNull(
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() },
            node.paneTitle?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ).joinToString(" • ").take(MAX_TEXT_CHARS).takeIf { it.isNotEmpty() }

        val resId = node.viewIdResourceName?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        val cls = node.className?.toString()?.substringAfterLast('.')?.takeIf { it.isNotBlank() }
        val isDataSensitive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            runCatching { node.isAccessibilityDataSensitive }.getOrDefault(false)
        val isPassword = node.isPassword ||
            isDataSensitive ||
            (node.inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0 ||
            (node.inputType and InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) != 0
        val interesting = node.isClickable || node.isEditable || node.isScrollable || text != null || desc != null

        if (interesting && onScreen && (node.isVisibleToUser || text != null || desc != null)) {
            val cx = rect.centerX()
            val cy = rect.centerY()
            val circleBounds = circleBudget?.let { listOf(rect.left, rect.top, rect.right, rect.bottom) }
            val isDuplicate = out.any { prev ->
                prev.text == text && prev.desc == desc && prev.center == listOf(cx, cy) &&
                    (circleBounds == null || prev.bounds == circleBounds)
            }
            if (!isDuplicate) {
                out.add(
                    ScreenNode(
                        id = resId,
                        cls = cls,
                        text = text,
                        desc = desc,
                        center = listOf(cx, cy),
                        clickable = node.isClickable,
                        editable = node.isEditable || isEditTextClass(node),
                        scrollable = node.isScrollable,
                        isPassword = isPassword,
                        bounds = circleBounds
                    )
                )
            }
        }

        for (i in 0 until node.childCount) {
            if (out.size >= MAX_NODES) break
            val child = node.getChild(i) ?: continue
            collectScreenNodes(child, out, circleBudget, verifiedPackage, strictAssistant, depth + 1)
        }
    }

    private fun collectMatchingNodes(
        node: AccessibilityNodeInfo,
        needle: String,
        out: MutableList<NodeCandidate>
    ) {
        if (!node.isVisibleToUser) return
        if (node.isPassword || (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() > 0 && rect.height() > 0) {
            val t = node.text?.toString()?.trim().orEmpty()
            val d = node.contentDescription?.toString()?.trim().orEmpty()
            val r = node.viewIdResourceName?.substringAfterLast('/')?.trim().orEmpty()
            val textOrDescMatch = t.contains(needle, ignoreCase = true) || d.contains(needle, ignoreCase = true)
            val idMatch = r.contains(needle, ignoreCase = true)
            if (textOrDescMatch || idMatch) {
                val exact = t.equals(needle, true) || d.equals(needle, true) || r.equals(needle, true)
                val clickable = findClickableSelfOrAncestor(node)
                out.add(
                    NodeCandidate(
                        node = node,
                        clickableTarget = clickable,
                        bounds = rect,
                        label = t.ifBlank { d.ifBlank { r } },
                        exactMatch = exact,
                        hasTextOrDescMatch = textOrDescMatch,
                        isClickableOrHasClickableParent = clickable != null || node.isEditable
                    )
                )
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectMatchingNodes(child, needle, out)
        }
    }

    private fun findNodeByResourceIdSuffix(node: AccessibilityNodeInfo, suffix: String): AccessibilityNodeInfo? {
        if (!node.isVisibleToUser) return null
        val id = node.viewIdResourceName
        if (id != null && (id == suffix || id.endsWith(":id/$suffix") || id.endsWith("/$suffix"))) {
            val rect = Rect().also { node.getBoundsInScreen(it) }
            if (rect.width() > 0 && rect.height() > 0) return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val match = findNodeByResourceIdSuffix(child, suffix)
            if (match != null) return match
        }
        return null
    }

    private fun collectEditableNodes(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        if (!node.isVisibleToUser) return
        if (node.isEditable || isEditTextClass(node)) {
            val rect = Rect().also { node.getBoundsInScreen(it) }
            if (rect.width() > 0 && rect.height() > 0) {
                out.add(node)
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectEditableNodes(child, out)
        }
    }

    private fun findClickableSelfOrAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur.isClickable) return cur
            cur = cur.parent
            depth++
        }
        return null
    }

    private fun isEditTextClass(node: AccessibilityNodeInfo): Boolean =
        node.className?.toString()?.contains("EditText", ignoreCase = true) == true

    private data class NodeCandidate(
        val node: AccessibilityNodeInfo,
        val clickableTarget: AccessibilityNodeInfo?,
        val bounds: Rect,
        val label: String,
        val exactMatch: Boolean,
        val hasTextOrDescMatch: Boolean,
        val isClickableOrHasClickableParent: Boolean
    )

    internal enum class CandidateRootRejection {
        NONE,
        EMPTY,
        UNKNOWN_PACKAGE,
        BLOCKED_PACKAGE
    }

    internal data class CandidateRootCollection<T>(
        val roots: List<T>,
        val rejection: CandidateRootRejection = CandidateRootRejection.NONE
    ) {
        val isRejected: Boolean get() = rejection != CandidateRootRejection.NONE
    }

    companion object {
        private const val MAX_NODES = 120
        private const val MAX_TEXT_CHARS = 240

        private val _instance = MutableStateFlow<PrivaAccessibilityService?>(null)
        val instance: StateFlow<PrivaAccessibilityService?> = _instance.asStateFlow()

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        internal fun isUnknownPackageName(pkg: String?): Boolean {
            val clean = pkg?.trim().orEmpty()
            return clean.isBlank() || clean.equals("unknown", ignoreCase = true)
        }

        /**
         * Production root-collection path shared by Accessibility capture and tap actions.
         * Fails closed BEFORE any filtering or tree traversal whenever ANY window root has
         * a null, blank, or "unknown" packageName so mixed windows can never bypass blocking.
         */
        internal fun <T> collectCandidateRootsFailClosed(
            windowRoots: List<T>,
            activeRoot: T?,
            ownPackage: String,
            excludeOwnApp: Boolean,
            packageOf: (T) -> String?
        ): CandidateRootCollection<T> {
            if (windowRoots.any { isUnknownPackageName(packageOf(it)) }) {
                return CandidateRootCollection(emptyList(), CandidateRootRejection.UNKNOWN_PACKAGE)
            }
            val nonSystemWindowRoots = windowRoots.filter { root ->
                packageOf(root)?.trim() != "com.android.systemui"
            }
            val filtered = if (excludeOwnApp) {
                nonSystemWindowRoots.filter { packageOf(it)?.trim() != ownPackage }
            } else {
                nonSystemWindowRoots
            }
            if (filtered.isNotEmpty()) {
                return CandidateRootCollection(filtered, CandidateRootRejection.NONE)
            }

            if (activeRoot == null) {
                return CandidateRootCollection(emptyList(), CandidateRootRejection.EMPTY)
            }
            val activePkg = packageOf(activeRoot)?.trim().orEmpty()
            if (isUnknownPackageName(activePkg)) {
                return CandidateRootCollection(emptyList(), CandidateRootRejection.UNKNOWN_PACKAGE)
            }
            if (excludeOwnApp && activePkg == ownPackage) {
                return CandidateRootCollection(emptyList(), CandidateRootRejection.EMPTY)
            }
            return CandidateRootCollection(listOf(activeRoot), CandidateRootRejection.NONE)
        }

        internal fun <T> resolveTapTextCandidateRoots(
            windowRoots: List<T>,
            activeRoot: T?,
            ownPackage: String,
            excludeOwnApp: Boolean,
            customBlocked: Set<String>,
            packageOf: (T) -> String?
        ): CandidateRootCollection<T> {
            val collected = collectCandidateRootsFailClosed(
                windowRoots = windowRoots,
                activeRoot = activeRoot,
                ownPackage = ownPackage,
                excludeOwnApp = excludeOwnApp,
                packageOf = packageOf
            )
            if (collected.isRejected) return collected
            if (isTapTextBlockedPackage(collected.roots.map(packageOf), customBlocked)) {
                return CandidateRootCollection(emptyList(), CandidateRootRejection.BLOCKED_PACKAGE)
            }
            return collected
        }

        internal fun isTapTextBlockedPackage(
            rootPackages: List<String?>,
            customBlocked: Set<String>
        ): Boolean = rootPackages.isEmpty() || rootPackages.any { pkg ->
            val clean = pkg?.trim().orEmpty()
            isUnknownPackageName(clean) ||
                PrivacyRedactor.isSensitivePackage(clean, customBlocked)
        }

        internal fun formatTapTextResult(
            found: Boolean,
            success: Boolean,
            viaGesture: Boolean,
            blocked: Boolean
        ): String = when {
            blocked -> "Blocked on protected screen"
            !found -> "No matching UI element found"
            success && viaGesture -> "Tapped matching UI element via gesture"
            success -> "Clicked matching UI element"
            else -> "Failed clicking matching UI element"
        }
    }
}
