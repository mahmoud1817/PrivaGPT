package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.tr

@Composable
internal fun PrivaOverviewScreen(onChat: () -> Unit, onAssistant: () -> Unit, onFiles: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("PrivaGPT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(tr("الرئيسية", "Home"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(tr("ابدأ محادثة أو افتح الأداة المناسبة لما تعمل عليه.", "Start a conversation or find a tool for what you're working on."),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OverviewLink(PrivaIcons.Chat, tr("المحادثة", "Chat"),
            tr("اكتب سؤالًا أو أرفق ملفًا في محادثة.", "Ask a question or attach a file to a conversation."), onChat)
        OverviewLink(PrivaIcons.AutoAwesome, tr("المساعد والأدوات", "Assistant & tools"),
            tr("الترجمة والمكالمات والصوت والدراسة وغيرها.", "Translation, calls, audio, study and more."), onAssistant)
        OverviewLink(PrivaIcons.Layers, tr("ملفاتي", "My files"),
            tr("تصفّح المستندات وابحث في محتواها.", "Browse documents and search their contents."), onFiles)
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
