package com.privagpt.mobile.features.incall

/** Serve only three exact bundled URLs under the isolated origin; no general asset loader. */
internal object VoiceCallPage {
    const val HOST = "appassets.androidplatform.net"
    const val ORIGIN = "https://$HOST"
    const val PAGE_URL = "$ORIGIN/voice_call.html"
    const val CONTENT_SECURITY_POLICY =
        "default-src 'none'; script-src 'self'; style-src 'self'; connect-src wss:; media-src blob:; " +
            "object-src 'none'; child-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"

    enum class Asset(val filename: String, val mimeType: String) {
        PAGE("voice_call.html", "text/html"),
        SCRIPT("voice_call.js", "text/javascript"),
        STYLES("voice_call.css", "text/css")
    }

    fun localAsset(url: String, method: String, mainFrame: Boolean): Asset? {
        if (method != "GET") return null
        return if (mainFrame) {
            Asset.PAGE.takeIf { url == PAGE_URL }
        } else {
            Asset.entries.firstOrNull { it != Asset.PAGE && url == "$ORIGIN/${it.filename}" }
        }
    }

    fun localizedPage(html: String, appLanguageTag: String): String {
        val arabic = appLanguageTag.substringBefore('-').equals("ar", ignoreCase = true)
        val marker = """<html lang="ar" dir="rtl">"""
        require(html.contains(marker)) { "Missing call-page language marker" }
        return if (arabic) html else html.replaceFirst(marker, """<html lang="en" dir="ltr">""")
    }
}
