package com.privagpt.mobile.features.magicportal

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.writing.ProcessTextActivity
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCrimson
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MagicPortalScreen(
    initialText: String = "",
    backLabel: String = "",
    onBack: (() -> Unit)? = null,
    onOpenSmartNotes: ((String) -> Unit)? = null,
    onOpenFilesTab: (() -> Unit)? = null,
    compact: Boolean = false,
    initialMessage: Boolean = false
) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()
    val a11yReady by PrivaAccessibilityService.isConnected.collectAsState()
    var overlayReady by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var autoRailEnabled by remember { mutableStateOf(FloatingSmartPortalRail.isEnabled(ctx)) }
    var copyTriggerEnabled by remember { mutableStateOf(FloatingSmartPortalRail.isCopyTriggerEnabled(ctx)) }
    LifecycleResumeEffect(ctx) {
        overlayReady = Settings.canDrawOverlays(ctx)
        autoRailEnabled = FloatingSmartPortalRail.isEnabled(ctx)
        copyTriggerEnabled = FloatingSmartPortalRail.isCopyTriggerEnabled(ctx)
        onPauseOrDispose { }
    }

    val emerald = themeEmerald()
    val cyan = themeCyan()
    val amber = themeAmber()
    val crimson = themeCrimson()

    var inputText by remember(initialText) { mutableStateOf(SmartPortalEntry.limit(initialText)) }
    var clipboardSensitive by remember(initialText) { mutableStateOf(false) }
    var editMode by remember(initialText) { mutableStateOf(!compact || initialText.isBlank()) }
    var feedbackBanner by remember(initialText) { mutableStateOf<String?>(null) }
    var saving by remember(initialText) { mutableStateOf(false) }
    var savedOnce by remember(initialText) { mutableStateOf(false) }

    val analysis = remember(inputText, clipboardSensitive) {
        MagicPortalEngine.analyze(inputText, isClipboardFlaggedSensitive = clipboardSensitive)
    }
    val actions = analysis.actions.filter { it.kind != MagicActionKind.SMART_NOTES || onOpenSmartNotes != null }

    val noApp = tr("لا يوجد تطبيق مناسب لهذا الإجراء.", "No compatible app for this action.")
    val saved = tr("حُفظ النص في ملفاتي ✓", "Saved to My Files ✓")
    val saveFailed = tr("تعذّر حفظ النص.", "Couldn't save the text.")
    val savedTitle = tr("نص من البوابة الذكية", "Smart Portal clip")
    val externalBlocked = tr("وضع «محلي فقط» يمنع إرسال النص إلى التطبيقات الخارجية.", "Local-only mode blocks sharing text with external apps.")
    val clipboardEmpty = tr("لا يوجد نص في الحافظة.", "No text on the clipboard.")

    fun launchIntent(intent: Intent) {
        if (runCatching { ctx.startActivity(intent) }.isFailure) feedbackBanner = noApp
    }

    fun executeAction(action: MagicAction) {
        feedbackBanner = null
        when (action.kind) {
            MagicActionKind.WHATSAPP_DIRECT, MagicActionKind.OPEN_URL, MagicActionKind.OPEN_MAPS,
            MagicActionKind.WEB_SEARCH, MagicActionKind.DIAL_PHONE, MagicActionKind.SEND_EMAIL -> {
                if (PrivacyFirewall.deny("smart_portal_external")) {
                    feedbackBanner = externalBlocked
                    return
                }
                val systemAction = when (action.kind) {
                    MagicActionKind.DIAL_PHONE -> Intent.ACTION_DIAL
                    MagicActionKind.SEND_EMAIL -> Intent.ACTION_SENDTO
                    else -> Intent.ACTION_VIEW
                }
                launchIntent(Intent(systemAction, Uri.parse(action.payload)))
            }
            MagicActionKind.SAVE_TO_FILES -> {
                if (saving || savedOnce) return
                saving = true
                scope.launch {
                    try {
                        container.ragStore.indexDocument(savedTitle, "magicportal://${UUID.randomUUID()}", action.payload)
                        savedOnce = true
                        feedbackBanner = saved
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        feedbackBanner = saveFailed
                    } finally {
                        saving = false
                    }
                }
            }
            MagicActionKind.OPEN_ENCRYPTED_VAULT -> {
                runCatching { SuperToolActivity.launch(ctx, SuperToolId.ENCRYPTED_VAULT) }
                    .onFailure { feedbackBanner = noApp }
            }
            MagicActionKind.AI_WRITING -> launchIntent(
                Intent(ctx, ProcessTextActivity::class.java).apply {
                    this.action = Intent.ACTION_PROCESS_TEXT
                    type = "text/plain"
                    putExtra(Intent.EXTRA_PROCESS_TEXT, action.payload)
                    putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                }
            )
            MagicActionKind.SMART_NOTES -> onOpenSmartNotes?.invoke(action.payload)
        }
    }

    Column(
        modifier = (if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!compact && onBack != null) {
            ToolBackButton(onBack = onBack, label = backLabel.ifBlank { tr("رجوع", "Back") })
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("⚡ البوابة الذكية", "⚡ Smart Portal"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = tr(
                        "توجّه فوري للنصوص والأرقام والعناوين المحددة كما في Magic Portal",
                        "Instant context capsules for selected numbers, links, addresses & text"
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (compact && onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.Close, contentDescription = tr("إغلاق البوابة الذكية", "Close Smart Portal"))
                }
            }
        }

        if (!compact) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = emerald.copy(alpha = 0.12f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                border = BorderStroke(1.dp, emerald.copy(alpha = 0.45f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("الشريط العائم الفوري فوق التطبيقات والمتصفحات", "Instant Floating Tooltip over Apps & Browsers"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = emerald
                            )
                            Text(
                                tr(
                                    "يظهر مباشرةً بأزرار (ترجمة • إعادة صياغة • تلخيص • اسأل AI) دون الدخول لقائمة ⋮ More. محظور تلقائياً عن البنوك وحقول كلمات المرور.",
                                    "Shows one-tap pills (Translate • Rewrite • Summarize • Ask AI) bypassing ⋮ More. Blocked automatically on banking apps & password fields."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoRailEnabled,
                            onCheckedChange = {
                                autoRailEnabled = it
                                FloatingSmartPortalRail.setEnabled(ctx, it)
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("مشغّل فوري عند النسخ (Copy) في المتصفحات", "Instant Copy Trigger in Browsers"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                tr(
                                    "يُظهر الشريط العائم فوراً عند نسخ نص في Chrome أو Firefox أو WebView.",
                                    "Shows the floating tooltip immediately after tapping Copy in Chrome, Firefox, or WebViews."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = copyTriggerEnabled,
                            enabled = autoRailEnabled,
                            onCheckedChange = {
                                copyTriggerEnabled = it
                                FloatingSmartPortalRail.setCopyTriggerEnabled(ctx, it)
                            }
                        )
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = (if (a11yReady) emerald else amber).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (a11yReady) tr("✓ إمكانية الوصول: مفعّلة", "✓ Accessibility: Active")
                                else tr("⚠ إمكانية الوصول: غير مفعّلة", "⚠ Accessibility: Off"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (a11yReady) emerald else amber,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = (if (overlayReady) emerald else amber).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (overlayReady) tr("✓ الظهور فوق التطبيقات: مفعّل", "✓ Overlay: Granted")
                                else tr("⚠ الظهور فوق التطبيقات: غير مفعّل", "⚠ Overlay: Not granted"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (overlayReady) emerald else amber,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (!a11yReady) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("تفعيل خدمة إمكانية الوصول لتشغيل الشريط العائم", "Enable Accessibility for Floating Tooltip"))
                        }
                    }
                    if (!overlayReady) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("منح إذن الظهور فوق التطبيقات (Overlay)", "Grant Display Over Other Apps"))
                        }
                    }
                }
            }
        }

        if (initialMessage && inputText.isBlank()) {
            Text(
                tr("لم يرسل التطبيق نصًا يمكن عرضه.", "The source app did not provide any text."),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (inputText.isNotBlank()) {
            val detectedBadge = when {
                analysis.isSensitive -> tr("🛡️ بيانات حساسة محمية", "🛡️ Protected Sensitive Data") to crimson
                actions.any { it.kind == MagicActionKind.WHATSAPP_DIRECT } -> tr("📞 رقم هاتف مكتشف", "📞 Phone Number Detected") to emerald
                actions.any { it.kind == MagicActionKind.OPEN_MAPS } -> tr("📍 موقع أو عنوان مكتشف", "📍 Address / Location Detected") to amber
                actions.any { it.kind == MagicActionKind.OPEN_URL } -> tr("🔗 رابط ويب مكتشف", "🔗 Web Link Detected") to cyan
                else -> tr("✨ نص جاهز للإجراءات السريعة", "✨ Text Ready for Quick Actions") to cyan
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = detectedBadge.second.copy(alpha = 0.16f),
                contentColor = detectedBadge.second
            ) {
                Text(
                    text = detectedBadge.first,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (analysis.isSensitive) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = crimson.copy(alpha = 0.14f),
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Text(
                    tr(
                        "يحتوي النص على بيانات حساسة (مفتاح سري / بطاقة / رمز تحقق). أُخفِيت المعاينة ومُنعت المشاركة الخارجية لحمايتك.",
                        "Sensitive data detected. Preview is hidden and external sharing is blocked."
                    ),
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = crimson
                )
            }
        } else if (editMode) {
            OutlinedTextField(
                modifier = Modifier.fillMaxWidth(),
                value = inputText,
                onValueChange = {
                    inputText = SmartPortalEntry.limit(it)
                    savedOnce = false
                },
                label = { Text(tr("الصق أو اكتب نصًا، رقمًا، رابطًا، أو عنوانًا", "Paste or type text, phone, link, or address")) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                minLines = if (compact) 2 else 3,
                maxLines = if (compact) 4 else 6,
                shape = RoundedCornerShape(16.dp)
            )
        } else if (inputText.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Text(
                    inputText,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                )
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalButton(enabled = !saving, onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = cm.primaryClip
                val pasted = SmartPortalEntry.limit(clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text)
                if (pasted.isBlank()) {
                    feedbackBanner = clipboardEmpty
                } else {
                    clipboardSensitive = PrivacyRedactor.isClipboardMarkedSensitive(clip)
                    inputText = pasted
                    savedOnce = false
                    feedbackBanner = null
                }
            }) { Text(tr("📋 لصق من الحافظة", "📋 Paste clipboard")) }

            if (compact && inputText.isNotBlank() && !analysis.isSensitive && !editMode) {
                TextButton(onClick = { editMode = true }) { Text(tr("✏️ تعديل النص", "✏️ Edit text")) }
            }
            if (inputText.isNotEmpty()) {
                TextButton(enabled = !saving, onClick = {
                    inputText = ""
                    clipboardSensitive = false
                    feedbackBanner = null
                    savedOnce = false
                }) { Text(tr("مسح", "Clear")) }
            }
        }

        feedbackBanner?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = emerald, fontWeight = FontWeight.SemiBold)
        }
        if (savedOnce && onOpenFilesTab != null) {
            FilledTonalButton(onClick = onOpenFilesTab) { Text(tr("📁 فتح ملفاتي", "📁 Open My Files")) }
        }

        if (actions.isNotEmpty()) {
            Text(
                tr("كبسولات التوجيه السريع", "Quick Portal Capsules"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            actions.chunked(2).forEach { rowActions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowActions.forEach { action ->
                        val enabled = !saving && !(savedOnce && action.kind == MagicActionKind.SAVE_TO_FILES)
                        val (iconEmoji, label) = actionEmojiAndLabel(action.kind)
                        val accent = when (action.kind) {
                            MagicActionKind.WHATSAPP_DIRECT, MagicActionKind.DIAL_PHONE -> emerald
                            MagicActionKind.OPEN_MAPS -> amber
                            MagicActionKind.OPEN_ENCRYPTED_VAULT -> crimson
                            else -> cyan
                        }
                        Surface(
                            onClick = { if (enabled) executeAction(action) },
                            enabled = enabled,
                            shape = RoundedCornerShape(18.dp),
                            color = accent.copy(alpha = 0.13f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(iconEmoji, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val detail = when (action.kind) {
                                    MagicActionKind.OPEN_URL, MagicActionKind.OPEN_MAPS, MagicActionKind.WEB_SEARCH -> action.subtitle
                                    MagicActionKind.WHATSAPP_DIRECT -> "+" + action.payload.substringAfterLast('/')
                                    MagicActionKind.DIAL_PHONE, MagicActionKind.SEND_EMAIL -> action.payload.substringAfter(':')
                                    else -> null
                                }
                                if (!detail.isNullOrBlank()) {
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (rowActions.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun actionEmojiAndLabel(kind: MagicActionKind): Pair<String, String> = when (kind) {
    MagicActionKind.WHATSAPP_DIRECT -> "💬" to tr("محادثة واتساب", "WhatsApp Chat")
    MagicActionKind.DIAL_PHONE -> "📞" to tr("اتصال هاتفي", "Call Number")
    MagicActionKind.SEND_EMAIL -> "✉️" to tr("إرسال بريد", "Send Email")
    MagicActionKind.OPEN_URL -> "🔗" to tr("فتح الرابط", "Open Link")
    MagicActionKind.OPEN_MAPS -> "🗺️" to tr("فتح في الخرائط", "Open in Maps")
    MagicActionKind.SAVE_TO_FILES -> "📁" to tr("حفظ في ملفاتي", "Save to Files")
    MagicActionKind.OPEN_ENCRYPTED_VAULT -> "🔐" to tr("الخزنة المشفّرة", "Encrypted Vault")
    MagicActionKind.AI_WRITING -> "✏️" to tr("ترجمة وصياغة AI", "AI Translate & Write")
    MagicActionKind.SMART_NOTES -> "📝" to tr("الملاحظات الذكية", "Smart Notes")
    MagicActionKind.WEB_SEARCH -> "🔍" to tr("بحث على الويب", "Web Search")
}
