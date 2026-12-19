package com.privagpt.mobile.features.macros

import com.privagpt.mobile.core.speech.AppSpeech
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.core.hardware.FreezePreset
import com.privagpt.mobile.features.assistanttrigger.ShortcutDispatcher
import com.privagpt.mobile.features.assistanttrigger.ShortcutTargetAction
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.launch

private const val MACRO_PREFS = "privagpt_macros"
private const val KEY_CUSTOM_MACROS = "custom_json"

@Composable
fun MacroRoutinesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences(MACRO_PREFS, Context.MODE_PRIVATE) }

    var customRoutines by remember { mutableStateOf(MacroRoutinesEngine.decodeList(prefs.getString(KEY_CUSTOM_MACROS, null))) }
    var executionLog by remember { mutableStateOf("اختر أي روتين لتنفيذ خطواته بضغطة واحدة.") }

    var newTitle by remember { mutableStateOf("") }
    var incClip by remember { mutableStateOf(true) }
    var incRam by remember { mutableStateOf(false) }
    var incTool by remember { mutableStateOf(SuperToolId.TASKS_PLANNER.id) }
    var newTts by remember { mutableStateOf("تم تنفيذ الروتين المخصّص") }

    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        var inst: TextToSpeech? = null
        inst = TextToSpeech(ctx) { st ->
            if (st == TextToSpeech.SUCCESS) {
                ttsReady = true
            }
        }
        inst
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { tts.stop(); tts.shutdown() } }
    }

    fun persistCustom(next: List<MacroRoutine>) {
        customRoutines = next
        prefs.edit().putString(KEY_CUSTOM_MACROS, MacroRoutinesEngine.encodeList(next)).apply()
    }

    fun runRoutine(routine: MacroRoutine) {
        scope.launch {
            val logs = mutableListOf("▶ بدء: ${routine.titleAr}")
            routine.steps.forEach { step ->
                when (step.kind) {
                    MacroStepKind.CLEAR_CLIPBOARD -> {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        runCatching { cm?.clearPrimaryClip() }
                        logs += "✓ تم مسح الحافظة"
                    }
                    MacroStepKind.SPEAK_TTS -> {
                        val spoken = ttsReady && AppSpeech.speak(
                            ctx, tts, step.param, AppSpeech.localeForText(step.param), "macro_${System.nanoTime()}",
                            queueMode = TextToSpeech.QUEUE_ADD
                        )
                        logs += if (spoken) "🔊 طُلب النطق: ${step.param}" else AppSpeech.unavailable(ctx)
                    }
                    MacroStepKind.RAM_BOOST_SAFE -> {
                        val res = container.ramBoostManager.freezeBackgroundApps(FreezePreset.SAFE_BLOAT)
                        logs += res.fold(
                            onSuccess = { "⚡ RAM Boost: ${it.statusMessage ?: "تم بنجاح"}" },
                            onFailure = { "ℹ️ Shizuku غير مربوط — تخطي RAM Boost الآمن" }
                        )
                    }
                    MacroStepKind.DISPATCH_SHORTCUT -> {
                        val act = ShortcutTargetAction.fromPref(step.param, ShortcutTargetAction.ASSISTANT_POPUP)
                        ShortcutDispatcher.dispatch(ctx, act)
                        logs += "🚀 إطلاق: ${act.titleAr}"
                    }
                    MacroStepKind.OPEN_SUPER_TOOL -> {
                        SuperToolId.fromId(step.param)?.let { SuperToolActivity.launch(ctx, it) }
                        logs += "🧩 فتح: ${step.param}"
                    }
                    MacroStepKind.OPEN_SETTINGS_PANEL -> {
                        runCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        logs += "⚙️ فتح الإعدادات"
                    }
                    MacroStepKind.SEND_WHATSAPP_MESSAGE -> {
                        val parts = step.param.split("|", limit = 2)
                        val target = parts.getOrNull(0).orEmpty().trim()
                        val msg = parts.getOrNull(1).orEmpty().trim()
                        val res = com.privagpt.mobile.features.directchat.WhatsAppSendMacro.prepare(ctx, target, msg)
                        logs += "${if (res.success) "✓" else "⚠️"} واتساب: ${res.message}"
                    }
                }
            }
            executionLog = logs.joinToString("\n")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolBackButton(onBack = onBack)
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaCyan.copy(alpha = 0.16f)) {
                Text(
                    "⚙️ أتمتة المهام والروتين",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Surface(shape = RoundedCornerShape(14.dp), color = PrivaEmerald.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
            Text(
                executionLog,
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                color = PrivaEmerald
            )
        }

        (customRoutines + MacroRoutinesEngine.BUILT_IN_PRESETS).forEach { routine ->
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${routine.emoji} ${routine.titleAr}",
                            style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (!routine.isBuiltIn) {
                            OutlinedButton(onClick = { persistCustom(customRoutines.filterNot { it.id == routine.id }) }) {
                                Text("🗑️")
                            }
                        }
                    }
                    Text(routine.subtitleAr, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content))
                    Button(modifier = Modifier.fillMaxWidth(), onClick = { runRoutine(routine) }) {
                        Text("▶️ تشغيل الروتين (${routine.steps.size} خطوات)")
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("➕ إنشاء روتين يومي مخصّص", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = newTitle, onValueChange = { newTitle = it }, label = { Text("اسم الروتين") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = incClip, onCheckedChange = { incClip = it })
                    Text("مسح الحافظة للخصوصية", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = incRam, onCheckedChange = { incRam = it })
                    Text("تشغيل تحرير الذاكرة (Shizuku)", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(value = newTts, onValueChange = { newTts = it }, label = { Text("جملة التنبيه الصوتي") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val r = MacroRoutinesEngine.buildCustomRoutine(
                            id = "custom_${System.currentTimeMillis()}",
                            title = newTitle,
                            includeRamBoost = incRam,
                            includeClearClip = incClip,
                            targetToolId = incTool,
                            ttsNote = newTts
                        )
                        persistCustom(listOf(r) + customRoutines)
                        newTitle = ""
                    }
                ) { Text("💾 حفظ الروتين الجديد") }
            }
        }
    }
}
