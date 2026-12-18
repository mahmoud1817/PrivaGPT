package com.privagpt.mobile.features.directchat

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.speech.InAppSpeechController
import com.privagpt.mobile.ai.speech.rememberInAppSpeechSession
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.PrivaIcons
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val KEY_RECENT = "recent_json"

@Composable
fun DirectChatScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val prefs = remember { ctx.getSharedPreferences(WhatsAppAutomationManager.PREFS_NAME, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val a11yConnected by PrivaAccessibilityService.isConnected.collectAsState()

    var activeTab by remember { mutableIntStateOf(0) } // 0=Voice/Contact, 1=Schedule/Automation, 2=Direct Phone/Telegram
    var countryDial by remember { mutableStateOf("20") }
    var hasContactsPerm by remember { mutableStateOf(WhatsAppAutomationManager.hasContactsPermission(ctx)) }

    // Tab 0 & 1 Shared Contact / Message State
    var naturalCommand by remember { mutableStateOf("") }
    var contactQuery by remember { mutableStateOf("") }
    var selectedContact by remember { mutableStateOf<ContactPhoneMatch?>(null) }
    var messageDraft by remember { mutableStateOf("السلام عليكم") }
    var autoClickSend by remember { mutableStateOf(true) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    // Tab 1 Scheduler State
    var delayMinutes by remember { mutableIntStateOf(15) }
    var repeatDaily by remember { mutableStateOf(false) }
    var scheduledList by remember { mutableStateOf(WhatsAppAutomationManager.loadScheduled(ctx)) }

    // Tab 2 Direct Number / Telegram State
    var phoneInput by remember { mutableStateOf("") }
    var tgUsername by remember { mutableStateOf("") }
    var recent by remember { mutableStateOf(DirectChatEngine.decodeRecent(prefs.getString(KEY_RECENT, null))) }

    val contactMatches = remember(contactQuery, hasContactsPerm, countryDial) {
        if (!hasContactsPerm) emptyList()
        else WhatsAppAutomationManager.searchContacts(ctx, contactQuery, countryDial, limit = 15)
    }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPerm = granted
        statusBanner = if (granted) "تم تفعيل الوصول لجهات الاتصال ✓" else "يرجى السماح بصلاحية جهات الاتصال للبحث بالاسم"
    }

    fun recordRecent(digits: String, label: String = "+$digits") {
        val next = DirectChatEngine.addRecent(recent, digits, label, System.currentTimeMillis())
        recent = next
        prefs.edit().putString(KEY_RECENT, DirectChatEngine.encodeRecent(next)).apply()
    }

    fun executeCommandOrSend(spokenOrTyped: String) {
        val clean = spokenOrTyped.trim()
        if (clean.isEmpty()) return
        val parsed = DirectChatEngine.parseNaturalCommand(clean)
        if (parsed != null) {
            contactQuery = parsed.recipientQuery
            messageDraft = parsed.messageBody
            val hit = WhatsAppAutomationManager.resolveBestContactOrPhone(ctx, parsed.recipientQuery, countryDial)
            selectedContact = hit

            if (parsed.delayMinutes != null && hit != null) {
                val triggerAt = System.currentTimeMillis() + parsed.delayMinutes * 60_000L
                val item = ScheduledWhatsAppMessage(
                    id = UUID.randomUUID().toString(),
                    recipientName = hit.displayName,
                    normalizedDigits = hit.normalizedDigits,
                    message = parsed.messageBody,
                    triggerAtEpochMs = triggerAt,
                    autoSend = autoClickSend,
                    repeatDaily = false
                )
                scheduledList = WhatsAppAutomationManager.scheduleMessage(ctx, item)
                delayMinutes = parsed.delayMinutes
                activeTab = 1
                statusBanner = "⏰ تم جدولة رسالة إلى ${hit.displayName} بعد ${parsed.delayMinutes} دقيقة"
                return
            }

            if (hit != null) {
                recordRecent(hit.normalizedDigits, hit.displayName)
                scope.launch {
                    val (_, msg) = WhatsAppAutomationManager.sendWhatsAppNow(
                        context = ctx,
                        normalizedDigits = hit.normalizedDigits,
                        recipientLabel = hit.displayName,
                        message = parsed.messageBody,
                        autoClickSend = autoClickSend
                    )
                    statusBanner = msg
                }
                return
            }

            // Fallback to OS Agent UI macro (e.g. searching chat inside WhatsApp by name)
            scope.launch {
                val res = container.orchestrator.executeValidatedToolCall(
                    call = com.privagpt.mobile.ai.common.ToolCallRequest(
                        tool = "whatsapp_message",
                        args = mapOf("target" to parsed.recipientQuery, "message" to parsed.messageBody)
                    ),
                    bypassConfirmation = true,
                    modeTag = "DIRECT_WA_VOICE"
                )
                statusBanner = res.output
            }
        } else {
            statusBanner = "تعذّر فهم الأمر. مثال: أرسل رسالة إلى محمود: وصلتُ."
        }
    }

    val voiceSession = rememberInAppSpeechSession(
        initialLang = container.keyStore.preferredSpeechLang,
        onLanguageChanged = { container.keyStore.preferredSpeechLang = it },
        onPartialTranscript = { naturalCommand = it },
        onFinalTranscript = { spoken ->
            naturalCommand = spoken
            executeCommandOrSend(spoken)
        }
    )

    val timeFmt = remember { SimpleDateFormat("hh:mm a • dd/MM", Locale.forLanguageTag("ar")) }

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("💬 أتمتة وأوامر واتساب", "💬 WhatsApp Automation"),
            badge = if (a11yConnected) tr("⚡ إرسال تلقائي جاهز", "⚡ Auto-send ready") else tr("واتساب + جدولة", "WhatsApp + Schedule"),
            badgeColor = if (a11yConnected) themeEmerald() else PrivaAmber,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(tr("أتمتة وأوامر واتساب الذكية", "Smart WhatsApp Commands & Automation"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // 3 Tabs
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                0 to "🎙️ أمر باسم المستلم",
                1 to "⏰ جدولة وأتمتة (${scheduledList.count { it.status == "PENDING" }})",
                2 to "⚡ رقم مباشر / تيليجرام"
            ).forEach { (idx, label) ->
                FilterChip(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    label = { Text(label) }
                )
            }
        }

        if (!hasContactsPerm && activeTab != 2) {
            Surface(shape = RoundedCornerShape(12.dp), color = PrivaAmber.copy(alpha = 0.14f)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "امنح إذن جهات الاتصال ليتمكن المساعد من العثور على رقم المستلم باسمه.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS) }) {
                        Text("سماح")
                    }
                }
            }
        }

        statusBanner?.let { st ->
            Surface(shape = RoundedCornerShape(10.dp), color = PrivaCyan.copy(alpha = 0.14f)) {
                Text(
                    st,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = PrivaCyan,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (activeTab == 0) {
            // 1. Voice / Natural Arabic Command
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("🎙️ أمر صوتي أو نصي مباشر (يفهم الأسماء والوقت)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "مثال: «أرسل رسالة إلى محمود: أنا في الطريق»، أو «أرسل إلى أحمد بعد ١٥ دقيقة، وصلتُ».",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { voiceSession.onToggleMic() },
                            colors = if (voiceSession.isListening) {
                                ButtonDefaults.buttonColors(containerColor = PrivaCrimson)
                            } else {
                                ButtonDefaults.buttonColors()
                            }
                        ) {
                            Icon(
                                if (voiceSession.isListening) PrivaIcons.Stop else PrivaIcons.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (voiceSession.isListening) "إيقاف" else "تحدث الآن")
                        }
                        AssistChip(
                            onClick = { voiceSession.onToggleLang() },
                            label = { Text(InAppSpeechController.shortLangBadge(voiceSession.langTag)) }
                        )
                    }
                    if (voiceSession.isListening) {
                        LinearProgressIndicator(progress = { voiceSession.rmsLevel.coerceAtLeast(0.08f) }, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(
                        value = naturalCommand,
                        onValueChange = { naturalCommand = it },
                        label = { Text("اكتب الأمر أو أملِه، مثل: أرسل رسالة إلى محمود: وصلتُ.") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = naturalCommand.isNotBlank(),
                        onClick = { executeCommandOrSend(naturalCommand) }
                    ) { Text("🚀 فهم وتنفيذ الأمر الآن") }
                }
            }

            // 2. Manual Fuzzy Contact Picker + Direct Auto-Send
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("👤 أو اختر جهة اتصال من هاتفك", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = contactQuery,
                        onValueChange = {
                            contactQuery = it
                            selectedContact = null
                        },
                        label = { Text("ابحث بالاسم (عربي أو إنجليزي)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (contactMatches.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            contactMatches.take(8).forEach { m ->
                                FilterChip(
                                    selected = selectedContact?.normalizedDigits == m.normalizedDigits,
                                    onClick = {
                                        selectedContact = m
                                        contactQuery = m.displayName
                                    },
                                    label = { Text("${m.displayName} (${m.rawPhone})") }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = messageDraft,
                        onValueChange = { messageDraft = it },
                        label = { Text("نص الرسالة") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (a11yConnected) "ضغط زر الإرسال تلقائياً عبر Accessibility" else "إمكانية الوصول غير مفعّلة (ستُفتح المحادثة للمراجعة)",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = autoClickSend, onCheckedChange = { autoClickSend = it })
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = (selectedContact != null || DirectChatEngine.normalizePhone(contactQuery, countryDial).length >= 8),
                        onClick = {
                            val resolved = selectedContact ?: WhatsAppAutomationManager.resolveBestContactOrPhone(ctx, contactQuery, countryDial)
                            if (resolved == null) {
                                statusBanner = "لم يتم العثور على رقم لهذا الاسم"
                                return@Button
                            }
                            recordRecent(resolved.normalizedDigits, resolved.displayName)
                            scope.launch {
                                val (_, msg) = WhatsAppAutomationManager.sendWhatsAppNow(
                                    context = ctx,
                                    normalizedDigits = resolved.normalizedDigits,
                                    recipientLabel = resolved.displayName,
                                    message = messageDraft,
                                    autoClickSend = autoClickSend
                                )
                                statusBanner = msg
                            }
                        }
                    ) { Text("🟢 إرسال واتساب الآن") }
                }
            }
        } else if (activeTab == 1) {
            // Scheduler & Automation Tab
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("⏰ جدولة رسالة أو تذكير يومي متكرر", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = contactQuery,
                        onValueChange = {
                            contactQuery = it
                            selectedContact = null
                        },
                        label = { Text("اسم جهة الاتصال أو الرقم") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (contactMatches.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            contactMatches.take(6).forEach { m ->
                                FilterChip(
                                    selected = selectedContact?.normalizedDigits == m.normalizedDigits,
                                    onClick = {
                                        selectedContact = m
                                        contactQuery = m.displayName
                                    },
                                    label = { Text(m.displayName) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = messageDraft,
                        onValueChange = { messageDraft = it },
                        label = { Text("الرسالة المجدولة") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(1 to "1 د (تجربة)", 5 to "5 د", 15 to "15 د", 30 to "30 د", 60 to "ساعة", 180 to "3 ساعات").forEach { (mins, lbl) ->
                            FilterChip(
                                selected = delayMinutes == mins,
                                onClick = { delayMinutes = mins },
                                label = { Text("بعد $lbl") }
                            )
                        }
                        FilterChip(
                            selected = delayMinutes == -900,
                            onClick = { delayMinutes = -900 },
                            label = { Text("غداً 9:00 ص") }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("تكرار يومي تلقائي في نفس الموعد 🔁", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = repeatDaily, onCheckedChange = { repeatDaily = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("إرسال آلي إذا كان الهاتف مفتوحاً", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = autoClickSend, onCheckedChange = { autoClickSend = it })
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = (selectedContact != null || DirectChatEngine.normalizePhone(contactQuery, countryDial).length >= 8) && messageDraft.isNotBlank(),
                        onClick = {
                            val target = selectedContact ?: WhatsAppAutomationManager.resolveBestContactOrPhone(ctx, contactQuery, countryDial)
                            if (target == null) {
                                statusBanner = "اختر جهة اتصال صالحة أو اكتب الرقم"
                                return@Button
                            }
                            val triggerMs = if (delayMinutes == -900) {
                                Calendar.getInstance().apply {
                                    add(Calendar.DAY_OF_YEAR, 1)
                                    set(Calendar.HOUR_OF_DAY, 9)
                                    set(Calendar.MINUTE, 0)
                                    set(Calendar.SECOND, 0)
                                }.timeInMillis
                            } else {
                                System.currentTimeMillis() + delayMinutes.coerceAtLeast(1) * 60_000L
                            }
                            val item = ScheduledWhatsAppMessage(
                                id = UUID.randomUUID().toString(),
                                recipientName = target.displayName,
                                normalizedDigits = target.normalizedDigits,
                                message = messageDraft.trim(),
                                triggerAtEpochMs = triggerMs,
                                autoSend = autoClickSend,
                                repeatDaily = repeatDaily
                            )
                            scheduledList = WhatsAppAutomationManager.scheduleMessage(ctx, item)
                            statusBanner = "✅ تم الجدولة لـ ${target.displayName} في ${timeFmt.format(Date(triggerMs))}"
                        }
                    ) { Text("⏰ حفظ وجدولة الرسالة") }
                }
            }

            if (scheduledList.isNotEmpty()) {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("📋 قائمة الرسائل المجدولة (${scheduledList.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        scheduledList.forEach { item ->
                            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "${item.recipientName} • ${if (item.repeatDaily) "🔁 يومياً" else item.status}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (item.status == "SENT") PrivaEmerald else PrivaCyan,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(item.message, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                        Text(
                                            "🕒 ${timeFmt.format(Date(item.triggerAtEpochMs))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row {
                                        OutlinedButton(
                                            modifier = Modifier.padding(end = 4.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            onClick = {
                                                scope.launch {
                                                    val (_, msg) = WhatsAppAutomationManager.sendWhatsAppNow(
                                                        context = ctx,
                                                        normalizedDigits = item.normalizedDigits,
                                                        recipientLabel = item.recipientName,
                                                        message = item.message,
                                                        autoClickSend = autoClickSend
                                                    )
                                                    scheduledList = DirectChatEngine.updateScheduleStatus(scheduledList, item.id, "SENT")
                                                    WhatsAppAutomationManager.saveScheduled(ctx, scheduledList)
                                                    statusBanner = msg
                                                }
                                            }
                                        ) { Text("أرسل", style = MaterialTheme.typography.labelSmall) }
                                        IconButton(
                                            modifier = Modifier.size(30.dp),
                                            onClick = {
                                                scheduledList = WhatsAppAutomationManager.cancelScheduled(ctx, item.id)
                                            }
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Tab 2: Quick Unsaved Number / Telegram / SMS
            val normalizedDigits = remember(phoneInput, countryDial) {
                DirectChatEngine.normalizePhone(phoneInput, countryDial)
            }
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DirectChatEngine.COUNTRY_CODES.forEach { (code, label) ->
                    FilterChip(selected = countryDial == code, onClick = { countryDial = code }, label = { Text(label) })
                }
            }
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it },
                        label = { Text("رقم هاتف غير محفوظ (مثلاً 01012345678)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (normalizedDigits.isNotBlank()) {
                        Text(
                            "الصيغة الدولية: +$normalizedDigits",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = PrivaCyan
                        )
                    }
                    OutlinedTextField(
                        value = messageDraft,
                        onValueChange = { messageDraft = it },
                        label = { Text("الرسالة (اختياري)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("السلام عليكم", "ممكن التفاصيل؟", "أنا وصلت عند العنوان").forEach { tpl ->
                            AssistChip(onClick = { messageDraft = tpl }, label = { Text(tpl) })
                        }
                        AssistChip(
                            onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                                if (clip.isNotBlank()) phoneInput = clip
                            },
                            label = { Text("📋 لصق") }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            enabled = normalizedDigits.length >= 8,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                            onClick = {
                                recordRecent(normalizedDigits)
                                scope.launch {
                                    val (_, msg) = WhatsAppAutomationManager.sendWhatsAppNow(
                                        ctx, normalizedDigits, "+$normalizedDigits", messageDraft, autoClickSend
                                    )
                                    statusBanner = msg
                                }
                            }
                        ) { Text("🟢 واتساب", maxLines = 1) }

                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            enabled = normalizedDigits.length >= 8,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                            onClick = {
                                recordRecent(normalizedDigits)
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(DirectChatEngine.buildTelegramPhoneUrl(normalizedDigits)))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        ) { Text("✈️ تيليجرام", maxLines = 1) }

                        OutlinedButton(
                            enabled = normalizedDigits.length >= 8,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            onClick = {
                                recordRecent(normalizedDigits)
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_SENDTO, Uri.parse(DirectChatEngine.buildSmsUri(normalizedDigits))).apply {
                                            putExtra("sms_body", messageDraft)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            }
                        ) { Text("💬 SMS", maxLines = 1) }
                    }
                }
            }

            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("✈️ فتح تيليجرام بالـ Username", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = tgUsername,
                            onValueChange = { tgUsername = it },
                            label = { Text("@username") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = tgUsername.trim().removePrefix("@").isNotBlank(),
                            onClick = {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(DirectChatEngine.buildTelegramUsernameUrl(tgUsername)))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        ) { Text("فتح") }
                    }
                }
            }

            if (recent.isNotEmpty()) {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("🕒 أرقام/أسماء حديثة (${recent.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            OutlinedButton(onClick = {
                                recent = emptyList()
                                prefs.edit().remove(KEY_RECENT).apply()
                            }) { Text("مسح") }
                        }
                        recent.forEach { rec ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth().clickable { phoneInput = rec.normalizedDigits }
                            ) {
                                Text(
                                    text = "${rec.label} (+${rec.normalizedDigits})",
                                    modifier = Modifier.padding(10.dp),
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
}
