package com.privagpt.mobile.core.speech

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.theme.tr
import java.util.Locale

@Composable
internal fun AppVoicePicker(engine: TextToSpeech, locale: Locale, example: String?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val options = remember(engine, locale) { AppSpeech.options(engine, locale) }
    var saved by remember(locale) { mutableStateOf(AppSpeech.savedVoice(ctx, locale)) }
    var previewFailed by remember(locale) { mutableStateOf(false) }
    val sample = when (locale.language) {
        "ar" -> "مرحبًا. هذا مثال للقراءة الهادئة والواضحة. موعد الاجتماع يوم الثلاثاء الساعة التاسعة صباحًا."
        "en" -> "Hello. This is a sample of clear, natural speech. The meeting is on Tuesday at nine."
        else -> example
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("صوت التطبيق", "App voice") + " · " + locale.getDisplayLanguage(Locale.getDefault())) },
        text = {
            Column(
                Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(tr(
                    "يُستخدم اختيارك لهذه اللغة في كل التطبيق. إذا لم يُذكر نوع الصوت، استمع إلى العينة واختر الصوت الرجالي الذي يناسبك.",
                    "This choice applies to this language throughout the app. If a voice is not labelled Male, preview it and choose the one that sounds right."
                ))
                if (options.isEmpty() || previewFailed) {
                    Text(AppSpeech.unavailable(ctx), color = MaterialTheme.colorScheme.error)
                }
                if (options.isNotEmpty()) {
                    TextButton(onClick = {
                        AppSpeech.saveVoice(ctx, locale, null)
                        saved = null
                    }) { Text(if (saved == null) tr("تلقائي ✓", "Automatic ✓") else tr("اختيار تلقائي", "Automatic selection")) }
                }
                options.forEachIndexed { index, voice ->
                    Text(tr("صوت", "Voice") + " ${index + 1} · ${voice.locale.toLanguageTag()}" +
                        if (AppVoicePolicy.explicitlyMale(voice)) tr(" · رجالي", " · Male") else "")
                    Row {
                        TextButton(enabled = !sample.isNullOrBlank(), onClick = {
                            if (sample != null) previewFailed = !AppSpeech.speak(
                                ctx, engine, sample, locale, "voice-preview-${System.nanoTime()}", previewId = voice.id
                            )
                        }) { Text(tr("استمع", "Preview")) }
                        TextButton(onClick = {
                            AppSpeech.saveVoice(ctx, locale, voice.id)
                            saved = voice.id
                        }) { Text(if (saved == voice.id) tr("مختار ✓", "Selected ✓") else tr("استخدام هذا الصوت", "Use this voice")) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("تم", "Done")) } }
    )
}
