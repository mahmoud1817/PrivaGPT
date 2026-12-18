package com.privagpt.mobile.ui.screens

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.core.speech.AppVoicePicker
import com.privagpt.mobile.ui.theme.tr
import java.util.Locale

@Composable
internal fun SettingsVoicePanel() {
    val context = LocalContext.current.applicationContext
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    var status by remember { mutableStateOf<Int?>(null) }
    var selectedLanguage by rememberSaveable { mutableStateOf<String?>(null) }
    DisposableEffect(context) {
        val instance = TextToSpeech(context) { status = it }
        engine = instance
        onDispose {
            instance.stop()
            instance.shutdown()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("اختر صوت القراءة والنطق لكل لغة. يُستخدم الصوت نفسه في المحادثة والترجمة والقارئ.",
            "Choose each language’s playback voice. Chat, Translation and Reader use the same choice."))
        when (status) {
            null -> Text(tr("جارٍ تجهيز الأصوات…", "Loading voices…"))
            TextToSpeech.SUCCESS -> {
                listOf("ar" to "العربية", "en" to "English").forEach { (tag, label) ->
                    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { selectedLanguage = tag }) { Text(label) }
                }
            }
            else -> Text(tr("تعذّر بدء محرك القراءة. تحقّق من الأصوات المثبّتة في إعدادات Android.",
                "Could not start text-to-speech. Check installed voices in Android settings."))
        }
    }
    val currentEngine = engine
    val tag = selectedLanguage
    if (currentEngine != null && tag != null && status == TextToSpeech.SUCCESS) {
        AppVoicePicker(currentEngine, Locale.forLanguageTag(tag), example = null, onDismiss = {
            currentEngine.stop()
            selectedLanguage = null
        })
    }
}
