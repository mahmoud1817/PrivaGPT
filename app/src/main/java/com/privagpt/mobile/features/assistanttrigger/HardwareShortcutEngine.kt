package com.privagpt.mobile.features.assistanttrigger

import android.content.Context
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** Actions that can be triggered from double-pressing volume keys or hardware AI keys. */
enum class ShortcutTargetAction(val titleAr: String, val titleEn: String) {
    VOICE_ASSISTANT_INSTANT("🎙️ المساعد الصوتي الفوري (تحدّث مباشرةً)", "Instant Voice Assistant"),
    SCREEN_GEMINI_LIVE("👁️ المساعد مع خيار قراءة الشاشة محليًا", "Assistant with optional local screen reading"),
    ASSISTANT_POPUP("🤖 نافذة المساعد العائمة", "Floating AI Assistant"),
    CIRCLE_TO_SEARCH("⭕ دائرة البحث (Circle Search)", "Circle to Search"),
    SCREEN_TRANSLATE("🌍 ترجمة الشاشة العائمة", "Floating Screen Translate"),
    LIVE_SUBTITLES("🎬 الترجمة الفورية للصوت", "Live Subtitles"),
    MAGIC_PORTAL("⚡ البوابة الذكية (Smart Portal)", "Smart Portal"),
    VOICE_MEMO("🎙️ تسجيل ملاحظة/محاضرة", "Voice Memo"),
    DISABLED("🔕 معطّل", "Disabled");

    companion object {
        fun fromPref(raw: String?, fallback: ShortcutTargetAction): ShortcutTargetAction =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: fallback
    }
}

/**
 * Pure-Kotlin state machine detecting crisp double-press gestures on Volume Up/Down
 * and single presses on dedicated hardware AI / Search buttons without delaying normal
 * single volume adjustments or long-press continuous volume holds.
 */
class DoublePressKeyDetector(var windowMs: Long = 380L) {

    private var lastKeyCode: Int = KeyEvent.KEYCODE_UNKNOWN
    private var lastDownTimeMs: Long = 0L

    fun onKeyEvent(
        keyCode: Int,
        action: Int,
        eventTimeMs: Long,
        repeatCount: Int,
        volUpAction: ShortcutTargetAction,
        volDownAction: ShortcutTargetAction,
        aiKeyAction: ShortcutTargetAction,
        shortcutsEnabled: Boolean = true
    ): ShortcutTargetAction? {
        if (!shortcutsEnabled) {
            reset()
            return null
        }
        if (action != KeyEvent.ACTION_DOWN || repeatCount > 0) return null

        if (keyCode == KeyEvent.KEYCODE_ASSIST ||
            keyCode == KeyEvent.KEYCODE_VOICE_ASSIST ||
            keyCode == KeyEvent.KEYCODE_SEARCH
        ) {
            lastKeyCode = KeyEvent.KEYCODE_UNKNOWN
            lastDownTimeMs = 0L
            return aiKeyAction.takeIf { it != ShortcutTargetAction.DISABLED }
        }

        val target = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> volUpAction
            KeyEvent.KEYCODE_VOLUME_DOWN -> volDownAction
            else -> return null
        }
        if (target == ShortcutTargetAction.DISABLED) return null

        val effectiveWindow = windowMs.coerceIn(200L, 800L)
        val isDoubleTap = keyCode == lastKeyCode &&
            lastDownTimeMs > 0L &&
            (eventTimeMs - lastDownTimeMs) in 1L..effectiveWindow

        return if (isDoubleTap) {
            lastKeyCode = KeyEvent.KEYCODE_UNKNOWN
            lastDownTimeMs = 0L
            target
        } else {
            lastKeyCode = keyCode
            lastDownTimeMs = eventTimeMs
            null
        }
    }

    fun reset() {
        lastKeyCode = KeyEvent.KEYCODE_UNKNOWN
        lastDownTimeMs = 0L
    }
}

object HardwareShortcutPrefs {
    const val KEY_VOL_UP_DOUBLE = "shortcut_vol_up_double"
    const val KEY_VOL_DOWN_DOUBLE = "shortcut_vol_down_double"
    const val KEY_AI_BUTTON = "shortcut_hardware_ai_key"
    const val KEY_DOUBLE_WINDOW_MS = "shortcut_double_window_ms"
}


/** One OS-visible preference shared via an atomic file marker by the app and :core process. */
internal object AssistantShortcutPolicy {
    private const val DISABLED_MARKER = "assistant_system_shortcuts_paused"
    private val _revision = MutableStateFlow(0L)
    val revision = _revision.asStateFlow()

    private fun marker(context: Context): File = File(context.noBackupFilesDir, DISABLED_MARKER)

    // Do not use SharedPreferences: the Android assistant lives in a different process.
    fun isEnabled(context: Context): Boolean = runCatching { !marker(context).exists() }.getOrDefault(false)

    @Synchronized
    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        val saved = runCatching {
            val file = marker(context)
            if (enabled) {
                if (file.exists()) file.delete()
            } else {
                file.createNewFile()
            }
            enabled == !file.exists()
        }.getOrDefault(false)
        if (saved) _revision.update { it + 1 }
        return saved
    }

    fun permitsPopup(systemShortcutsEnabled: Boolean, isPrivateManualEntry: Boolean): Boolean =
        systemShortcutsEnabled || isPrivateManualEntry
}
