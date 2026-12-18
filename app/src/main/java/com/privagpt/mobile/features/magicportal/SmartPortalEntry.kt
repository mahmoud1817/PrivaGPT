package com.privagpt.mobile.features.magicportal

/** The historical Activity name stays in place for installed shortcuts. */
internal object SmartPortalEntry {
    const val MAX_CHARS = 12_000

    /** Never look for alternative extras or the clipboard when a public action has no text. */
    fun selectedText(action: String?, processText: CharSequence?, sharedText: CharSequence?,
                     internalText: CharSequence?): String = when (action) {
        "android.intent.action.PROCESS_TEXT" -> limit(processText).trim()
        "android.intent.action.SEND" -> limit(sharedText).trim()
        null -> limit(internalText).trim()
        else -> ""
    }

    fun limit(value: CharSequence?): String {
        val text = value ?: return ""
        return text.subSequence(0, minOf(text.length, MAX_CHARS)).toString()
    }
}
