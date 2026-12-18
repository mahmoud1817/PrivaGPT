package com.privagpt.mobile.domain.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale

data class InstalledAppEntry(
    val label: String,
    val packageName: String
)

data class InstalledAppMatch(
    val packageName: String? = null,
    val suggestions: List<InstalledAppEntry> = emptyList()
)

/**
 * Runtime registry of installed launchable Android apps.
 * Dynamically discovered via PackageManager (never baked into model weights) and exposed
 * to the LLM as a constrained list/enum so models cannot invent uninstalled apps.
 * Includes Arabic consonant-skeleton matching and Levenshtein fuzzy lookup for typos/STT variants.
 */
class InstalledAppRegistry(context: Context) {

    private val appContext = context.applicationContext

    @Volatile
    private var cachedApps: List<InstalledAppEntry> = emptyList()

    @Volatile
    private var lastScanMs: Long = 0L

    private fun combinedAliases(): Map<String, String> {
        val rules = CommandTriggerRegistry.currentRules(appContext)
        val merged = LinkedHashMap<String, String>()
        merged.putAll(CommandTriggerRegistry.appAliasesMap(rules))
        val authoredNames = CommandTriggerRegistry.configuredAppAliasKeys(rules)
        APP_ALIASES.forEach { (k, v) ->
            val normalized = normalizeAppQuery(k)
            if (normalized !in authoredNames) merged.putIfAbsent(k, v)
        }
        return merged
    }

    fun getInstalledApps(forceRefresh: Boolean = false): List<InstalledAppEntry> {
        val now = System.currentTimeMillis()
        CommandTriggerRegistry.currentRules(appContext)
        if (!forceRefresh && cachedApps.isNotEmpty() && (now - lastScanMs) < CACHE_TTL_MS) {
            return cachedApps
        }
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
        }.getOrDefault(emptyList())

        val ownPkg = appContext.packageName
        val dedup = LinkedHashMap<String, InstalledAppEntry>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName?.takeIf { it.isNotBlank() && it != ownPkg } ?: continue
            val label = runCatching { ri.loadLabel(pm).toString().trim() }.getOrDefault(pkg)
            dedup.putIfAbsent(pkg, InstalledAppEntry(label = label.ifBlank { pkg }, packageName = pkg))
        }
        val list = dedup.values.sortedBy { it.label.lowercase(Locale.ROOT) }
        cachedApps = list
        lastScanMs = now
        return list
    }

    /**
     * Returns a compact list of installed package names prioritized for the user's prompt
     * plus commonly used apps so tool schemas stay compact on small on-device models.
     */
    fun getPrioritizedEnumForPrompt(userPrompt: String, maxEntries: Int = 24): List<String> {
        val installed = getInstalledApps()
        if (installed.isEmpty()) return emptyList()

        val lowerPrompt = userPrompt.lowercase(Locale.ROOT)
        val matched = mutableListOf<InstalledAppEntry>()
        val rest = mutableListOf<InstalledAppEntry>()

        val aliasPackages = combinedAliases().entries
            .filter { (alias, _) -> lowerPrompt.contains(alias) }
            .map { it.value }
            .toSet()

        for (app in installed) {
            val labelLower = app.label.lowercase(Locale.ROOT)
            val pkgLower = app.packageName.lowercase(Locale.ROOT)
            val isMentioned = app.packageName in aliasPackages ||
                (labelLower.length >= 3 && lowerPrompt.contains(labelLower)) ||
                pkgLower.substringAfterLast('.').let { it.length >= 3 && lowerPrompt.contains(it) }
            if (isMentioned) {
                matched.add(app)
            } else {
                rest.add(app)
            }
        }

        val popularFirst = rest.sortedWith(
            compareByDescending<InstalledAppEntry> { it.packageName in POPULAR_PACKAGES }
                .thenBy { it.label.lowercase(Locale.ROOT) }
        )

        return (matched + popularFirst)
            .distinctBy { it.packageName }
            .take(maxEntries)
            .map { it.packageName }
    }

    fun buildCompactAppHintLine(userPrompt: String, maxEntries: Int = 18): String {
        val installed = getInstalledApps()
        if (installed.isEmpty()) return ""
        val byPkg = installed.associateBy { it.packageName }
        val chosen = getPrioritizedEnumForPrompt(userPrompt, maxEntries)
        if (chosen.isEmpty()) return ""
        return "INSTALLED_APPS: " + chosen.mapNotNull { pkg ->
            byPkg[pkg]?.let { "${it.label}=${it.packageName}" }
        }.joinToString(", ")
    }

    fun resolvePackage(rawTarget: String): String? = resolveLaunchTarget(rawTarget).packageName

    fun resolveLaunchTarget(rawTarget: String): InstalledAppMatch {
        val clean = cleanAppTarget(rawTarget)
        if (!isPlausibleAppTarget(clean)) return InstalledAppMatch()
        val aliases = combinedAliases()
        val apps = getInstalledApps()
        val exactPkg = apps.firstOrNull { it.packageName.equals(clean, ignoreCase = true) }
        if (exactPkg != null) return InstalledAppMatch(exactPkg.packageName)
        // Some launchable OEM apps are not returned by a broad query; verify exact package intents only.
        if (PACKAGE_NAME.matches(clean) && clean != appContext.packageName &&
            appContext.packageManager.getLaunchIntentForPackage(clean) != null
        ) return InstalledAppMatch(clean)
        val ranked = rankAppCandidates(clean, apps, aliases)
        if (ranked.packageName != null || ranked.suggestions.isNotEmpty()) return ranked
        return rankAppCandidates(clean, getInstalledApps(forceRefresh = true), aliases)
    }

    fun isPackageInstalled(pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.getPackageInfo(pkg, 0)
        }
        true
    }.getOrDefault(false)

    companion object {
        private const val CACHE_TTL_MS = 30_000L

        private val POPULAR_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.google.android.youtube",
            "com.android.chrome",
            "com.google.android.gm",
            "org.telegram.messenger",
            "com.facebook.katana",
            "com.facebook.orca",
            "com.instagram.android",
            "com.google.android.apps.maps",
            "com.android.settings",
            "com.android.vending",
            "com.spotify.music",
            "com.google.android.dialer",
            "com.google.android.apps.messaging",
            "com.google.android.deskclock",
            "com.google.android.calculator"
        )

        val APP_ALIASES = mapOf(
            "whatsapp" to "com.whatsapp",
            "واتساب" to "com.whatsapp",
            "الواتساب" to "com.whatsapp",
            "واتس اب" to "com.whatsapp",
            "الواتس اب" to "com.whatsapp",
            "واتس" to "com.whatsapp",
            "الواتس" to "com.whatsapp",
            "youtube" to "com.google.android.youtube",
            "يوتيوب" to "com.google.android.youtube",
            "اليوتيوب" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "كروم" to "com.android.chrome",
            "جوجل كروم" to "com.android.chrome",
            "gemini" to "com.google.android.apps.bard",
            "جيميني" to "com.google.android.apps.bard",
            "جيميناي" to "com.google.android.apps.bard",
            "الجيمناي" to "com.google.android.apps.bard",
            "الجمناي" to "com.google.android.apps.bard",
            "جميني" to "com.google.android.apps.bard",
            "جيمناي" to "com.google.android.apps.bard",
            "جيمينى" to "com.google.android.apps.bard",
            "جيميناي جوجل" to "com.google.android.apps.bard",
            "google gemini" to "com.google.android.apps.bard",
            "gemeni" to "com.google.android.apps.bard",
            "geminei" to "com.google.android.apps.bard",
            "telegram" to "org.telegram.messenger",
            "تليجرام" to "org.telegram.messenger",
            "التليجرام" to "org.telegram.messenger",
            "تيليجرام" to "org.telegram.messenger",
            "facebook" to "com.facebook.katana",
            "فيسبوك" to "com.facebook.katana",
            "فيس بوك" to "com.facebook.katana",
            "الفيسبوك" to "com.facebook.katana",
            "فيس" to "com.facebook.katana",
            "messenger" to "com.facebook.orca",
            "ماسنجر" to "com.facebook.orca",
            "مسنجر" to "com.facebook.orca",
            "instagram" to "com.instagram.android",
            "انستجرام" to "com.instagram.android",
            "انستا" to "com.instagram.android",
            "gmail" to "com.google.android.gm",
            "جيميل" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "خرائط" to "com.google.android.apps.maps",
            "الخرائط" to "com.google.android.apps.maps",
            "play store" to "com.android.vending",
            "بلاي ستور" to "com.android.vending",
            "المتجر" to "com.android.vending",
            "shizuku" to "moe.shizuku.privileged.api",
            "شيزوكو" to "moe.shizuku.privileged.api"
        )

        private val PACKAGE_NAME = Regex("""[A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z_][A-Za-z0-9_]*)+""")
        private val APP_PREFIX = Regex("""^(?:تطبيق|برنامج|ابلكيشن)\s+""")
        private val APP_SUFFIX = Regex("""\s+(?:يا\s*(?:اسط[اى]|أُسط[اى]|معلم|باشا)|من\s+فضلك|لو\s+سمحت|please|now)$""", RegexOption.IGNORE_CASE)
        private val CLAUSE = Regex(
            """(?:^|\s)(?:and|then|send|ask|generate|بحث|ثم|ابعت|ابعث|ارسل|أرسل|ابحث|اسأل|اسال|وافتح|وابعت|وابعث|وارسل|وأرسل|واسأل|واسال|وعمل|واعمل)(?:\s|$)""",
            RegexOption.IGNORE_CASE
        )

        private fun cleanAppTarget(raw: String): String = APP_SUFFIX.replace(
            raw.trim().trimEnd('؟', '?', '.', '!').trimEnd(), ""
        ).trim()

        private fun isPlausibleAppTarget(target: String): Boolean =
            target.length in 2..120 && !target.any { it in ",،;؛\n\r" } &&
                !CLAUSE.containsMatchIn(target) && target.count(Char::isWhitespace) < 7

        fun normalizeAppQuery(raw: String): String {
            var s = raw.trim().lowercase(Locale.ROOT)
                .replace(APP_PREFIX, "")
                .trim()
            if (s.startsWith("ال") && s.length > 3) {
                s = s.substring(2)
            }
            val sb = StringBuilder(s.length)
            for (ch in s) {
                when (ch) {
                    in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
                    'أ', 'إ', 'آ' -> sb.append('ا')
                    'ة' -> sb.append('ه')
                    'ى' -> sb.append('ي')
                    'ؤ' -> sb.append('و')
                    'ئ' -> sb.append('ي')
                    else -> if (ch.isLetterOrDigit()) sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun phoneticNormalize(norm: String): String = buildString(norm.length) {
            for (ch in norm) {
                append(
                    when (ch) {
                        'غ', 'ق' -> 'ج'
                        'ڤ' -> 'ف'
                        'پ' -> 'ب'
                        else -> ch
                    }
                )
            }
        }

        /**
         * Strips medial Arabic weak vowels (ا، و، ي) after the initial character so variants like
         * "وتساب" and "واتساب" ("وتسب") or "تلجرام" and "تيليجرام" ("تلجرم") match deterministically.
         */
        fun arabicConsonantSkeleton(norm: String): String {
            val ph = phoneticNormalize(norm)
            if (ph.length < 4 || ph.none { it in '\u0600'..'\u06FF' }) return ph
            val sb = StringBuilder(ph.length)
            sb.append(ph[0])
            for (i in 1 until ph.length) {
                val ch = ph[i]
                if (ch != 'ا' && ch != 'و' && ch != 'ي') {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        fun editDistance(a: String, b: String): Int {
            if (a == b) return 0
            if (a.isEmpty()) return b.length
            if (b.isEmpty()) return a.length
            var prev = IntArray(b.length + 1) { it }
            var curr = IntArray(b.length + 1)
            for (i in a.indices) {
                curr[0] = i + 1
                for (j in b.indices) {
                    val cost = if (a[i] == b[j]) 0 else 1
                    curr[j + 1] = minOf(curr[j] + 1, prev[j + 1] + 1, prev[j] + cost)
                }
                val tmp = prev
                prev = curr
                curr = tmp
            }
            return prev[b.length]
        }

        fun findBestFuzzyMatch(
            rawTarget: String,
            installed: List<InstalledAppEntry>,
            aliases: Map<String, String> = APP_ALIASES
        ): String? = rankAppCandidates(rawTarget, installed, aliases).packageName

        fun rankAppCandidates(
            rawTarget: String,
            installed: List<InstalledAppEntry>,
            aliases: Map<String, String> = APP_ALIASES
        ): InstalledAppMatch {
            val clean = cleanAppTarget(rawTarget)
            if (installed.isEmpty() || !isPlausibleAppTarget(clean)) return InstalledAppMatch()
            val query = normalizeAppQuery(clean)
            if (query.length < 2) return InstalledAppMatch()
            val byPackage = installed.associateBy { it.packageName }
            installed.firstOrNull { it.packageName.equals(clean, ignoreCase = true) }?.let {
                return InstalledAppMatch(it.packageName)
            }

            fun resolveInstalledPkg(pkg: String): String? = when {
                pkg in byPackage -> pkg
                pkg == "com.whatsapp" && "com.whatsapp.w4b" in byPackage -> "com.whatsapp.w4b"
                else -> null
            }

            data class Candidate(val key: String, val packageName: String, val exactRank: Int)
            val candidates = buildList {
                for (app in installed) {
                    val label = normalizeAppQuery(app.label)
                    if (label.length >= 2) add(Candidate(label, app.packageName, 10))
                    val suffix = normalizeAppQuery(app.packageName.substringAfterLast('.'))
                    if (suffix.length >= 4) add(Candidate(suffix, app.packageName, 20))
                }
                for ((alias, pkg) in aliases) {
                    val resolvedPkg = resolveInstalledPkg(pkg) ?: continue
                    val aliasText = normalizeAppQuery(alias)
                    if (aliasText.length >= 2) add(Candidate(aliasText, resolvedPkg, 0))
                }
            }
            val phonetic = phoneticNormalize(query)
            val skeleton = arabicConsonantSkeleton(query)
            val arabic = query.any { it in '\u0600'..'\u06FF' }
            val ranks = mutableMapOf<String, Int>()
            for ((key, pkg, exactRank) in candidates) {
                val candidatePhonetic = phoneticNormalize(key)
                val candidateSkeleton = arabicConsonantSkeleton(key)
                val score = when {
                    key == query -> exactRank
                    arabic && query.length >= 4 && candidatePhonetic == phonetic -> 30
                    arabic && skeleton.length >= 3 && skeleton == candidateSkeleton -> 40
                    query.length >= 4 && key.length >= 4 && isSingleTypo(query, key) -> 50
                    query.length >= 3 && key.startsWith(query) -> 70
                    query.length >= 7 && kotlin.math.abs(query.length - key.length) <= 2 &&
                        editDistance(phonetic, candidatePhonetic) <= 2 -> 80
                    else -> continue
                }
                ranks[pkg] = minOf(ranks[pkg] ?: Int.MAX_VALUE, score)
            }

            val ordered = ranks.entries.sortedWith(compareBy({ it.value }, { byPackage[it.key]?.label.lowercaseSafe() }, { it.key }))
            val best = ordered.firstOrNull() ?: return InstalledAppMatch()
            if (best.value <= 50 && (ordered.getOrNull(1)?.value ?: Int.MAX_VALUE) > best.value) {
                return InstalledAppMatch(best.key)
            }
            return InstalledAppMatch(suggestions = ordered.take(4).mapNotNull { byPackage[it.key] })
        }

        private fun String?.lowercaseSafe(): String = this?.lowercase(Locale.ROOT).orEmpty()

        private fun isSingleTypo(query: String, key: String): Boolean {
            if (kotlin.math.abs(query.length - key.length) > 1) return false
            if (query.length == key.length) {
                val differences = query.indices.filter { query[it] != key[it] }
                if (differences.size == 2) {
                    val (a, b) = differences
                    if (b == a + 1 && query[a] == key[b] && query[b] == key[a]) return true
                }
            }
            return editDistance(query, key) <= 1
        }
    }
}
