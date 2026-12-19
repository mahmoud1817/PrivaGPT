package com.privagpt.mobile.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.privagpt.mobile.features.superhub.SuperToolCategory
import com.privagpt.mobile.features.superhub.UnifiedToolEntry

internal fun sectionIcon(section: String): ImageVector = when (section) {
    "AI_MEDIA" -> PrivaIcons.AutoAwesome
    "PRIVACY" -> Icons.Default.Lock
    "TRANSLATION" -> PrivaIcons.Subtitles
    "CALLS" -> Icons.Default.Phone
    "SPEECH", "VOICE" -> PrivaIcons.Mic
    "SCREEN" -> Icons.Default.Search
    "WRITING" -> PrivaIcons.EditNote
    "STUDY" -> PrivaIcons.Layers
    "MEDIA" -> PrivaIcons.CenterFocusStrong
    "AUTOMATION" -> Icons.Default.Settings
    "FINANCE_TIME" -> Icons.Default.DateRange
    "DEVICE" -> PrivaIcons.Memory
    "SECURITY_DEV" -> Icons.Default.Lock
    else -> PrivaIcons.Dashboard
}

internal fun featureIcon(entry: UnifiedToolEntry): ImageVector = featureIcon(entry.key, entry.category)

internal fun featureIcon(key: String, category: SuperToolCategory? = null): ImageVector = when (key) {
    "clipboard_sanitizer", "doc_diff_cleaner" -> PrivaIcons.Filter
    "flagship_web_search", "app_inspector" -> Icons.Default.Search
    "circle_to_search", "qr_studio", "flagship_photo_studio", "image_compressor" -> PrivaIcons.CenterFocusStrong
    "visible_voice_assistant", "voice_memo" -> PrivaIcons.Mic
    "audio_reader", "sound_decibel_meter", "focus_pomodoro" -> PrivaIcons.Headphones
    "flagship_screen_translate", "flagship_live_subtitles", "translation_keyboard_settings" -> PrivaIcons.Subtitles
    "in_app_voice_call", "flagship_call_interpreter" -> Icons.Default.Phone
    "direct_chat", "flagship_auto_reply" -> PrivaIcons.Chat
    "flagship_smart_notifications" -> Icons.Default.Notifications
    "flagship_smart_notes", "flagship_writing_assistant", "markdown_studio", "tasks_planner" -> PrivaIcons.EditNote
    "flagship_magic_portal", "clipboard_vault" -> PrivaIcons.ContentPasteGo
    "assistant_shortcuts", "macro_routines", "flagship_os_agent_console" -> Icons.Default.Settings
    "floating_assistant_popup" -> PrivaIcons.AutoAwesome
    "encrypted_vault", "password_auditor", "scam_shield", "text_cypher_codec" -> Icons.Default.Lock
    "widgets_gallery" -> PrivaIcons.Dashboard
    "world_clock" -> PrivaIcons.History
    "prayer_hijri", "sensor_toolbox" -> Icons.Default.Place
    "habit_tracker" -> Icons.Default.Favorite
    "battery_lab" -> PrivaIcons.Bolt
    "speed_reader_rsvp", "network_diag" -> PrivaIcons.Speed
    else -> when (category) {
        SuperToolCategory.FILES_DOCS, SuperToolCategory.STUDY_TASKS -> PrivaIcons.Layers
        SuperToolCategory.MEDIA_AUDIO -> PrivaIcons.CenterFocusStrong
        SuperToolCategory.FINANCE_TIME -> Icons.Default.DateRange
        SuperToolCategory.SECURITY_DEV -> Icons.Default.Info
        SuperToolCategory.SCREEN_CALLS -> PrivaIcons.Chat
        else -> PrivaIcons.Dashboard
    }
}
