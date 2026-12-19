package com.privagpt.mobile.features.magicportal

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import com.privagpt.mobile.features.writing.ProcessTextActivity
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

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
    var inputText by remember(initialText) { mutableStateOf(SmartPortalEntry.limit(initialText)) }
    var clipboardSensitive by remember(initialText) { mutableStateOf(false) }
    var editMode by remember(initialText) { mutableStateOf(!compact) }
    var feedbackBanner by remember(initialText) { mutableStateOf<String?>(null) }
    var saving by remember(initialText) { mutableStateOf(false) }
    var savedOnce by remember(initialText) { mutableStateOf(false) }
    val analysis = remember(inputText, clipboardSensitive) {
        MagicPortalEngine.analyze(inputText, isClipboardFlaggedSensitive = clipboardSensitive)
    }
    val actions = analysis.actions.filter { it.kind != MagicActionKind.SMART_NOTES || onOpenSmartNotes != null }
    val noApp = tr("لا يوجد تطبيق مناسب لهذا الإجراء.", "No compatible app for this action.")
    val saved = tr("حُفظ النص في ملفاتي.", "Saved to My Files.")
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
                        // Keep the selected text out of titles, URIs and audit fields.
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
                // Detected secrets are never written into plaintext RAG chunks.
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
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!compact && onBack != null) {
            ToolBackButton(onBack = onBack, label = backLabel.ifBlank { tr("رجوع", "Back") })
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Smart Portal", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f))
            if (compact && onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.Close, contentDescription = tr("إغلاق البوابة الذكية", "Close Smart Portal"))
                }
            }
        }

        if (!compact || inputText.isBlank()) {
            Text(
                tr("حدّد نصًا في أي تطبيق يدعم قائمة التحديد ثم اختر «Smart Portal». أو شارك النص واختر «Smart Portal». تفتح نافذة صغيرة فوق التطبيق لتراجع النص وتختار الإجراء.",
                    "Select text in an app that supports the selection menu and choose Smart Portal, or share text to Smart Portal. A small panel opens over the app so you can review the text and choose an action."),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(tr("للصور ولقطات الشاشة: شارك الصورة إلى Smart Portal ثم افتحها في «استوديو الصور». ولتحديد جزء من الشاشة، استخدم «دائرة البحث». هذه النافذة لا تلتقط الشاشة تلقائيًا.",
                    "For photos or screenshots, share an image to Smart Portal and open it in Photo Studio. Use Circle to Search to select part of the screen. This panel never captures the screen automatically."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (initialMessage && inputText.isBlank()) {
            Text(tr("لم يرسل التطبيق نصًا يمكن عرضه.", "The source app did not provide any text."),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (analysis.isSensitive) {
            Text(tr("يحتوي النص على بيانات حساسة. أُخفِيت المعاينة ومُنعت الإجراءات الخارجية.",
                    "The text contains sensitive data. The preview is hidden and external actions are blocked."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } else if (editMode) {
            OutlinedTextField(
                modifier = Modifier.fillMaxWidth(),
                value = inputText,
                onValueChange = {
                    inputText = SmartPortalEntry.limit(it)
                    savedOnce = false
                },
                label = { Text(tr("نص للإجراءات السريعة", "Text for quick actions")) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                minLines = if (compact) 2 else 3, maxLines = if (compact) 4 else 7
            )
        } else if (inputText.isNotBlank()) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(inputText, modifier = Modifier.fillMaxWidth().padding(12.dp), maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(enabled = !saving, onClick = {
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
            }) { Text(tr("لصق نص", "Paste text")) }
            if (compact && inputText.isNotBlank() && !analysis.isSensitive && !editMode) {
                TextButton(onClick = { editMode = true }) { Text(tr("مراجعة النص", "Review text")) }
            }
            if (inputText.isNotEmpty()) {
                TextButton(enabled = !saving, onClick = {
                    inputText = ""
                    clipboardSensitive = false
                    feedbackBanner = null
                    savedOnce = false
                }) { Text(tr("مسح النص", "Clear text")) }
            }
        }
        feedbackBanner?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (savedOnce && onOpenFilesTab != null) {
            FilledTonalButton(onClick = onOpenFilesTab) { Text(tr("فتح ملفاتي", "Open My Files")) }
        }
        if (actions.isNotEmpty()) {
            Text(tr("اختر إجراءً", "Choose an action"), style = MaterialTheme.typography.titleSmall)
            actions.forEach { action ->
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving && !(savedOnce && action.kind == MagicActionKind.SAVE_TO_FILES),
                    onClick = { executeAction(action) }
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(actionLabel(action.kind))
                        val detail = when (action.kind) {
                            MagicActionKind.OPEN_URL, MagicActionKind.OPEN_MAPS, MagicActionKind.WEB_SEARCH -> action.subtitle
                            MagicActionKind.WHATSAPP_DIRECT -> action.payload.substringAfterLast('/')
                            MagicActionKind.DIAL_PHONE, MagicActionKind.SEND_EMAIL -> action.payload.substringAfter(':')
                            else -> null
                        }
                        detail?.let { detail ->
                            Text(detail, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun actionLabel(kind: MagicActionKind): String = when (kind) {
    MagicActionKind.WHATSAPP_DIRECT -> tr("فتح محادثة واتساب", "Open WhatsApp chat")
    MagicActionKind.DIAL_PHONE -> tr("فتح لوحة الاتصال", "Open dialer")
    MagicActionKind.SEND_EMAIL -> tr("إعداد مسودة بريد", "Draft email")
    MagicActionKind.OPEN_URL -> tr("فتح الرابط", "Open link")
    MagicActionKind.OPEN_MAPS -> tr("عرض العنوان على الخريطة", "Show in Maps")
    MagicActionKind.WEB_SEARCH -> tr("البحث على الويب", "Search the web")
    MagicActionKind.SAVE_TO_FILES -> tr("حفظ النص محليًا في ملفاتي", "Save text locally to My Files")
    MagicActionKind.OPEN_ENCRYPTED_VAULT -> tr("فتح خزنة الأسرار المشفّرة (AES-256)", "Open Encrypted Hardware Vault (AES-256)")
    MagicActionKind.AI_WRITING -> tr("فتح أدوات الكتابة", "Open writing tools")
    MagicActionKind.SMART_NOTES -> tr("تنظيم النص في الملاحظات", "Organize in Smart Notes")
}
