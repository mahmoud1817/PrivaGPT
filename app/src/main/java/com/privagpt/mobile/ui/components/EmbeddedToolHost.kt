package com.privagpt.mobile.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.privagpt.mobile.features.autoreply.AutoReplyScreen
import com.privagpt.mobile.features.calltranslate.InterpreterScreen
import com.privagpt.mobile.features.livesub.LiveSubtitleStudioScreen
import com.privagpt.mobile.features.magicportal.MagicPortalScreen
import com.privagpt.mobile.features.photostudio.PhotoStudioScreen
import com.privagpt.mobile.features.screentranslate.ScreenTranslateScreen
import com.privagpt.mobile.features.smartnotes.SmartNotesScreen
import com.privagpt.mobile.features.smartnotif.SmartNotificationScreen
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.superhub.SuperToolRenderer
import com.privagpt.mobile.features.superhub.UnifiedToolCatalog
import com.privagpt.mobile.features.websearch.WebSearchScreen
import com.privagpt.mobile.service.overlay.FloatingAssistantOverlayService
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.screens.FeatureLabScreen
import com.privagpt.mobile.ui.theme.tr

internal fun launchToolEntry(
    context: Context,
    key: String,
    onOpenInline: (String) -> Unit
) {
    if (key != UnifiedToolCatalog.KEY_FLOATING_ASSISTANT) {
        onOpenInline(key)
        return
    }
    when {
        FloatingAssistantOverlayService.isRunning.value -> FloatingAssistantOverlayService.stop(context)
        Settings.canDrawOverlays(context) -> FloatingAssistantOverlayService.start(context)
        else -> context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

@Composable
fun EmbeddedToolHost(
    openKey: String,
    vm: PrivaViewModel,
    smartNotesSeed: String,
    onSetSmartNotesSeed: (String) -> Unit,
    onOpenToolKey: (String) -> Unit,
    onOpenFilesTab: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val superTool = SuperToolId.fromId(openKey)
    if (superTool != null) {
        SuperToolRenderer(tool = superTool, onBack = onClose)
        return
    }
    when (openKey) {
        UnifiedToolCatalog.KEY_LIVE_SUBTITLES -> {
            LiveSubtitleStudioScreen(onBack = onClose, onOpenFilesTab = onOpenFilesTab)
        }
        UnifiedToolCatalog.KEY_CALL_INTERPRETER -> {
            InterpreterScreen(onBack = onClose, onOpenFilesTab = onOpenFilesTab)
        }
        UnifiedToolCatalog.KEY_SCREEN_TRANSLATE -> {
            ScreenTranslateScreen(onBack = onClose, onOpenFilesTab = onOpenFilesTab)
        }
        UnifiedToolCatalog.KEY_MAGIC_PORTAL -> {
            MagicPortalScreen(
                onBack = onClose,
                onOpenSmartNotes = { txt ->
                    onSetSmartNotesSeed(txt)
                    onOpenToolKey(UnifiedToolCatalog.KEY_SMART_NOTES)
                },
                onOpenFilesTab = onOpenFilesTab
            )
        }
        UnifiedToolCatalog.KEY_AUTO_REPLY -> {
            AutoReplyScreen(onBack = onClose)
        }
        UnifiedToolCatalog.KEY_SMART_NOTIFS -> {
            SmartNotificationScreen(onBack = onClose, onOpenFilesTab = onOpenFilesTab)
        }
        UnifiedToolCatalog.KEY_PHOTO_STUDIO -> {
            PhotoStudioScreen(onBack = onClose)
        }
        UnifiedToolCatalog.KEY_WEB_SEARCH -> {
            WebSearchScreen(onBack = onClose, onOpenFilesTab = onOpenFilesTab)
        }
        UnifiedToolCatalog.KEY_SMART_NOTES -> {
            SmartNotesScreen(
                initialText = smartNotesSeed,
                onBack = {
                    onSetSmartNotesSeed("")
                    onClose()
                },
                onOpenFilesTab = onOpenFilesTab
            )
        }
        UnifiedToolCatalog.KEY_WRITING_ASSISTANT -> {
            SmartNotesScreen(
                initialText = smartNotesSeed,
                onBack = {
                    onSetSmartNotesSeed("")
                    onClose()
                },
                onOpenFilesTab = onOpenFilesTab
            )
        }
        UnifiedToolCatalog.KEY_OS_AGENT_CONSOLE -> {
            Column(modifier = Modifier.fillMaxSize()) {
                ToolTopBar(
                    title = tr("وحدة تحكم الوكيل (OS Agent)", "OS Agent Console"),
                    badge = tr("🦾 وحدة تحكم الوكيل", "🦾 OS Agent Console"),
                    onBack = onClose
                )
                FeatureLabScreen(vm = vm, onOpenFilesTab = onOpenFilesTab)
            }
        }
        else -> onClose()
    }
}
