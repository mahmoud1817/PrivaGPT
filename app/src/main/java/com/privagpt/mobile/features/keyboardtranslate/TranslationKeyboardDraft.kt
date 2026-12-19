package com.privagpt.mobile.features.keyboardtranslate

/** Memory-only draft with both editor and revision guards, independent of Android lifecycle glue. */
internal class TranslationKeyboardDraft {
    data class Snapshot(val editorGeneration: Long, val revision: Long, val text: String)
    private var editorGeneration = 0L
    private var revision = 0L
    private var allowed = false
    var text: String = ""
        private set

    fun editorChanged(allow: Boolean) {
        editorGeneration++
        allowed = allow
        clear()
    }

    fun append(key: String) {
        if (!allowed || key.isEmpty() || text.length + key.length > 1_500) return
        text += key
        revision++
    }

    fun set(value: String) {
        if (!allowed) return
        val trimmed = value.take(1_500)
        text = trimmed
        revision++
    }

    fun backspace() {
        if (!allowed || text.isEmpty()) return
        val start = text.offsetByCodePoints(text.length, -1)
        text = text.substring(0, start)
        revision++
    }

    fun invalidate() {
        revision++
    }

    fun clear() {
        text = ""
        invalidate()
    }

    fun snapshot(): Snapshot? = if (allowed && text.isNotBlank()) {
        Snapshot(editorGeneration, revision, text.trim())
    } else null

    fun matches(snapshot: Snapshot): Boolean =
        allowed && snapshot.editorGeneration == editorGeneration && snapshot.revision == revision
}
