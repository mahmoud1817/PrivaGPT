package com.privagpt.mobile.core.hardware

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.annotation.Keep
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.shizuku.ShizukuExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

enum class FreezePreset(val label: String, val description: String) {
    SAFE_BLOAT(
        label = "Freeze Bloat (Safe)",
        description = "Stops & restricts social, carrier & unused apps without dimming icons; keeps WhatsApp, Telegram, Gmail, Alarms & Adblock."
    ),
    EXTREME_AI(
        label = "Extreme AI Mode",
        description = "Stops & restricts all 3rd-party apps (keeps Keyboard, Launcher, Phone, SMS & Shizuku) to free max RAM. Note: Android/Kernel still reserves ~5.5 GB for GPU, display & OS."
    )
}

@Keep
@Serializable
data class FrozenAppRecord(
    val packageName: String,
    val appLabel: String,
    val suspended: Boolean,
    val restrictedBg: Boolean,
    val forceStopped: Boolean,
    val frozenAtMs: Long
)

data class SecondaryUserInfo(
    val userId: Int,
    val name: String,
    val isPrivateSpace: Boolean
)

data class RamBoostUiState(
    val isBusy: Boolean = false,
    val selectedPreset: FreezePreset = FreezePreset.SAFE_BLOAT,
    val deepSuspendIcons: Boolean = false,
    val frozenApps: List<FrozenAppRecord> = emptyList(),
    val secondaryUsersRunning: List<SecondaryUserInfo> = emptyList(),
    val lastBeforeAvailMb: Long? = null,
    val lastAfterAvailMb: Long? = null,
    val lastReclaimedMb: Long? = null,
    val statusMessage: String? = null
)

/**
 * Frees background RAM safely and reversibly via Shizuku (`uid=2000`) so local GGUF models
 * avoid flash page-fault thrashing, while persisting exact state for one-tap restore.
 */
class RamBoostManager(
    context: Context,
    private val keyStore: SecureKeyStore,
    private val shizukuExecutor: ShizukuExecutor
) {
    private val appContext = context.applicationContext
    private val mutex = Mutex()

    private val _state = MutableStateFlow(
        RamBoostUiState(
            frozenApps = decodeFrozenRecords(keyStore.frozenAppStatesJson)
        )
    )
    val state: StateFlow<RamBoostUiState> = _state.asStateFlow()

    fun setPreset(preset: FreezePreset) {
        _state.update { it.copy(selectedPreset = preset) }
    }

    fun setDeepSuspendIcons(enabled: Boolean) {
        _state.update { it.copy(deepSuspendIcons = enabled) }
    }

    suspend fun refreshState() = withContext(Dispatchers.IO) {
        val persisted = decodeFrozenRecords(keyStore.frozenAppStatesJson)
        val secondary = if (shizukuExecutor.state.value.userServiceBound) {
            fetchRunningSecondaryUsers()
        } else {
            emptyList()
        }
        _state.update {
            it.copy(
                frozenApps = persisted,
                secondaryUsersRunning = secondary
            )
        }
    }

    suspend fun freezeBackgroundApps(
        preset: FreezePreset,
        deepSuspendIcons: Boolean = _state.value.deepSuspendIcons
    ): Result<RamBoostUiState> = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!shizukuExecutor.state.value.userServiceBound) {
                val msg = "Bind Shizuku first to freeze and force-stop background apps safely."
                _state.update { it.copy(statusMessage = msg) }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            _state.update {
                it.copy(
                    isBusy = true,
                    selectedPreset = preset,
                    deepSuspendIcons = deepSuspendIcons,
                    statusMessage = "Stopping background apps & trimming caches..."
                )
            }

            runCatching {
                val beforeAvailMb = readAvailRamMb()
                val installedThirdParty = fetchThirdPartyPackages()
                val protectedSet = resolveDynamicProtectedPackages()
                val targets = selectFreezeTargets(
                    installedThirdParty = installedThirdParty,
                    protectedPackages = protectedSet,
                    preset = preset
                )

                val suspendedSet = mutableSetOf<String>()
                if (deepSuspendIcons) {
                    for (chunk in targets.chunked(20)) {
                        val cmd = "pm suspend --user 0 ${chunk.joinToString(" ")}"
                        val out = shizukuExecutor.runPrivilegedShell(cmd, 12_000).getOrDefault("")
                        val okInChunk = parseSuspendedPackages(out)
                        suspendedSet.addAll(okInChunk)
                        // Retry individually for partial chunk failures caused by one protected package
                        if (okInChunk.size < chunk.size) {
                            for (pkg in chunk) {
                                if (pkg !in okInChunk) {
                                    val singleOut = shizukuExecutor.runPrivilegedShell("pm suspend --user 0 $pkg", 4_000)
                                        .getOrDefault("")
                                    suspendedSet.addAll(parseSuspendedPackages(singleOut))
                                }
                            }
                        }
                    }
                }

                val restrictedSet = mutableSetOf<String>()
                for (chunk in targets.chunked(15)) {
                    val script = "for p in ${chunk.joinToString(" ")}; do cmd appops set \"\$p\" RUN_ANY_IN_BACKGROUND ignore 2>/dev/null; cmd appops set \"\$p\" RUN_IN_BACKGROUND ignore 2>/dev/null && echo \"OP:\$p\"; am set-standby-bucket \"\$p\" restricted 2>/dev/null; done"
                    val out = shizukuExecutor.runPrivilegedShell(script, 12_000).getOrDefault("")
                    out.lineSequence()
                        .map { it.trim() }
                        .filter { it.startsWith("OP:") }
                        .forEach { restrictedSet.add(it.removePrefix("OP:")) }
                }

                for (chunk in targets.chunked(15)) {
                    val script = "for p in ${chunk.joinToString(" ")}; do am force-stop \"\$p\" 2>/dev/null; done"
                    shizukuExecutor.runPrivilegedShell(script, 12_000)
                }

                if (preset == FreezePreset.EXTREME_AI) {
                    val nonCoreGoogleBg = listOf(
                        "com.android.vending",
                        "com.google.android.projection.gearhead"
                    ).filter { it !in protectedSet }
                    if (nonCoreGoogleBg.isNotEmpty()) {
                        shizukuExecutor.runPrivilegedShell(
                            "for p in ${nonCoreGoogleBg.joinToString(" ")}; do am force-stop \"\$p\" 2>/dev/null; done",
                            8_000
                        )
                    }
                }

                shizukuExecutor.runPrivilegedShell("am kill-all; pm trim-caches 2048M internal", 10_000)
                delay(450L)

                val afterAvailMb = readAvailRamMb()
                val reclaimedMb = (afterAvailMb - beforeAvailMb).coerceAtLeast(0L)
                val now = System.currentTimeMillis()
                val pm = appContext.packageManager

                val newRecords = targets.map { pkg ->
                    FrozenAppRecord(
                        packageName = pkg,
                        appLabel = resolveAppLabel(pm, pkg),
                        suspended = pkg in suspendedSet,
                        restrictedBg = pkg in restrictedSet,
                        forceStopped = true,
                        frozenAtMs = now
                    )
                }

                val existing = decodeFrozenRecords(keyStore.frozenAppStatesJson)
                    .associateBy { it.packageName }
                    .toMutableMap()
                for (rec in newRecords) {
                    val prev = existing[rec.packageName]
                    existing[rec.packageName] = if (prev == null) {
                        rec
                    } else {
                        prev.copy(
                            suspended = prev.suspended || rec.suspended,
                            restrictedBg = prev.restrictedBg || rec.restrictedBg,
                            forceStopped = true,
                            frozenAtMs = now
                        )
                    }
                }
                val merged = existing.values.sortedBy { it.appLabel.lowercase(Locale.ROOT) }
                keyStore.frozenAppStatesJson = encodeFrozenRecords(merged)

                val secondary = fetchRunningSecondaryUsers()
                val secondaryNote = if (secondary.isNotEmpty()) {
                    val names = secondary.joinToString(", ") { "${it.name} (user ${it.userId})" }
                    " Active space: $names."
                } else {
                    ""
                }

                val suspendTag = if (suspendedSet.isNotEmpty()) " (${suspendedSet.size} suspended)" else " (icons kept bright)"
                val msg = buildString {
                    append("Stopped & restricted ${targets.size} apps$suspendTag. ")
                    append("Free RAM: $beforeAvailMb -> $afterAvailMb MB (+$reclaimedMb MB).")
                    append(secondaryNote)
                }

                val next = RamBoostUiState(
                    isBusy = false,
                    selectedPreset = preset,
                    deepSuspendIcons = deepSuspendIcons,
                    frozenApps = merged,
                    secondaryUsersRunning = secondary,
                    lastBeforeAvailMb = beforeAvailMb,
                    lastAfterAvailMb = afterAvailMb,
                    lastReclaimedMb = reclaimedMb,
                    statusMessage = msg
                )
                _state.value = next
                next
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "RAM Boost failed: ${err.message}"
                    )
                }
            }
        }
    }

    suspend fun restoreFrozenApps(): Result<RamBoostUiState> = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!shizukuExecutor.state.value.userServiceBound) {
                val savedCount = decodeFrozenRecords(keyStore.frozenAppStatesJson).size
                val msg = "Bind Shizuku first to restore ${savedCount.coerceAtLeast(1)} frozen/suspended apps."
                _state.update { it.copy(statusMessage = msg) }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            _state.update {
                it.copy(isBusy = true, statusMessage = "Unsuspending & restoring background apps...")
            }

            runCatching {
                val saved = decodeFrozenRecords(keyStore.frozenAppStatesJson)
                val currentlySuspendedThirdParty = fetchSuspendedThirdPartyPackages()
                val validSaved = saved.filter { SAFE_PKG_REGEX.matches(it.packageName) }

                val toUnsuspend = (validSaved.filter { it.suspended }.map { it.packageName } + currentlySuspendedThirdParty)
                    .distinct()
                val toAllowOps = (validSaved.filter { it.restrictedBg }.map { it.packageName } + currentlySuspendedThirdParty)
                    .distinct()

                val unsuspendedSet = mutableSetOf<String>()
                for (chunk in toUnsuspend.chunked(20)) {
                    val out = shizukuExecutor.runPrivilegedShell(
                        "pm unsuspend --user 0 ${chunk.joinToString(" ")}",
                        12_000
                    ).getOrDefault("")
                    val ok = parseUnsuspendedPackages(out)
                    unsuspendedSet.addAll(ok)
                    if (ok.size < chunk.size) {
                        for (pkg in chunk) {
                            if (pkg !in ok) {
                                val singleOut = shizukuExecutor.runPrivilegedShell(
                                    "pm unsuspend --user 0 $pkg",
                                    4_000
                                ).getOrDefault("")
                                val singleOk = parseUnsuspendedPackages(singleOut)
                                if (pkg in singleOk ||
                                    singleOut.contains("new suspended state: false") ||
                                    singleOut.contains("Unknown package", ignoreCase = true) ||
                                    (!singleOut.startsWith("EXIT(") && !singleOut.contains("Exception", ignoreCase = true))
                                ) {
                                    unsuspendedSet.add(pkg)
                                }
                            }
                        }
                    }
                }

                for (chunk in toAllowOps.chunked(15)) {
                    val script = "for p in ${chunk.joinToString(" ")}; do cmd appops set \"\$p\" RUN_ANY_IN_BACKGROUND allow 2>/dev/null; cmd appops set \"\$p\" RUN_IN_BACKGROUND allow 2>/dev/null; am set-standby-bucket \"\$p\" active 2>/dev/null; done"
                    shizukuExecutor.runPrivilegedShell(script, 12_000)
                }

                val remaining = validSaved.filter { rec ->
                    rec.suspended && rec.packageName !in unsuspendedSet
                }
                keyStore.frozenAppStatesJson = encodeFrozenRecords(remaining)

                val totalRestored = (validSaved.map { it.packageName } + toUnsuspend).distinct().size - remaining.size
                val msg = if (remaining.isEmpty()) {
                    if (totalRestored > 0) {
                        "Restored $totalRestored apps & icons cleanly back to normal."
                    } else {
                        "All apps are already normal (0 suspended/frozen)."
                    }
                } else {
                    "Restored $totalRestored apps (${remaining.size} still suspended — tap Restore again)."
                }

                val secondary = fetchRunningSecondaryUsers()
                val next = _state.value.copy(
                    isBusy = false,
                    frozenApps = remaining,
                    secondaryUsersRunning = secondary,
                    statusMessage = msg
                )
                _state.value = next
                next
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Restore failed: ${err.message}"
                    )
                }
            }
        }
    }

    /**
     * Attempts to stop a non-private secondary Android user (e.g. a non-isolated secondary profile).
     * Android isolates PrivateSpace (`user 10`) from shell UID 2000; callers should fall back to
     * opening PrivateSpace settings when shell access is restricted.
     */
    suspend fun tryStopSecondaryUser(userId: Int): Result<String> = withContext(Dispatchers.IO) {
        if (userId <= 0) return@withContext Result.failure(IllegalArgumentException("Cannot stop primary user 0"))
        if (!shizukuExecutor.state.value.userServiceBound) {
            return@withContext Result.failure(IllegalStateException("Shizuku not bound"))
        }
        val res = shizukuExecutor.runPrivilegedShell("am stop-user -w -f $userId", 8_000)
        val out = res.getOrElse { return@withContext Result.failure(it) }
        val secondary = fetchRunningSecondaryUsers()
        _state.update { it.copy(secondaryUsersRunning = secondary) }
        if (out.contains("SecurityException", ignoreCase = true) || out.contains("EXIT(", ignoreCase = true)) {
            Result.failure(SecurityException("Android blocks shell/Shizuku from stopping PrivateSpace user $userId. Use System Settings to lock it."))
        } else {
            Result.success("Stopped secondary user $userId cleanly.")
        }
    }

    private suspend fun fetchThirdPartyPackages(): List<String> {
        val shellOut = shizukuExecutor.runPrivilegedShell("pm list packages -3 -e", 8_000).getOrNull().orEmpty()
        val fromShell = parsePackageLines(shellOut)
        if (fromShell.isNotEmpty()) return fromShell

        return runCatching {
            appContext.packageManager.getInstalledApplications(0)
                .filter { app ->
                    app.enabled &&
                        (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 &&
                        (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                }
                .map { it.packageName }
                .filter { SAFE_PKG_REGEX.matches(it) }
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchRunningSecondaryUsers(): List<SecondaryUserInfo> {
        val out = shizukuExecutor.runPrivilegedShell("pm list users", 5_000).getOrNull().orEmpty()
        return parseSecondaryRunningUsers(out)
    }

    private suspend fun fetchSuspendedThirdPartyPackages(): List<String> {
        val flagSuspended = runCatching {
            appContext.packageManager.getInstalledApplications(0)
                .filter { app ->
                    (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 &&
                        (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0 &&
                        (app.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
                }
                .map { it.packageName }
                .filter { SAFE_PKG_REGEX.matches(it) }
        }.getOrDefault(emptyList())
        if (flagSuspended.isNotEmpty()) return flagSuspended

        val shellOut = shizukuExecutor.runPrivilegedShell(
            "dumpsys package | grep -E 'Package \\[|User 0:.*suspended=true' | grep -B1 'suspended=true'",
            8_000
        ).getOrNull().orEmpty()
        return Regex("""Package \[([A-Za-z0-9_.]+)\]""")
            .findAll(shellOut)
            .map { it.groupValues[1] }
            .filter { !isProtectedPackage(it, emptySet()) }
            .distinct()
            .toList()
    }

    private fun resolveDynamicProtectedPackages(): Set<String> {
        val out = mutableSetOf<String>()
        out.addAll(CORE_PROTECTED_EXACT)
        out.add(appContext.packageName)

        val cr = appContext.contentResolver
        runCatching {
            val ime = Settings.Secure.getString(cr, Settings.Secure.DEFAULT_INPUT_METHOD)
            ComponentName.unflattenFromString(ime ?: "")?.packageName?.let { out.add(it) }
        }
        runCatching {
            val a11y = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            a11y.split(':').forEach { entry ->
                ComponentName.unflattenFromString(entry.trim())?.packageName?.let { out.add(it) }
            }
        }
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = appContext.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            resolved?.activityInfo?.packageName?.let { out.add(it) }
        }
        runCatching {
            val telecom = appContext.getSystemService(TelecomManager::class.java)
            telecom?.defaultDialerPackage?.let { out.add(it) }
        }
        runCatching {
            Telephony.Sms.getDefaultSmsPackage(appContext)?.let { out.add(it) }
        }
        return out
    }

    private fun resolveAppLabel(pm: PackageManager, pkg: String): String = runCatching {
        val info = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() } ?: pkg
    }.getOrDefault(pkg)

    private fun readAvailRamMb(): Long {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        return (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)
    }

    companion object {
        private val SAFE_PKG_REGEX = Regex("^[A-Za-z0-9_.]+$")
        private val USER_LINE_REGEX = Regex("""UserInfo\{(\d+):([^:}]+):([^}]+)\}\s*(running)?""", RegexOption.IGNORE_CASE)
        private val SUSPENDED_TRUE_REGEX = Regex("""Package\s+([A-Za-z0-9_.]+)\s+new suspended state:\s*true""")
        private val SUSPENDED_FALSE_REGEX = Regex("""Package\s+([A-Za-z0-9_.]+)\s+new suspended state:\s*false""")

        private val CORE_PROTECTED_EXACT = setOf(
            "com.privagpt.mobile",
            "moe.shizuku.privileged.api",
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.shell",
            "com.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.documentsui",
            "com.google.android.documentsui",
            "com.android.externalstorage",
            "com.android.bluetooth",
            "com.android.nfc",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.webview",
            "com.android.webview",
            "com.google.android.ext.services",
            "com.google.android.inputmethod.latin"
        )

        private val CORE_PROTECTED_PREFIXES = listOf(
            "com.android.providers.",
            "com.android.networkstack.",
            "com.android.wifi.",
            "com.android.inputmethod.",
            "com.hihonor.",
            "com.huawei.",
            "com.samsung.",
            "com.sec.",
            "com.miui.",
            "com.xiaomi.",
            "com.oppo.",
            "com.coloros.",
            "com.oplus.",
            "com.vivo.",
            "com.oneplus.",
            "com.qualcomm.",
            "vendor."
        )

        private val SAFE_ESSENTIAL_MARKERS = listOf(
            "whatsapp",
            "telegram",
            "thunderdog",
            "signal",
            "viber",
            "messenger",
            "orca",
            "gm",
            "outlook",
            "proton",
            "authenticator",
            "keepass",
            "bitwarden",
            "1password",
            "deskclock",
            "alarm",
            "belal",
            "quran",
            "adguard",
            "adblock",
            "wireguard",
            "openvpn"
        )

        fun isProtectedPackage(pkg: String, dynamicProtected: Set<String>): Boolean {
            if (!SAFE_PKG_REGEX.matches(pkg)) return true
            val lower = pkg.lowercase(Locale.ROOT)
            if (lower in dynamicProtected || pkg in dynamicProtected) return true
            if (lower in CORE_PROTECTED_EXACT) return true
            return CORE_PROTECTED_PREFIXES.any { lower.startsWith(it) }
        }

        fun isEssentialCommunicationOrUtility(pkg: String): Boolean {
            val lower = pkg.lowercase(Locale.ROOT)
            if (lower == "com.google.android.gm") return true
            return SAFE_ESSENTIAL_MARKERS.any { marker ->
                if (marker == "gm") false else lower.contains(marker)
            }
        }

        fun selectFreezeTargets(
            installedThirdParty: List<String>,
            protectedPackages: Set<String>,
            preset: FreezePreset
        ): List<String> {
            return installedThirdParty
                .asSequence()
                .map { it.trim() }
                .filter { SAFE_PKG_REGEX.matches(it) }
                .distinct()
                .filterNot { isProtectedPackage(it, protectedPackages) }
                .filterNot { pkg ->
                    preset == FreezePreset.SAFE_BLOAT && isEssentialCommunicationOrUtility(pkg)
                }
                .sorted()
                .toList()
        }

        fun parsePackageLines(output: String): List<String> {
            return output.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("package:") }
                .map { it.removePrefix("package:").trim() }
                .filter { SAFE_PKG_REGEX.matches(it) }
                .distinct()
                .toList()
        }

        fun parseSecondaryRunningUsers(output: String): List<SecondaryUserInfo> {
            return output.lineSequence()
                .mapNotNull { line ->
                    val match = USER_LINE_REGEX.find(line.trim()) ?: return@mapNotNull null
                    val id = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                    val name = match.groupValues[2].trim()
                    val flags = match.groupValues[3]
                    val isRunning = match.groupValues[4].equals("running", ignoreCase = true)
                    if (id <= 0 || !isRunning) return@mapNotNull null
                    val isPrivate = name.contains("Private", ignoreCase = true) ||
                        flags.contains("2000410", ignoreCase = true)
                    SecondaryUserInfo(userId = id, name = name, isPrivateSpace = isPrivate)
                }
                .toList()
        }

        fun parseSuspendedPackages(output: String): Set<String> =
            SUSPENDED_TRUE_REGEX.findAll(output).map { it.groupValues[1] }.toSet()

        fun parseUnsuspendedPackages(output: String): Set<String> =
            SUSPENDED_FALSE_REGEX.findAll(output).map { it.groupValues[1] }.toSet()

        private val jsonCodec = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun encodeFrozenRecords(records: List<FrozenAppRecord>): String =
            jsonCodec.encodeToString(records)

        fun decodeFrozenRecords(json: String): List<FrozenAppRecord> {
            if (json.isBlank() || json == "[]") return emptyList()
            return runCatching {
                jsonCodec.decodeFromString<List<FrozenAppRecord>>(json)
                    .filter { SAFE_PKG_REGEX.matches(it.packageName) }
            }.getOrDefault(emptyList())
        }
    }
}
