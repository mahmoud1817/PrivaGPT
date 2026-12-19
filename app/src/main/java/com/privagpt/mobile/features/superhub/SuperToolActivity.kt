package com.privagpt.mobile.features.superhub

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.privagpt.mobile.features.apitester.ApiHttpTesterScreen
import com.privagpt.mobile.features.appinspector.AppInspectorScreen
import com.privagpt.mobile.features.assistanttrigger.AssistantShortcutsScreen
import com.privagpt.mobile.features.assistanttrigger.ShortcutDispatcher
import com.privagpt.mobile.features.assistanttrigger.ShortcutTargetAction
import com.privagpt.mobile.features.audioreader.AudioReaderScreen
import com.privagpt.mobile.features.batterylab.BatteryLabScreen
import com.privagpt.mobile.features.circlesearch.CircleSearchScreen
import com.privagpt.mobile.features.clipboard.ClipboardVaultScreen
import com.privagpt.mobile.features.clipsanitizer.ClipboardSanitizerScreen
import com.privagpt.mobile.features.colorstudio.ColorStudioScreen
import com.privagpt.mobile.features.converter.SmartConverterScreen
import com.privagpt.mobile.features.devkit.DevSwissKnifeScreen
import com.privagpt.mobile.features.directchat.DirectChatScreen
import com.privagpt.mobile.features.docdiff.DocDiffCleanerScreen
import com.privagpt.mobile.features.expenses.ExpenseTrackerScreen
import com.privagpt.mobile.features.finance.LoanZakatScreen
import com.privagpt.mobile.features.focus.FocusPomodoroScreen
import com.privagpt.mobile.features.gpacalc.GpaCalculatorScreen
import com.privagpt.mobile.features.habits.HabitTrackerScreen
import com.privagpt.mobile.features.imgcompress.ImageCompressorScreen
import com.privagpt.mobile.features.macros.MacroRoutinesScreen
import com.privagpt.mobile.features.markdown.MarkdownStudioScreen
import com.privagpt.mobile.features.netdiag.NetworkDiagScreen
import com.privagpt.mobile.features.passaudit.PasswordAuditorScreen
import com.privagpt.mobile.features.pdfkit.PdfToolkitScreen
import com.privagpt.mobile.features.prayerhijri.PrayerHijriScreen
import com.privagpt.mobile.features.qrstudio.QrStudioScreen
import com.privagpt.mobile.features.scamshield.ScamShieldScreen
import com.privagpt.mobile.features.scisolver.ScientificSolverScreen
import com.privagpt.mobile.features.sensors.SensorToolboxScreen
import com.privagpt.mobile.features.soundmeter.SoundDecibelScreen
import com.privagpt.mobile.features.speedreader.SpeedReaderScreen
import com.privagpt.mobile.features.studyhub.StudyFlashcardsScreen
import com.privagpt.mobile.features.taskplanner.TaskPlannerScreen
import com.privagpt.mobile.features.textcypher.TextCypherScreen
import com.privagpt.mobile.features.vault.EncryptedVaultScreen
import com.privagpt.mobile.features.voicememo.VoiceMemoScreen
import com.privagpt.mobile.features.widgets.WidgetsGalleryScreen
import com.privagpt.mobile.features.worldclock.WorldClockScreen
import com.privagpt.mobile.features.zipkit.ZipArchiverScreen
import com.privagpt.mobile.ui.theme.LocalThemeSpec
import com.privagpt.mobile.ui.theme.PrivaGptTheme
import com.privagpt.mobile.ui.theme.ThemeBackdrop

fun isSuperToolImplemented(@Suppress("UNUSED_PARAMETER") tool: SuperToolId): Boolean = true

@Composable
fun SuperToolRenderer(
    tool: SuperToolId,
    onBack: () -> Unit
) {
    when (tool) {
        SuperToolId.ASSISTANT_SHORTCUTS -> AssistantShortcutsScreen(onBack = onBack)
        SuperToolId.CIRCLE_TO_SEARCH -> CircleSearchScreen(onBack = onBack)
        SuperToolId.WIDGETS_GALLERY -> WidgetsGalleryScreen(onBack = onBack)
        SuperToolId.QR_STUDIO -> QrStudioScreen(onBack = onBack)
        SuperToolId.CLIPBOARD_VAULT -> ClipboardVaultScreen(onBack = onBack)
        SuperToolId.VOICE_MEMO -> VoiceMemoScreen(onBack = onBack)
        SuperToolId.PDF_TOOLKIT -> PdfToolkitScreen(onBack = onBack)
        SuperToolId.SCAM_SHIELD -> ScamShieldScreen(onBack = onBack)
        SuperToolId.EXPENSE_TRACKER -> ExpenseTrackerScreen(onBack = onBack)
        SuperToolId.SMART_CONVERTER -> SmartConverterScreen(onBack = onBack)
        SuperToolId.STUDY_FLASHCARDS -> StudyFlashcardsScreen(onBack = onBack)
        SuperToolId.APP_INSPECTOR -> AppInspectorScreen(onBack = onBack)
        SuperToolId.NETWORK_DIAG -> NetworkDiagScreen(onBack = onBack)
        SuperToolId.MACRO_ROUTINES -> MacroRoutinesScreen(onBack = onBack)
        SuperToolId.FOCUS_POMODORO -> FocusPomodoroScreen(onBack = onBack)
        SuperToolId.DIRECT_CHAT -> DirectChatScreen(onBack = onBack)
        SuperToolId.AUDIO_READER -> AudioReaderScreen(onBack = onBack)
        SuperToolId.DEV_SWISS_KNIFE -> DevSwissKnifeScreen(onBack = onBack)
        SuperToolId.ENCRYPTED_VAULT -> EncryptedVaultScreen(onBack = onBack)
        SuperToolId.TASKS_PLANNER -> TaskPlannerScreen(onBack = onBack)
        SuperToolId.HABIT_TRACKER -> HabitTrackerScreen(onBack = onBack)
        SuperToolId.SCIENTIFIC_SOLVER -> ScientificSolverScreen(onBack = onBack)
        SuperToolId.GPA_CALCULATOR -> GpaCalculatorScreen(onBack = onBack)
        SuperToolId.LOAN_ZAKAT_CALC -> LoanZakatScreen(onBack = onBack)
        SuperToolId.PRAYER_HIJRI -> PrayerHijriScreen(onBack = onBack)
        SuperToolId.WORLD_CLOCK -> WorldClockScreen(onBack = onBack)
        SuperToolId.IMAGE_COMPRESSOR -> ImageCompressorScreen(onBack = onBack)
        SuperToolId.COLOR_STUDIO -> ColorStudioScreen(onBack = onBack)
        SuperToolId.DOC_DIFF_CLEANER -> DocDiffCleanerScreen(onBack = onBack)
        SuperToolId.MARKDOWN_STUDIO -> MarkdownStudioScreen(onBack = onBack)
        SuperToolId.ZIP_ARCHIVER -> ZipArchiverScreen(onBack = onBack)
        SuperToolId.BATTERY_LAB -> BatteryLabScreen(onBack = onBack)
        SuperToolId.SENSOR_TOOLBOX -> SensorToolboxScreen(onBack = onBack)
        SuperToolId.SOUND_DECIBEL_METER -> SoundDecibelScreen(onBack = onBack)
        SuperToolId.API_HTTP_TESTER -> ApiHttpTesterScreen(onBack = onBack)
        SuperToolId.PASSWORD_AUDITOR -> PasswordAuditorScreen(onBack = onBack)
        SuperToolId.CLIPBOARD_SANITIZER -> ClipboardSanitizerScreen(onBack = onBack)
        SuperToolId.TEXT_CYPHER_CODEC -> TextCypherScreen(onBack = onBack)
        SuperToolId.SPEED_READER_RSVP -> SpeedReaderScreen(onBack = onBack)
    }
}

/**
 * Single lightweight Compose Activity host for launching any of the 39 standalone tools directly
 * from Home Screen Widgets, App Shortcuts, Quick Tiles, or Hardware Shortcut dispatch trampolines.
 */
class SuperToolActivity : ComponentActivity() {

    private var activeToolState by mutableStateOf<SuperToolId?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        if (handleDispatchTrampoline(intent)) return
        val restoredId = savedInstanceState?.getString(STATE_ACTIVE_TOOL_ID)
        activeToolState = if (!restoredId.isNullOrBlank()) {
            SuperToolId.fromId(restoredId)
        } else {
            resolveAuthorizedTool(this, intent)
        }

        setContent {
            PrivaGptTheme {
                val themeSpec = LocalThemeSpec.current
                LaunchedEffect(activeToolState) {
                    if (activeToolState == SuperToolId.ENCRYPTED_VAULT) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
                LaunchedEffect(themeSpec.isLight) {
                    val barStyle = if (themeSpec.isLight) {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    } else {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                }

                BackHandler(enabled = activeToolState != null) {
                    activeToolState = null
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    ThemeBackdrop(modifier = Modifier.fillMaxSize())
                    Scaffold(modifier = Modifier.imePadding(), containerColor = Color.Transparent) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                        ) {
                            val tool = activeToolState
                            if (tool == null) {
                                SuperToolsHubScreen(
                                    onBack = { finish() },
                                    onOpenTool = { picked -> activeToolState = picked }
                                )
                            } else {
                                SuperToolRenderer(
                                    tool = tool,
                                    onBack = { activeToolState = null }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        activeToolState?.let { outState.putString(STATE_ACTIVE_TOOL_ID, it.id) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleDispatchTrampoline(intent)) return
        activeToolState = resolveAuthorizedTool(this, intent)
    }

    private fun handleDispatchTrampoline(intent: Intent?): Boolean {
        val rawShortcut = intent?.getStringExtra(EXTRA_DISPATCH_SHORTCUT)?.trim().orEmpty()
        if (rawShortcut.isBlank()) return false
        val action = resolveAuthorizedShortcutAction(this, intent)
        if (action != null && action != ShortcutTargetAction.DISABLED) {
            ShortcutDispatcher.dispatch(this, action)
        }
        finish()
        return true
    }

    companion object {
        private const val STATE_ACTIVE_TOOL_ID = "state_active_tool_id"
        const val EXTRA_OPEN_TOOL_ID = "extra_open_tool_id"
        const val EXTRA_DISPATCH_SHORTCUT = "extra_dispatch_shortcut"
        const val EXTRA_INTERNAL_AUTH = "extra_privagpt_internal_auth"

        private val EXTERNAL_SHORTCUT_ALLOWLIST = setOf(
            SuperToolId.CIRCLE_TO_SEARCH,
            SuperToolId.ASSISTANT_SHORTCUTS,
            SuperToolId.WIDGETS_GALLERY
        )

        @Synchronized
        fun internalAuthToken(context: Context): String =
            internalAuthTokenInDir(context.applicationContext.noBackupFilesDir)

        @Synchronized
        internal fun internalAuthTokenInDir(dir: File): String {
            val file = File(dir, "internal_activity_token")
            if (file.isFile) {
                val existing = runCatching { file.readText().trim() }.getOrDefault("")
                if (existing.length >= 32) return existing
            }
            val generated = UUID.randomUUID().toString() + UUID.randomUUID().toString()
            runCatching {
                dir.mkdirs()
                file.writeText(generated)
            }
            return generated
        }

        fun attachInternalAuth(context: Context, intent: Intent): Intent =
            intent.putExtra(EXTRA_INTERNAL_AUTH, internalAuthToken(context))

        fun hasValidInternalAuth(context: Context, intent: Intent?): Boolean =
            tokensMatch(intent?.getStringExtra(EXTRA_INTERNAL_AUTH).orEmpty(), internalAuthToken(context))

        internal fun tokensMatch(supplied: String, expected: String): Boolean =
            supplied.isNotBlank() &&
                MessageDigest.isEqual(
                    supplied.toByteArray(Charsets.UTF_8),
                    expected.toByteArray(Charsets.UTF_8)
                )

        internal fun resolveAuthorizedTool(context: Context, intent: Intent?): SuperToolId? =
            resolveAuthorizedToolId(
                rawToolId = intent?.getStringExtra(EXTRA_OPEN_TOOL_ID),
                hasValidAuth = hasValidInternalAuth(context, intent)
            )

        internal fun resolveAuthorizedToolId(rawToolId: String?, hasValidAuth: Boolean): SuperToolId? {
            val requested = SuperToolId.fromId(rawToolId) ?: return null
            return if (hasValidAuth || requested in EXTERNAL_SHORTCUT_ALLOWLIST) requested else null
        }

        internal fun resolveAuthorizedShortcutAction(context: Context, intent: Intent?): ShortcutTargetAction? =
            resolveAuthorizedShortcut(
                rawShortcut = intent?.getStringExtra(EXTRA_DISPATCH_SHORTCUT),
                hasValidAuth = hasValidInternalAuth(context, intent)
            )

        internal fun resolveAuthorizedShortcut(rawShortcut: String?, hasValidAuth: Boolean): ShortcutTargetAction? {
            val clean = rawShortcut?.trim().orEmpty()
            if (clean.isBlank() || !hasValidAuth) return null
            return ShortcutTargetAction.fromPref(clean, ShortcutTargetAction.DISABLED)
                .takeIf { it != ShortcutTargetAction.DISABLED }
        }

        fun launch(context: Context, tool: SuperToolId) {
            context.startActivity(
                Intent(context, SuperToolActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(EXTRA_OPEN_TOOL_ID, tool.id)
                    attachInternalAuth(context, this)
                }
            )
        }
    }
}
