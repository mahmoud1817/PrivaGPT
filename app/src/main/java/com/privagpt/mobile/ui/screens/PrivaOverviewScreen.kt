package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

@Composable
internal fun PrivaOverviewScreen(onChat: () -> Unit, onAssistant: () -> Unit, onFiles: () -> Unit) {
    val emerald = themeEmerald()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = emerald.copy(alpha = 0.14f),
            contentColor = emerald
        ) {
            Text(
                text = tr(
                    "Developer Preview — Privacy-First AI Assistant Hub",
                    "Developer Preview — Privacy-First AI Assistant Hub"
                ),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        Text("PrivaGPT", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            tr(
                "مساعد ذكاء اصطناعي بالخصوصية أولاً: محادثة محلية/سحابية، بحث دلالي في ملفاتك (RAG)، و8 وحدات نظام مدمجة.",
                "Privacy-first AI assistant hub: local & API chat, offline document RAG, and 8 core integrated modules."
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OverviewLink(
            PrivaIcons.Chat,
            tr("المحادثة الذكية", "AI Chat"),
            tr("اسأل النموذج المحلي أو Google AI Studio أو خادمك الخاص، مع إرفاق الملفات والصوت.", "Chat locally or via Google AI Studio / private LAN server, with files and voice."),
            onChat
        )
        OverviewLink(
            PrivaIcons.Layers,
            tr("ملفاتي والبحث الدلالي (RAG)", "My Files & Offline RAG"),
            tr("فهرسة محلية لملفاتك والبحث السريع مع استشهادات دقيقة دون مغادرة الجهاز.", "Index documents locally and query with grounded citations on device."),
            onFiles
        )
        OverviewLink(
            PrivaIcons.AutoAwesome,
            tr("وحدات المساعد (8 وحدات مدمجة)", "Assistant Hub (8 Core Modules)"),
            tr(
                "لوحة المفاتيح الذكية • دائرة البحث والبوابة الذكية • Whisper SRT • المكالمة الخاصة • الوكيل والتاسكر • خصوصية الصور • فاحص الصلاحيات • الويدجيتس.",
                "Priva Keyboard • Circle Search & Smart Portal • Whisper SRT • Private Call • Tasker & Agent • Privacy Photo Studio • Permission Inspector • Smart Widgets."
            ),
            onAssistant
        )
    }
}

@Composable
private fun OverviewLink(icon: ImageVector, title: String, detail: String, onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier.fillMaxWidth().themeCardBorder(MaterialTheme.shapes.medium),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
