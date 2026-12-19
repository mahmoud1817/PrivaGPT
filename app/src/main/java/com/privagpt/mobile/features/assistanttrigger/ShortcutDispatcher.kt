package com.privagpt.mobile.features.assistanttrigger

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.features.circlesearch.CircleToSearchOverlayService
import com.privagpt.mobile.features.livesub.LiveSubtitleService
import com.privagpt.mobile.features.magicportal.MagicPortalActivity
import com.privagpt.mobile.features.screentranslate.ScreenTranslateOverlayService
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.service.overlay.FloatingAssistantOverlayService

/**
 * Shared dispatcher routing any triggered hardware key shortcut, widget tap, or Quick Tile
 * cleanly to its destination service or overlay activity.
 */
object ShortcutDispatcher {

    /** The Assistant tab's visible voice button also activates the foreground-owned shortcut. */
    fun launchVisibleVoiceAssistant(context: Context) {
        if (Settings.canDrawOverlays(context)) FloatingAssistantOverlayService.keepVoiceShortcut(context)
        dispatch(context, ShortcutTargetAction.VOICE_ASSISTANT_INSTANT)
    }

    fun dispatchSystemShortcut(context: Context, action: ShortcutTargetAction) {
        if (AssistantShortcutPolicy.isEnabled(context)) dispatch(context, action, systemEntry = true)
    }

    fun dispatch(context: Context, action: ShortcutTargetAction) = dispatch(context, action, systemEntry = false)

    private fun dispatch(context: Context, action: ShortcutTargetAction, systemEntry: Boolean) {
        when (action) {
            ShortcutTargetAction.DISABLED -> Unit
            ShortcutTargetAction.VOICE_ASSISTANT_INSTANT -> {
                AssistantPopupActivity.launch(
                    context = context,
                    autoStartVoice = true,
                    attachScreen = false,
                    captureFreshScreenshot = false,
                    systemEntry = systemEntry
                )
            }
            ShortcutTargetAction.SCREEN_GEMINI_LIVE -> {
                AssistantPopupActivity.launch(
                    context = context,
                    autoStartVoice = false,
                    attachScreen = false,
                    captureFreshScreenshot = false,
                    systemEntry = systemEntry
                )
            }
            ShortcutTargetAction.ASSISTANT_POPUP -> {
                AssistantPopupActivity.launch(
                    context = context,
                    autoStartVoice = false,
                    attachScreen = false,
                    captureFreshScreenshot = false,
                    systemEntry = systemEntry
                )
            }
            ShortcutTargetAction.CIRCLE_TO_SEARCH -> {
                if (ensureOverlay(context, "Circle to Search")) {
                    CircleToSearchOverlayService.start(context)
                }
            }
            ShortcutTargetAction.SCREEN_TRANSLATE -> {
                if (ensureOverlay(context, "Screen Translate")) {
                    ScreenTranslateOverlayService.start(context)
                }
            }
            ShortcutTargetAction.LIVE_SUBTITLES -> {
                if (!ensureOverlay(context, "Live Subtitles")) return
                if (Build.VERSION.SDK_INT >= 34 && context !is android.app.Activity) {
                    val intent = Intent(context, SuperToolActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        putExtra(SuperToolActivity.EXTRA_DISPATCH_SHORTCUT, ShortcutTargetAction.LIVE_SUBTITLES.name)
                    }
                    SuperToolActivity.attachInternalAuth(context, intent)
                    context.startActivity(intent)
                    return
                }
                val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    LiveSubtitleService.startMicMode(context)
                } else {
                    LiveSubtitleService.startDemoMode(context)
                }
            }
            ShortcutTargetAction.MAGIC_PORTAL -> {
                context.startActivity(
                    Intent(context, MagicPortalActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                )
            }
            ShortcutTargetAction.VOICE_MEMO -> {
                SuperToolActivity.launch(context, SuperToolId.VOICE_MEMO)
            }
        }
    }

    fun readShortcutSettings(context: Context): Triple<ShortcutTargetAction, ShortcutTargetAction, ShortcutTargetAction> {
        val prefs = context.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
        val volUp = ShortcutTargetAction.fromPref(
            prefs.getString(HardwareShortcutPrefs.KEY_VOL_UP_DOUBLE, null),
            ShortcutTargetAction.VOICE_ASSISTANT_INSTANT
        )
        val volDown = ShortcutTargetAction.fromPref(
            prefs.getString(HardwareShortcutPrefs.KEY_VOL_DOWN_DOUBLE, null),
            ShortcutTargetAction.CIRCLE_TO_SEARCH
        )
        val aiKey = ShortcutTargetAction.fromPref(
            prefs.getString(HardwareShortcutPrefs.KEY_AI_BUTTON, null),
            ShortcutTargetAction.VOICE_ASSISTANT_INSTANT
        )
        return Triple(volUp, volDown, aiKey)
    }

    fun readWindowMs(context: Context): Long {
        val prefs = context.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
        return prefs.getLong(HardwareShortcutPrefs.KEY_DOUBLE_WINDOW_MS, 380L).coerceIn(200L, 800L)
    }

    private fun ensureOverlay(context: Context, featureName: String): Boolean {
        if (Settings.canDrawOverlays(context)) return true
        Toast.makeText(context, "Grant Overlay permission for $featureName", Toast.LENGTH_SHORT).show()
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        return false
    }
}
