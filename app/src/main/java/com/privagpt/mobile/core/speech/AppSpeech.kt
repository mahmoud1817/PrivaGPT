package com.privagpt.mobile.core.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.privagpt.mobile.ui.theme.AppLocale
import java.util.Locale

/** All app playback stays with installed device voices, including private screen text. */
internal object AppSpeech {
    private fun prefs(context: Context) =
        context.getSharedPreferences("interpreter_voice_v1", Context.MODE_PRIVATE) // Retain existing choices.

    private fun key(locale: Locale) = "voice_" + locale.language

    fun savedVoice(context: Context, locale: Locale): String? = prefs(context).getString(key(locale), null)

    fun saveVoice(context: Context, locale: Locale, voiceId: String?) {
        prefs(context).edit().apply {
            if (voiceId == null) remove(key(locale)) else putString(key(locale), voiceId)
        }.apply()
    }

    fun localeForText(text: String): Locale =
        if (text.any { Character.isLetter(it) && Character.UnicodeScript.of(it.code) == Character.UnicodeScript.ARABIC }) {
            Locale.forLanguageTag("ar-EG")
        } else Locale.US

    private fun Voice.option() = AppVoiceOption(
        name, locale, quality, isNetworkConnectionRequired, features.orEmpty()
    )

    fun options(engine: TextToSpeech, locale: Locale): List<AppVoiceOption> = runCatching {
        AppVoicePolicy.options(engine.voices.orEmpty().map { it.option() }, locale)
    }.getOrDefault(emptyList())

    fun unavailable(context: Context) = AppLocale.pick(
        "تعذّر تشغيل صوت محلي لهذه اللغة. جرّب الأصوات من القارئ أو المترجم، أو ثبّت حزمة صوت محلية من إعدادات أندرويد.",
        "Could not play a local voice for this language. Preview and choose a voice in Reader or Interpreter, or install an offline voice in Android settings.",
        context
    )

    fun speak(
        context: Context,
        engine: TextToSpeech,
        text: String,
        locale: Locale,
        utteranceId: String,
        speed: Float = 1f,
        queueMode: Int = TextToSpeech.QUEUE_FLUSH,
        previewId: String? = null
    ): Boolean = runCatching {
        if (text.isBlank()) return@runCatching false
        val voices = engine.voices.orEmpty().associateBy { it.name }
        val options = voices.values.map { it.option() }
        val chosen = if (previewId != null) {
            AppVoicePolicy.options(options, locale).firstOrNull { it.id == previewId }
        } else AppVoicePolicy.select(options, locale, savedVoice(context, locale))
        val voice = chosen?.id?.let(voices::get) ?: return@runCatching false
        engine.setVoice(voice) == TextToSpeech.SUCCESS &&
            engine.setPitch(1f) == TextToSpeech.SUCCESS &&
            engine.setSpeechRate(AppVoicePolicy.rate(speed)) == TextToSpeech.SUCCESS &&
            engine.speak(text.take(TextToSpeech.getMaxSpeechInputLength()), queueMode, null, utteranceId) ==
                TextToSpeech.SUCCESS
    }.getOrDefault(false)
}
