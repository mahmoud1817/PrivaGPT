package com.privagpt.mobile.features.screentranslate

import java.net.URLEncoder

/** Build only Google's text-translator URL; approved content cannot become URL fields or change the destination. */
internal fun googleTranslateWebUrl(text: String, source: String, target: String): String {
    fun queryComponent(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    return "https://translate.google.com/?sl=" + queryComponent(googleTranslateLanguage(source, true)) +
        "&tl=" + queryComponent(googleTranslateLanguage(target, false)) +
        "&text=" + queryComponent(text) + "&op=translate"
}
