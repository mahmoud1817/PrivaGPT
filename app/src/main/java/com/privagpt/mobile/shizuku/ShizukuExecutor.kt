package com.privagpt.mobile.shizuku

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.PersistableBundle
import android.os.SystemClock
import android.view.KeyEvent
import com.privagpt.mobile.BuildConfig
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.UiAutomatorXmlParser
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.domain.tools.ShellSanitizer
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.Locale

data class ShizukuUiState(
    val shizukuInstalled: Boolean = false,
    val binderAlive: Boolean = false,
    val permissionGranted: Boolean = false,
    val userServiceBound: Boolean = false,
    val serviceUid: Int = -1,
    val lastPingMs: Double? = null,
    val appOpsAutoGranted: Boolean = false,
    val statusMessage: String = "Waiting for Shizuku..."
)

data class ToolExecutionResult(
    val success: Boolean,
    val toolName: String,
    val output: String,
    val latencyMs: Long
)

class ShizukuExecutor(context: Context) {

    private val appContext = context.applicationContext
    private val executorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ShizukuUiState())
    val state: StateFlow<ShizukuUiState> = _state.asStateFlow()

    @Volatile
    private var userService: IPrivaUserService? = null

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, PrivaUserService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("privagpt_user_service")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = IPrivaUserService.Stub.asInterface(service)
            userService = stub
            _state.update {
                it.copy(
                    userServiceBound = true,
                    statusMessage = "Connecting to Shizuku UserService..."
                )
            }
            executorScope.launch {
                val uid = runCatching { stub.uid }.getOrDefault(-1)
                val appOpsOk = runCatching { stub.grantSelfAppOps(BuildConfig.APPLICATION_ID) }.getOrDefault(false)
                val pingStart = SystemClock.elapsedRealtimeNanos()
                runCatching { stub.pingLatencyUs() }
                val pingMs = (SystemClock.elapsedRealtimeNanos() - pingStart) / 1_000_000.0
                if (userService !== stub) return@launch

                _state.update {
                    it.copy(
                        userServiceBound = true,
                        serviceUid = uid,
                        lastPingMs = pingMs,
                        appOpsAutoGranted = appOpsOk,
                        statusMessage = "Connected (uid=$uid, ping=${String.format(Locale.US, "%.2f", pingMs)}ms)"
                    )
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            userService = null
            _state.update {
                it.copy(
                    userServiceBound = false,
                    serviceUid = -1,
                    statusMessage = "Shizuku UserService disconnected"
                )
            }
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatusAndAutoBind()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        userService = null
        _state.update {
            it.copy(
                binderAlive = false,
                userServiceBound = false,
                statusMessage = "Shizuku binder dead - open Shizuku app"
            )
        }
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_PERMISSION_REQ_CODE) {
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            _state.update { it.copy(permissionGranted = granted) }
            if (granted) bindUserService()
        }
    }

    init {
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        refreshStatusAndAutoBind()
    }

    fun refreshStatusAndAutoBind() {
        val installed = isShizukuAppInstalled()
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = if (alive) {
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        } else {
            false
        }

        _state.update {
            it.copy(
                shizukuInstalled = installed,
                binderAlive = alive,
                permissionGranted = granted,
                statusMessage = when {
                    !alive && !installed -> "Shizuku not installed (Mode 2 & 3 still work)"
                    !alive -> "Shizuku installed but service not running"
                    !granted -> "Shizuku ready - tap to grant permission"
                    userService != null -> "Connected (uid=${it.serviceUid})"
                    else -> "Permission granted - binding UserService..."
                }
            )
        }

        if (alive && granted && userService == null) {
            bindUserService()
        }
    }

    fun requestPermissionOrBind() {
        refreshStatusAndAutoBind()
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return
        val granted = runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        if (!granted) {
            if (!Shizuku.shouldShowRequestPermissionRationale()) {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQ_CODE)
            } else {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQ_CODE)
            }
        } else {
            bindUserService()
        }
    }

    fun bindUserService() {
        if (userService != null) return
        runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }.onFailure { err ->
            _state.update {
                it.copy(statusMessage = "Bind failed: ${err.message}")
            }
        }
    }

    suspend fun benchmarkRoundtripMs(): Double? = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext null
        val start = SystemClock.elapsedRealtimeNanos()
        runCatching { svc.pingLatencyUs() }.getOrNull() ?: return@withContext null
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
        _state.update { it.copy(lastPingMs = elapsedMs) }
        elapsedMs
    }

    suspend fun grantSelfAppOps(): Boolean = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext false
        val ok = runCatching { svc.grantSelfAppOps(BuildConfig.APPLICATION_ID) }.getOrDefault(false)
        _state.update { it.copy(appOpsAutoGranted = ok) }
        ok
    }

    suspend fun captureFreshUiSnapshot(
        redactSensitive: Boolean = true,
        customBlockedPackages: Set<String> = emptySet(),
        excludeOwnApp: Boolean = true
    ): ScreenSnapshot? = withContext(Dispatchers.IO) {
        val a11y = PrivaAccessibilityService.instance.value
        val fastSnap = a11y?.captureSnapshot(
            redactSensitive = redactSensitive,
            customBlockedPackages = customBlockedPackages,
            excludeOwnApp = excludeOwnApp
        )
        if (fastSnap != null && (fastSnap.blockedApp || fastSnap.nodes.isNotEmpty())) {
            return@withContext fastSnap
        }
        // Skip blocking uiautomator dump when Accessibility already confirms PrivaGPT itself is the foreground window
        if (excludeOwnApp && a11y != null && a11y.isOwnAppForeground()) {
            return@withContext null
        }

        val svc = userService ?: return@withContext fastSnap
        val xml = runCatching { svc.dumpUiXml() }.getOrDefault("")
        if (xml.isBlank()) return@withContext fastSnap
        val parsed = UiAutomatorXmlParser.parse(xml, redactSensitive, customBlockedPackages)
        if (excludeOwnApp && parsed.pkg == BuildConfig.APPLICATION_ID) {
            return@withContext null
        }
        parsed
    }

    suspend fun executeBuiltInTool(toolName: String, args: Map<String, String>): ToolExecutionResult =
        withContext(Dispatchers.IO) {
            val start = SystemClock.elapsedRealtime()
            val a11y = PrivaAccessibilityService.instance.value
            val svc = userService

            // Accessibility handles UI automation directly in <5ms even without Shizuku
            val a11yHandled: Pair<Boolean, String>? = when (toolName.lowercase(Locale.ROOT)) {
                "tap_text" -> {
                    val needle = args["text"].orEmpty().trim()
                    if (needle.isBlank()) {
                        false to "Missing text to match"
                    } else {
                        a11y?.tapText(needle, excludeOwnApp = true)
                    }
                }
                "tap_node" -> {
                    val x = args["x"]?.toIntOrNull()
                    val y = args["y"]?.toIntOrNull()
                    if (x == null || y == null) {
                        false to "Missing integer x/y coordinates"
                    } else {
                        a11y?.let {
                            val ok = it.tapCoordinates(x, y)
                            ok to if (ok) "Tapped ($x, $y) via Accessibility" else "Accessibility tap failed at ($x, $y)"
                        }
                    }
                }
                "swipe" -> {
                    val x1 = args["x1"]?.toIntOrNull()
                    val y1 = args["y1"]?.toIntOrNull()
                    val x2 = args["x2"]?.toIntOrNull()
                    val y2 = args["y2"]?.toIntOrNull()
                    val dur = args["durationMs"]?.toIntOrNull() ?: 280
                    if (x1 == null || y1 == null || x2 == null || y2 == null) {
                        false to "Missing x1/y1/x2/y2 coordinates"
                    } else {
                        a11y?.let {
                            val ok = it.swipeCoordinates(x1, y1, x2, y2, dur)
                            ok to if (ok) "Swiped via Accessibility in ${dur}ms" else "Accessibility swipe failed"
                        }
                    }
                }
                "input_text" -> {
                    val txt = args["text"].orEmpty()
                    if (txt.isEmpty()) {
                        true to "Empty text (no-op)"
                    } else {
                        val hint = args["targetHint"] ?: args["hint"]
                        val res = a11y?.inputTextIntoFocusedOrFirstEditable(txt, targetHint = hint, excludeOwnApp = true)
                        if (res != null && (res.first || isSecurityInputRejection(res.second))) res else null
                    }
                }
                "scroll" -> {
                    val dir = args["direction"].orEmpty().ifBlank { "down" }
                    a11y?.scrollDirection(dir, excludeOwnApp = true)
                }
                "back" -> {
                    a11y?.let {
                        val ok = it.performGlobal(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                        ok to if (ok) "Navigated Back" else "Back action failed"
                    }
                }
                "home" -> {
                    a11y?.let {
                        val ok = it.performGlobal(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
                        ok to if (ok) "Returned to Home screen" else "Home action failed"
                    }
                }
                "press_key" -> {
                    val keyCode = args["keyCode"]?.toIntOrNull()
                    if (keyCode != null && a11y != null) {
                        val globalAction = when (keyCode) {
                            KeyEvent.KEYCODE_BACK -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
                            KeyEvent.KEYCODE_HOME -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
                            KeyEvent.KEYCODE_APP_SWITCH -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
                            else -> null
                        }
                        globalAction?.let { act ->
                            val ok = a11y.performGlobal(act)
                            ok to if (ok) "Performed global action keyCode=$keyCode" else "Global action failed"
                        }
                    } else null
                }
                else -> null
            }

            if (a11yHandled != null) {
                return@withContext ToolExecutionResult(
                    success = a11yHandled.first,
                    toolName = toolName,
                    output = a11yHandled.second,
                    latencyMs = SystemClock.elapsedRealtime() - start
                )
            }

            if (svc == null) {
                return@withContext ToolExecutionResult(
                    success = false,
                    toolName = toolName,
                    output = "Enable PrivaGPT Accessibility Service or bind Shizuku to run '$toolName'.",
                    latencyMs = SystemClock.elapsedRealtime() - start
                )
            }

            val result: Pair<Boolean, String> = runCatching {
                when (toolName.lowercase(Locale.ROOT)) {
                    "tap_text" -> {
                        val needle = args["text"].orEmpty().trim()
                        if (needle.isBlank()) {
                            false to "Missing text to match"
                        } else {
                            val (_, customBlocked) = SecureKeyStore.readPrivacySettings(appContext)
                            val xml = runCatching { svc.dumpUiXml() }.getOrDefault("")
                            val snap = UiAutomatorXmlParser.parse(
                                xml = xml,
                                redactSensitive = true,
                                customBlockedPackages = customBlocked
                            )
                            if (snap.blockedApp) {
                                false to "Blocked: target screen is a protected app"
                            } else if (snap.pkg == BuildConfig.APPLICATION_ID) {
                                false to "PrivaGPT itself is still in foreground. Open the target app first or enable Accessibility Service."
                            } else {
                                val candidate = snap.nodes
                                    .filter { n ->
                                        (n.text?.contains(needle, ignoreCase = true) == true) ||
                                            (n.desc?.contains(needle, ignoreCase = true) == true)
                                    }
                                    .sortedWith(
                                        compareByDescending<com.privagpt.mobile.core.perception.ScreenNode> {
                                            it.text.equals(needle, ignoreCase = true) || it.desc.equals(needle, ignoreCase = true)
                                        }.thenByDescending { it.clickable || it.editable }
                                    )
                                    .firstOrNull()
                                if (candidate != null && candidate.center.size >= 2) {
                                    val cx = candidate.center[0]
                                    val cy = candidate.center[1]
                                    val ok = svc.tapNode(cx, cy)
                                    ok to if (ok) {
                                        "Tapped matching UI element at ($cx, $cy)"
                                    } else {
                                        "Failed tap at ($cx, $cy)"
                                    }
                                } else {
                                    false to "No matching UI element found"
                                }
                            }
                        }
                    }
                    "tap_node" -> {
                        val x = args["x"]?.toIntOrNull()
                        val y = args["y"]?.toIntOrNull()
                        if (x == null || y == null) {
                            false to "Missing integer x/y coordinates"
                        } else {
                            val ok = svc.tapNode(x, y)
                            ok to if (ok) "Tapped ($x, $y)" else "Tap injection failed at ($x, $y)"
                        }
                    }
                    "swipe" -> {
                        val x1 = args["x1"]?.toIntOrNull()
                        val y1 = args["y1"]?.toIntOrNull()
                        val x2 = args["x2"]?.toIntOrNull()
                        val y2 = args["y2"]?.toIntOrNull()
                        val dur = args["durationMs"]?.toIntOrNull() ?: 280
                        if (x1 == null || y1 == null || x2 == null || y2 == null) {
                            false to "Missing x1/y1/x2/y2 coordinates"
                        } else {
                            val ok = svc.swipe(x1, y1, x2, y2, dur)
                            ok to if (ok) "Swiped ($x1,$y1)->($x2,$y2) in ${dur}ms" else "Swipe failed"
                        }
                    }
                    "input_text" -> {
                        val txt = args["text"].orEmpty()
                        val (_, customBlocked) = SecureKeyStore.readPrivacySettings(appContext)
                        val verifiedSnap = captureFreshUiSnapshot(
                            redactSensitive = true,
                            customBlockedPackages = customBlocked,
                            excludeOwnApp = true
                        )
                        if (!canFallbackToShizukuInput(a11yResult = null, snapshot = verifiedSnap)) {
                            false to "Blocked: could not verify target screen safely"
                        } else {
                            var ok = svc.inputText(txt)
                            if (!ok && txt.isNotEmpty()) {
                                // Unified protected app-process clipboard + Shizuku KEYCODE_PASTE fallback for non-ASCII / Arabic
                                var wroteClipboard = false
                                try {
                                    withContext(Dispatchers.Main) {
                                        runCatching {
                                            val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            val clip = ClipData.newPlainText("privagpt", txt).apply {
                                                description.extras = PersistableBundle().apply {
                                                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                                                }
                                            }
                                            cm.setPrimaryClip(clip)
                                            wroteClipboard = true
                                        }
                                    }
                                    if (wroteClipboard) {
                                        ok = svc.pressKey(KeyEvent.KEYCODE_PASTE)
                                        delay(400L)
                                    }
                                } finally {
                                    if (wroteClipboard) {
                                        withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) {
                                            runCatching {
                                                val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                                    cm.clearPrimaryClip()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            ok to if (ok) "Typed '${txt.take(40)}'" else "Text input failed (tap an input field first)"
                        }
                    }
                    "scroll" -> {
                        val dir = args["direction"].orEmpty().trim().lowercase(Locale.ROOT).ifBlank { "down" }
                        val dm = appContext.resources.displayMetrics
                        val w = dm.widthPixels.coerceAtLeast(720)
                        val h = dm.heightPixels.coerceAtLeast(1280)
                        val ok = when (dir) {
                            "down", "forward" -> svc.swipe(w / 2, (h * 0.75f).toInt(), w / 2, (h * 0.28f).toInt(), 320)
                            "up", "backward" -> svc.swipe(w / 2, (h * 0.28f).toInt(), w / 2, (h * 0.75f).toInt(), 320)
                            "left" -> svc.swipe((w * 0.80f).toInt(), h / 2, (w * 0.20f).toInt(), h / 2, 280)
                            "right" -> svc.swipe((w * 0.20f).toInt(), h / 2, (w * 0.80f).toInt(), h / 2, 280)
                            else -> false
                        }
                        ok to if (ok) "Scrolled $dir via Shizuku" else "Scroll $dir failed"
                    }
                    "back" -> {
                        val ok = svc.pressKey(KeyEvent.KEYCODE_BACK)
                        ok to if (ok) "Navigated Back via Shizuku" else "Back action failed"
                    }
                    "home" -> {
                        val ok = svc.pressKey(KeyEvent.KEYCODE_HOME)
                        ok to if (ok) "Returned to Home via Shizuku" else "Home action failed"
                    }
                    "press_key" -> {
                        val keyCode = args["keyCode"]?.toIntOrNull()
                        if (keyCode == null) {
                            false to "Missing integer keyCode"
                        } else {
                            val ok = svc.pressKey(keyCode)
                            ok to if (ok) "Pressed keyCode=$keyCode" else "Key injection failed"
                        }
                    }
                    "launch_app" -> {
                        val pkg = args["packageName"].orEmpty()
                        val ok = svc.launchApp(pkg)
                        ok to if (ok) "Launched $pkg" else "Failed to launch $pkg"
                    }
                    "force_stop_app" -> {
                        val pkg = args["packageName"].orEmpty()
                        val ok = svc.forceStopApp(pkg)
                        ok to if (ok) "Force-stopped $pkg" else "Blocked or failed force-stop for $pkg"
                    }
                    "set_system_setting" -> {
                        val table = args["table"].orEmpty()
                        val key = args["key"].orEmpty()
                        val value = args["value"].orEmpty()
                        val ok = svc.setSystemSetting(table, key, value)
                        ok to if (ok) "Updated settings[$table/$key]=$value" else "Invalid or failed setting update"
                    }
                    "run_shell" -> {
                        val cmd = args["command"].orEmpty()
                        val out = svc.runShellCommand(cmd, 8000)
                        val ok = !out.startsWith("BLOCKED:") && !out.startsWith("EXIT(") && !out.startsWith("ERROR:")
                        ok to out.ifBlank { "(command completed with empty stdout)" }
                    }
                    else -> false to "Unknown built-in tool: $toolName"
                }
            }.getOrElse { err ->
                false to "Binder exception: ${err.message}"
            }

            ToolExecutionResult(
                success = result.first,
                toolName = toolName,
                output = result.second,
                latencyMs = SystemClock.elapsedRealtime() - start
            )
        }

    suspend fun executeCustomShellTemplate(
        toolName: String,
        template: String,
        args: Map<String, String>
    ): ToolExecutionResult = withContext(Dispatchers.IO) {
        val start = SystemClock.elapsedRealtime()
        val rendered = ShellSanitizer.renderSafeCommand(template, args)
            .getOrElse { err ->
                return@withContext ToolExecutionResult(
                    success = false,
                    toolName = toolName,
                    output = "Sanitization blocked execution: ${err.message}",
                    latencyMs = SystemClock.elapsedRealtime() - start
                )
            }
        val svc = userService
            ?: return@withContext ToolExecutionResult(
                success = false,
                toolName = toolName,
                output = "Shizuku UserService is not bound.",
                latencyMs = SystemClock.elapsedRealtime() - start
            )

        val out = runCatching { svc.runShellCommand(rendered, 8000) }
            .getOrElse { "Binder error: ${it.message}" }
        val ok = !out.startsWith("BLOCKED:") && !out.startsWith("EXIT(") && !out.startsWith("ERROR:")
        ToolExecutionResult(
            success = ok,
            toolName = toolName,
            output = "Cmd: $rendered\n${out.ifBlank { "(ok)" }}",
            latencyMs = SystemClock.elapsedRealtime() - start
        )
    }

    suspend fun captureScreenFile(outputPath: String): String? = withContext(Dispatchers.IO) {
        val svc = userService ?: return@withContext null
        val res = runCatching { svc.captureScreenToFile(outputPath) }.getOrDefault("")
        if (res.startsWith("/") && !res.startsWith("ERROR:")) res else null
    }

    /**
     * Runs a shell command through the privileged Shizuku UserService (uid=2000), returning stdout on success.
     */
    suspend fun runPrivilegedShell(command: String, timeoutMs: Int = 12_000): Result<String> =
        withContext(Dispatchers.IO) {
            val svc = userService
                ?: return@withContext Result.failure(IllegalStateException("Shizuku UserService is not bound."))
            val out = runCatching { svc.runShellCommand(command, timeoutMs.coerceIn(500, 15_000)) }
                .getOrElse { return@withContext Result.failure(it) }
            if (out.startsWith("BLOCKED:") || out.startsWith("ERROR:")) {
                Result.failure(IllegalStateException(out))
            } else {
                Result.success(out)
            }
        }

    private fun isShizukuAppInstalled(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.packageManager.getPackageInfo("moe.shizuku.privileged.api", PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
        }
        true
    }.getOrDefault(false)

    fun dispose() {
        executorScope.cancel()
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        runCatching { Shizuku.unbindUserService(userServiceArgs, serviceConnection, true) }
    }

    companion object {
        private const val SHIZUKU_PERMISSION_REQ_CODE = 20001

        internal fun isSecurityInputRejection(message: String?): Boolean {
            if (message.isNullOrBlank()) return false
            val lower = message.lowercase(Locale.ROOT)
            return lower.contains("blocked") ||
                lower.contains("protected") ||
                lower.contains("sensitive") ||
                lower.contains("password") ||
                lower.contains("محمي") ||
                lower.contains("كلمة مرور")
        }

        internal fun canFallbackToShizukuInput(
            a11yResult: Pair<Boolean, String>?,
            snapshot: ScreenSnapshot?
        ): Boolean {
            if (a11yResult != null && !a11yResult.first && isSecurityInputRejection(a11yResult.second)) {
                return false
            }
            if (snapshot == null || snapshot.blockedApp || snapshot.redactedCount > 0) {
                return false
            }
            return true
        }
    }
}
