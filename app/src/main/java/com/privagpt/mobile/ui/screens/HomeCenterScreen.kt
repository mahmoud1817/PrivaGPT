package com.privagpt.mobile.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.R
import com.privagpt.mobile.features.assistanttrigger.LiveVoiceAssistantService
import com.privagpt.mobile.features.assistanttrigger.VoiceAssistantEntrySheet
import com.privagpt.mobile.features.calltranslate.CallInterpreterService
import com.privagpt.mobile.features.circlesearch.CircleToSearchOverlayService
import com.privagpt.mobile.features.incall.InAppCallActivity
import com.privagpt.mobile.features.livesub.LiveSubtitleService
import com.privagpt.mobile.features.screentranslate.ScreenTranslateOverlayService
import com.privagpt.mobile.features.superhub.AssistantCapability
import com.privagpt.mobile.features.superhub.AssistantCapabilityCatalog
import com.privagpt.mobile.features.superhub.AssistantCapabilityGroup
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.superhub.UnifiedToolCatalog
import com.privagpt.mobile.service.overlay.FloatingAssistantOverlayService
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCrimson
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeCenterScreen(
    vm: PrivaViewModel,
    onOpenFilesTab: () -> Unit,
    onOpenSetup: (AssistantSetupSection) -> Unit,
    initialToolKey: String? = null,
    onConsumeInitialToolKey: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val a11yReady by vm.accessibilityConnected.collectAsState()
    val voiceRunning by LiveVoiceAssistantService.running.collectAsState()
    val overlayRunning by FloatingAssistantOverlayService.isRunning.collectAsState()
    val liveSubRunning by LiveSubtitleService.isRunning.collectAsState()
    val callRunning by CallInterpreterService.isRunning.collectAsState()
    val screenTransRunning by ScreenTranslateOverlayService.isRunning.collectAsState()
    val circleRunning by CircleToSearchOverlayService.isRunning.collectAsState()
    var showVoiceAssistant by rememberSaveable { mutableStateOf(false) }
    if (showVoiceAssistant) {
        VoiceAssistantEntrySheet(
            running = voiceRunning,
            accessibilityAvailable = a11yReady,
            onDismiss = { showVoiceAssistant = false }
        )
    }
    val emerald = themeEmerald()
    val crimson = themeCrimson()
    UnifiedToolsScreen(
        vm = vm,
        onOpenFilesTab = onOpenFilesTab,
        onOpenSetup = onOpenSetup,
        initialToolKey = initialToolKey?.let(AssistantCapabilityCatalog::canonicalKey),
        onConsumeInitialToolKey = onConsumeInitialToolKey,
        onOpenSpecialTool = { key ->
            when (key) {
                AssistantCapabilityCatalog.VOICE -> { showVoiceAssistant = true; true }
                AssistantCapabilityCatalog.IN_APP_CALL -> {
                    ctx.startActivity(Intent(ctx, InAppCallActivity::class.java))
                    true
                }
                AssistantCapabilityCatalog.TRANSLATION_KEYBOARD -> {
                    onOpenSetup(AssistantSetupSection.KEYBOARD)
                    true
                }
                else -> false
            }
        },
        header = {
        // 3. Active Floating Overlays Strip
        if (voiceRunning || overlayRunning || liveSubRunning || callRunning || screenTransRunning || circleRunning) {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = emerald.copy(alpha = 0.14f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val activeNames = buildList {
                        if (voiceRunning) add(tr("المساعد الصوتي", "Voice assistant"))
                        if (overlayRunning) add(tr("الزر العائم", "Floating Assistant"))
                        if (liveSubRunning) add(tr("الترجمة الحية", "Live Subtitles"))
                        if (callRunning) add(tr("لوحة مساعد المكالمة", "Call companion overlay"))
                        if (screenTransRunning) add(tr("ترجمة الشاشة", "Screen Translate"))
                        if (circleRunning) add(tr("دائرة البحث", "Circle Search"))
                    }.joinToString(" • ")
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("خدمات نشطة فوق الشاشة", "Active screen overlays"),
                            style = MaterialTheme.typography.labelMedium,
                            color = emerald,
                            fontWeight = FontWeight.Bold
                        )
                        Text(activeNames, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = crimson, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        onClick = {
                            if (voiceRunning) LiveVoiceAssistantService.requestStop(ctx)
                            if (overlayRunning) FloatingAssistantOverlayService.stop(ctx)
                            if (liveSubRunning) LiveSubtitleService.stop(ctx)
                            if (callRunning) CallInterpreterService.stop(ctx)
                            if (screenTransRunning) ScreenTranslateOverlayService.stop(ctx)
                            if (circleRunning) CircleToSearchOverlayService.stop(ctx)
                        }
                    ) { Text(tr("إيقاف الكل", "Stop all"), maxLines = 1) }
                }
            }
        }

        }
    )
}
