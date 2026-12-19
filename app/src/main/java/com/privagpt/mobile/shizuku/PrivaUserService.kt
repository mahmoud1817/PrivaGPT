package com.privagpt.mobile.shizuku

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.Context
import android.hardware.input.InputManager
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.annotation.Keep
import com.privagpt.mobile.BuildConfig
import java.io.File
import java.lang.reflect.Method
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Persistent Shizuku UserService running under uid=2000 (shell).
 * Injects MotionEvents/KeyEvents directly via Binder Hidden APIs inside the same process (<50ms),
 * and enforces strict package-safety guardrails for Honor MagicOS / system packages.
 */
@Keep
class PrivaUserService : IPrivaUserService.Stub {

    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) {
        cleanupStaleSiblings()
        initInputInjector()
    }

    constructor() {
        cleanupStaleSiblings()
        initInputInjector()
    }

    private fun cleanupStaleSiblings() {
        runCatching {
            val myPid = Process.myPid()
            val res = execSync("pidof $OWN_PACKAGE:privagpt_user_service", 1500)
            if (res.first == 0 && res.second.isNotBlank()) {
                res.second.split(Regex("\\s+"))
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it > 0 && it != myPid }
                    .forEach { stalePid ->
                        runCatching { Process.killProcess(stalePid) }
                    }
            }
        }
    }

    private var inputManagerInstance: Any? = null
    private var injectInputEventMethod: Method? = null

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun initInputInjector() {
        runCatching {
            // Android 14+ moved InputManager.injectInputEvent to InputManagerGlobal
            val globalClass = Class.forName("android.hardware.input.InputManagerGlobal")
            val getInstance = globalClass.getMethod("getInstance")
            inputManagerInstance = getInstance.invoke(null)
            injectInputEventMethod = globalClass.getMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType
            )
            Log.i(TAG, "Bound InputManagerGlobal.injectInputEvent")
        }.onFailure {
            runCatching {
                val imClass = InputManager::class.java
                val getInstance = imClass.getMethod("getInstance")
                inputManagerInstance = getInstance.invoke(null)
                injectInputEventMethod = imClass.getMethod(
                    "injectInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType
                )
                Log.i(TAG, "Bound InputManager.injectInputEvent")
            }.onFailure { err ->
                Log.w(TAG, "Direct InputManager reflection unavailable, shell fallback active", err)
            }
        }
    }

    private fun inject(event: InputEvent, mode: Int = INJECT_MODE_WAIT_FOR_FINISH): Boolean {
        val instance = inputManagerInstance ?: return false
        val method = injectInputEventMethod ?: return false
        return runCatching {
            method.invoke(instance, event, mode) as? Boolean ?: false
        }.getOrDefault(false)
    }

    override fun getUid(): Int = Process.myUid()

    override fun pingLatencyUs(): Long = SystemClock.elapsedRealtimeNanos() / 1_000L

    override fun tapNode(x: Int, y: Int): Boolean {
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat(), 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        val downOk = inject(down)
        down.recycle()

        if (!downOk) {
            return execSync("input tap $x $y", 3000).first == 0
        }

        SystemClock.sleep(16)
        val upTime = SystemClock.uptimeMillis()
        val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x.toFloat(), y.toFloat(), 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        val upOk = inject(up)
        up.recycle()
        return upOk
    }

    override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): Boolean {
        val clampedDuration = durationMs.coerceIn(60, 2500)
        val steps = (clampedDuration / 16).coerceIn(4, 40)
        val downTime = SystemClock.uptimeMillis()

        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x1.toFloat(), y1.toFloat(), 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        if (!inject(down, INJECT_MODE_ASYNC)) {
            down.recycle()
            return execSync("input swipe $x1 $y1 $x2 $y2 $clampedDuration", 4000).first == 0
        }
        down.recycle()

        val sleepStep = (clampedDuration / steps).toLong().coerceAtLeast(8L)
        for (i in 1..steps) {
            SystemClock.sleep(sleepStep)
            val progress = i.toFloat() / steps.toFloat()
            val cx = x1 + (x2 - x1) * progress
            val cy = y1 + (y2 - y1) * progress
            val move = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, cx, cy, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            inject(move, INJECT_MODE_ASYNC)
            move.recycle()
        }

        val up = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x2.toFloat(), y2.toFloat(), 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        val ok = inject(up, INJECT_MODE_WAIT_FOR_FINISH)
        up.recycle()
        return ok
    }

    override fun pressKey(keyCode: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
        val up = KeyEvent(now, now + 10, KeyEvent.ACTION_UP, keyCode, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
        val ok = inject(down) && inject(up)
        return if (ok) true else execSync("input keyevent $keyCode", 3000).first == 0
    }

    override fun inputText(text: String?): Boolean {
        val safe = text.orEmpty()
        if (safe.isEmpty()) return true
        // Only direct ASCII shell input runs in the Shizuku process; Unicode/Arabic returns false
        // so ShizukuExecutor routes it through the unified protected clipboard (EXTRA_IS_SENSITIVE + clearPrimaryClip).
        if (!canUseDirectAsciiShellInput(safe)) {
            return false
        }
        val escaped = safe
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("$", "\\$")
            .replace("`", "\\`")
            .replace(" ", "%s")
        return execSync("input text \"$escaped\"", 4000).first == 0
    }

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun setClipboardViaBinder(text: String): Boolean = runCatching {
        val smClass = Class.forName("android.os.ServiceManager")
        val binder = smClass.getMethod("getService", String::class.java).invoke(null, "clipboard") as? IBinder
            ?: return@runCatching false
        val stubClass = Class.forName("android.content.IClipboard\$Stub")
        val clipboard = stubClass.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            ?: return@runCatching false
        val clip = ClipData.newPlainText("privagpt", text)
        val method = clipboard.javaClass.methods
            .filter { it.name == "setPrimaryClip" }
            .sortedBy { it.parameterTypes.size }
            .firstOrNull { m ->
                val pts = m.parameterTypes
                pts.isNotEmpty() && pts[0] == ClipData::class.java
            } ?: return@runCatching false

        val args = method.parameterTypes.mapIndexed { index, param ->
            when {
                index == 0 -> clip
                param == String::class.java -> if (index == 1) "com.android.shell" else null
                param == Int::class.javaPrimitiveType || param == Integer::class.java -> 0
                param == Boolean::class.javaPrimitiveType || param == java.lang.Boolean::class.java -> false
                else -> null
            }
        }.toTypedArray()
        method.invoke(clipboard, *args)
        true
    }.onFailure { err ->
        Log.w(TAG, "Binder IClipboard.setPrimaryClip fallback failed", err)
    }.getOrDefault(false)

    override fun launchApp(packageName: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (!SAFE_PKG_REGEX.matches(pkg)) return false
        val resolved = execSync("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER $pkg", 3000)
        if (resolved.first == 0) {
            val component = resolved.second.lineSequence().lastOrNull { it.contains('/') }?.trim()
            if (!component.isNullOrBlank()) {
                val started = execSync("am start -n '$component' --activity-clear-top", 4000)
                if (started.first == 0 && !started.second.contains("Error", ignoreCase = true)) {
                    return true
                }
            }
        }
        val code = execSync("monkey -p $pkg -c android.intent.category.LAUNCHER 1", 4000).first
        return code == 0
    }

    override fun forceStopApp(packageName: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (!SAFE_PKG_REGEX.matches(pkg)) return false
        if (isProtectedPackage(pkg)) {
            Log.w(TAG, "Blocked forceStopApp on protected system/Honor package: $pkg")
            return false
        }
        return execSync("am force-stop $pkg", 4000).first == 0
    }

    override fun setSystemSetting(table: String?, key: String?, value: String?): Boolean {
        val tbl = table?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val k = key?.trim().orEmpty()
        val v = value?.trim().orEmpty()
        if (tbl !in ALLOWED_SETTING_TABLES) return false
        if (!SAFE_SETTING_KEY_REGEX.matches(k)) return false
        if (v.length > 128 || v.contains(';') || v.contains('&') || v.contains('|') || v.contains('`')) return false
        val quotedVal = "'" + v.replace("'", "'\\''") + "'"
        return execSync("settings put $tbl $k $quotedVal", 3000).first == 0
    }

    override fun grantSelfAppOps(packageName: String?): Boolean {
        if (packageName != OWN_PACKAGE) {
            Log.w(TAG, "Refused grantSelfAppOps for non-self package: $packageName")
            return false
        }
        // Only grant PROJECT_MEDIA AppOp for explicit user-triggered Shizuku media projection.
        // Never silently grant runtime permissions (Contacts, Mic, Notifications) or force-enable Accessibility.
        val mediaRes = execSync("appops set $OWN_PACKAGE PROJECT_MEDIA allow", 3000)
        return mediaRes.first == 0
    }

    override fun dumpUiXml(): String {
        val outPath = "/data/local/tmp/privagpt_ui_dump.xml"
        return try {
            val res = execSync("uiautomator dump --compressed $outPath", 5000)
            if (res.first != 0) {
                // Fallback without --compressed on some ROMs
                execSync("uiautomator dump $outPath", 5000)
            }
            val file = File(outPath)
            if (file.exists() && file.canRead()) {
                runCatching { file.readText() }.getOrDefault("")
            } else {
                execSync("cat $outPath", 3000).second
            }
        } finally {
            runCatching { File(outPath).delete() }
            execSync("rm -f /data/local/tmp/privagpt_ui_dump.xml", 1500)
        }
    }

    override fun captureScreenToFile(outputPath: String?): String {
        val canonical = resolveAllowedCapturePath(outputPath) ?: return "ERROR: invalid path"
        val quoted = "'" + canonical.replace("'", "'\\''") + "'"
        val res = execSync("screencap -p $quoted", 5000)
        return if (res.first == 0) canonical else "ERROR: ${res.second}"
    }

    override fun runShellCommand(command: String?, timeoutMs: Int): String {
        val cmd = command?.trim().orEmpty()
        if (cmd.isEmpty()) return "ERROR: empty command"
        if (isDangerousCommand(cmd)) {
            return "BLOCKED: Safety guardrail prevented modifying system/Honor packages or destructive shell execution."
        }
        val (code, output) = execSync(cmd, timeoutMs.coerceIn(500, 15_000))
        return if (code == 0) output else "EXIT($code): $output"
    }

    override fun destroy() {
        exitProcess(0)
    }

    private fun isProtectedPackage(pkg: String): Boolean {
        val lower = pkg.lowercase(Locale.ROOT)
        return PROTECTED_PREFIXES.any { lower == it || lower.startsWith(it) }
    }

    private fun execSync(command: String, timeoutMs: Int): Pair<Int, String> =
        execProcess(ProcessBuilder("sh", "-c", command), timeoutMs)

    companion object {
        private const val TAG = "PrivaUserService"
        private val OWN_PACKAGE = BuildConfig.APPLICATION_ID
        private const val INJECT_MODE_ASYNC = 0
        private const val INJECT_MODE_WAIT_FOR_FINISH = 2
        internal const val MAX_STDOUT_CHARS = 512 * 1024

        private val SAFE_PKG_REGEX = Regex("^[A-Za-z0-9_.]+$")
        private val SAFE_SETTING_KEY_REGEX = Regex("^[A-Za-z0-9_.-]+$")
        private val ALLOWED_SETTING_TABLES = setOf("system", "secure", "global")

        private val PROTECTED_PREFIXES = listOf(
            OWN_PACKAGE.lowercase(Locale.ROOT),
            "com.privagpt.mobile",
            "com.hihonor.",
            "com.huawei.",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.providers.",
            "android",
            "moe.shizuku.privileged.api"
        ).distinct()

        private val BLOCKED_CMD_PATTERNS = listOf(
            "rm -rf /",
            "rm -rf /system",
            "rm -rf /data",
            "pm uninstall",
            "pm disable",
            "pm clear",
            "cmd package uninstall",
            "cmd package disable",
            "cmd package clear",
            "dd if=",
            "mkfs",
            "mount ",
            "reboot",
            "svc power shutdown"
        )

        private val PROTECTED_RM_ROOTS = setOf("/", "/data", "/system", "/sdcard", "/storage")

        internal fun resolveAllowedCapturePath(outputPath: String?): String? {
            val target = outputPath?.trim().orEmpty()
            if (target.isBlank() || !target.startsWith("/")) return null
            if (target.split('/').any { it == ".." }) return null
            val canonical = runCatching { File(target).canonicalPath }.getOrNull() ?: return null
            val allowedPrefixes = listOf(
                "/data/local/tmp/privagpt_",
                "/sdcard/Android/data/$OWN_PACKAGE/cache/",
                "/storage/emulated/0/Android/data/$OWN_PACKAGE/cache/"
            )
            val lowerCanonical = canonical.lowercase(Locale.ROOT)
            val allowedExt = lowerCanonical.endsWith(".png") || lowerCanonical.endsWith(".jpg")
            if (!allowedExt || allowedPrefixes.none { canonical.startsWith(it) }) return null
            return canonical
        }

        internal fun isDangerousCommand(cmd: String): Boolean {
            val normalized = cmd.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
            if (normalized.contains("com.hihonor") || normalized.contains("com.huawei")) {
                if (normalized.contains("disable") || normalized.contains("uninstall") ||
                    normalized.contains("force-stop") || normalized.contains("clear")
                ) {
                    return true
                }
            }
            if (BLOCKED_CMD_PATTERNS.any { normalized.contains(it) }) return true
            return containsDangerousRm(normalized)
        }

        private fun containsDangerousRm(normalized: String): Boolean {
            return normalized.split(Regex("""[;&|\n()]+""")).any { segment ->
                val tokens = segment.trim().split(' ').filter { it.isNotEmpty() }
                if (tokens.isEmpty()) return@any false
                val cmdIndex = when {
                    tokens[0] == "rm" || tokens[0].endsWith("/rm") -> 0
                    tokens.size >= 2 && (tokens[0] == "busybox" || tokens[0] == "toybox") && tokens[1] == "rm" -> 1
                    else -> return@any false
                }
                tokens.drop(cmdIndex + 1).any { rawArg ->
                    val arg = rawArg.trim('\'', '"')
                    if (arg.startsWith("-")) {
                        false
                    } else {
                        PROTECTED_RM_ROOTS.any { root ->
                            arg == root || (root != "/" && arg.startsWith("$root/"))
                        }
                    }
                }
            }
        }

        internal fun execProcess(
            builder: ProcessBuilder,
            timeoutMs: Int,
            maxStdoutChars: Int = MAX_STDOUT_CHARS
        ): Pair<Int, String> = runCatching {
            val process = builder
                .redirectErrorStream(true)
                .start()
            runCatching { process.outputStream.close() }
            val buffer = StringBuilder()
            val reader = Thread({
                runCatching {
                    process.inputStream.bufferedReader().use { br ->
                        val chunk = CharArray(4096)
                        while (true) {
                            val n = br.read(chunk)
                            if (n < 0) break
                            if (buffer.length < maxStdoutChars) {
                                buffer.append(chunk, 0, minOf(n, maxStdoutChars - buffer.length))
                            }
                        }
                    }
                }
            }, "PrivaShellDrain").apply { isDaemon = true; start() }

            val finished = process.waitFor(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                reader.join(300)
                return -1 to "Command timed out after ${timeoutMs}ms"
            }
            reader.join(1000)
            process.exitValue() to buffer.toString().trim()
        }.getOrElse { err -> -1 to (err.message ?: "Execution failure") }

        internal fun canUseDirectAsciiShellInput(text: String): Boolean =
            text.isNotEmpty() && text.all { it.code in 32..126 }
    }
}
