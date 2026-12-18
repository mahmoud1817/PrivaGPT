package com.privagpt.mobile.ui.screens

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.theme.*

internal object FirstRunPreferences {
    private const val COMPLETE = "first_run_appearance_complete"

    @Suppress("DEPRECATION")
    fun shouldShow(context: Context): Boolean {
        val store = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return FirstRunPolicy.shouldShow(store.getBoolean(COMPLETE, false), info.firstInstallTime, info.lastUpdateTime)
    }

    // Write the local choices before applying the Android locale, which can recreate the activity.
    fun finish(context: Context, language: String, theme: String): Boolean {
        val saved = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
            .putString("theme", normalizeThemeId(theme)).putBoolean(COMPLETE, true).commit()
        if (saved) setInterfaceLanguage(context, language)
        return saved
    }
}

@Composable
internal fun FirstRunScreen(onFinish: (language: String, theme: String) -> Boolean) {
    val initialLanguage = LocalAppLanguageSelection.current
    val initialTheme = LocalAppearance.current
    val systemArabic = LocalAppLanguage.current == "ar"
    var language by rememberSaveable { mutableStateOf(initialLanguage) }
    var theme by rememberSaveable { mutableStateOf(initialTheme) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var saveError by rememberSaveable { mutableStateOf(false) }
    val ar = language == "ar" || (language == UiLanguagePolicy.FOLLOW_SYSTEM && systemArabic)
    val stepLabels = if (ar) listOf("١ من ٢", "٢ من ٢") else listOf("1 of 2", "2 of 2")
    val accent = MaterialTheme.colorScheme.primary
    val colors = remember(theme) { resolveThemeSpec(theme).colorScheme }
    BackHandler(enabled = step > 0) { step = 0 }

    val context = LocalContext.current
    val sourceConfig = LocalResources.current.configuration
    val previewResources = remember(context, sourceConfig, ar) {
        context.createConfigurationContext(Configuration(sourceConfig).apply {
            setLocale(Locale.forLanguageTag(if (ar) "ar" else "en"))
        }).resources
    }
    CompositionLocalProvider(
        LocalResources provides previewResources,
        LocalLayoutDirection provides if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalAppLanguage provides if (ar) "ar" else "en"
    ) {
        Box(Modifier.fillMaxSize().testTag("first-run")) {
            ThemeBackdrop()
            Canvas(Modifier.matchParentSize()) {
                if (size.minDimension > 0) {
                    drawRect(Brush.radialGradient(listOf(colors.primary.copy(alpha = .2f), colors.primary.copy(alpha = 0f)),
                        center = Offset(size.width * .5f, size.height * .22f), radius = size.minDimension * .78f))
                }
            }
            PrivaDestinationTransition(step, Modifier.fillMaxSize().safeDrawingPadding()) { page ->
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    val pinFooter = maxHeight >= 460.dp
                    Column(
                        Modifier.widthIn(max = 520.dp).fillMaxSize().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val content = Modifier.fillMaxWidth()
                        Column(
                            (if (pinFooter) content.weight(1f) else content.fillMaxHeight())
                                .verticalScroll(rememberScrollState()).padding(top = 20.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(PrivaIcons.AutoAwesome, contentDescription = null, tint = accent,
                                    modifier = Modifier.size(40.dp).border(1.dp, accent.copy(alpha = .55f), CircleShape).padding(9.dp))
                                Text("PrivaGPT", Modifier.weight(1f), color = accent, style = MaterialTheme.typography.titleMedium)
                                Text(stepLabels[page], style = MaterialTheme.typography.labelLarge)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                repeat(2) { dot ->
                                    Box(Modifier.weight(1f).height(3.dp).background(
                                        if (dot <= page) accent else MaterialTheme.colorScheme.outlineVariant,
                                        CircleShape
                                    ))
                                }
                            }
                            Text(if (page == 0) tr("مرحبًا بك في PrivaGPT", "Welcome to PrivaGPT")
                                else tr("اختر المظهر الذي يناسبك", "Make it feel like yours"),
                                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text(if (page == 0) tr("اختر لغة التطبيق للبدء. يمكنك تغييرها لاحقًا من الإعدادات.",
                                "Pick an app language to get started. You can change it later in Settings.")
                                else tr("عاين الألوان قبل حفظها. يمكنك تغيير المظهر لاحقًا من الإعدادات.",
                                    "Preview the colors before saving. You can change the theme later in Settings."),
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SetupPreview(colors)
                            if (page == 0) LanguageChoices(language, ar) { language = it }
                            else ThemeChoices(theme) { theme = it }
                            if (!pinFooter) FirstRunFooter(page, saveError, { step = 0 }, { step = 1 },
                                { saveError = !onFinish(language, theme) })
                        }
                        if (pinFooter) FirstRunFooter(page, saveError, { step = 0 }, { step = 1 },
                            { saveError = !onFinish(language, theme) })
                    }
                }
            }
        }
    }
}

@Composable
private fun FirstRunFooter(page: Int, saveError: Boolean, onBack: () -> Unit, onNext: () -> Unit, onFinish: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (page == 0) {
            Button(onClick = onNext, modifier = Modifier.fillMaxWidth().testTag("first-run-next")) {
                Text(tr("متابعة", "Continue"))
            }
        } else {
            if (saveError) Text(tr("تعذّر حفظ الخيارات. أعد المحاولة.", "Could not save your choices. Try again."),
                color = MaterialTheme.colorScheme.error)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(tr("رجوع", "Back")) }
                Button(onClick = onFinish, modifier = Modifier.weight(1f).testTag("first-run-finish")) {
                    Text(tr("ابدأ استخدام التطبيق", "Start using PrivaGPT"))
                }
            }
        }
    }
}

@Composable
private fun SetupPreview(colors: ColorScheme) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surface,
        contentColor = colors.onSurface, border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("معاينة الواجهة", "Interface preview"), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PrivaIcons.Chat, null, tint = colors.primary)
                Text(tr("المحادثة", "Chat"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            }
            Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, shape = MaterialTheme.shapes.medium) {
                Text(tr("اسأل سؤالًا أو أرفق ملفًا.", "Ask a question or attach a file."),
                    Modifier.padding(horizontal = 12.dp, vertical = 9.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
