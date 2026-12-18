package com.privagpt.mobile.ui.theme

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

val LocalAppLanguage = compositionLocalOf { "en" }
internal val LocalAppLanguageSelection = compositionLocalOf { UiLanguagePolicy.FOLLOW_SYSTEM }

@Composable
fun isArabicUi(): Boolean = LocalAppLanguage.current == "ar"

@Composable
fun tr(ar: String, en: String): String = if (isArabicUi()) ar else en

/** Uses Android's app locale registry on API 33+, a private preference only on API 29–32. */
object AppLocale {
    private const val PREFS_NAME = "appearance"
    private const val KEY_LANGUAGE = "language"

    private val _state = MutableStateFlow(UiLanguagePolicy.State())
    internal val state = _state.asStateFlow()

    private fun read(context: Context): UiLanguagePolicy.State {
        val systemTags: String
        val explicitTag: String?
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = context.getSystemService(LocaleManager::class.java)
            systemTags = (manager?.systemLocales ?: context.resources.configuration.locales).toLanguageTags()
            explicitTag = UiLanguagePolicy.firstSupported(manager?.applicationLocales?.toLanguageTags())
        } else {
            systemTags = context.resources.configuration.locales.toLanguageTags()
            explicitTag = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LANGUAGE, null)
        }
        return UiLanguagePolicy.resolve(explicitTag, systemTags)
    }

    fun syncFromContext(context: Context): String = read(context).also { _state.value = it }.effective

    fun setLanguage(context: Context, tag: String): String {
        val selection = UiLanguagePolicy.firstSupported(tag)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // An empty LocaleList means follow system. Never reapply an old preference here.
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (selection == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(selection)
        } else {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
                if (selection == null) remove(KEY_LANGUAGE) else putString(KEY_LANGUAGE, selection)
            }.apply()
        }
        return syncFromContext(context)
    }

    /** RemoteViews are inflated by the launcher; bind their labels from this explicit locale. */
    internal fun localizedContext(context: Context): Context {
        val locale = Locale.forLanguageTag(read(context).effective)
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(configuration)
    }

    fun currentTag(context: Context? = null): String = context?.let(::syncFromContext) ?: _state.value.effective

    fun isArabic(context: Context? = null): Boolean = currentTag(context) == "ar"

    fun pick(ar: String, en: String, context: Context? = null): String =
        if (isArabic(context)) ar else en
}

internal object UiLanguagePolicy {
    const val FOLLOW_SYSTEM = "system"
    data class State(val selection: String = FOLLOW_SYSTEM, val effective: String = "en")

    fun firstSupported(tags: String?): String? = tags.orEmpty().split(',').firstNotNullOfOrNull { tag ->
        Locale.forLanguageTag(tag.trim().replace('_', '-')).language.takeIf { it == "ar" || it == "en" }
    }

    fun resolve(explicitTag: String?, systemTags: String): State {
        val selected = firstSupported(explicitTag)
        return State(selected ?: FOLLOW_SYSTEM, selected ?: firstSupported(systemTags) ?: "en")
    }
}
