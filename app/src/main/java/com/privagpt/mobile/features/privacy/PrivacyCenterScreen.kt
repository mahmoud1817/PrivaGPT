package com.privagpt.mobile.features.privacy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.data.db.PrivaDatabase
import com.privagpt.mobile.features.memory.PersonalMemoryVaultScreen
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PrivacyCenterScreen(database: PrivaDatabase, onBack: () -> Unit) {
    val dao = database.privacyEventDao()
    val recent by dao.recent().collectAsState(initial = emptyList())
    val localOnly by PrivacyFirewall.enabled.collectAsState()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var memoryOpen by remember { mutableStateOf(false) }
    BackHandler { if (memoryOpen) memoryOpen = false else onBack() }
    if (memoryOpen) {
        PersonalMemoryVaultScreen(dao = database.personalMemoryDao(), onBack = { memoryOpen = false })
        return
    }
    LazyColumn(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(tr("مركز شفافية الخصوصية", "Privacy transparency"), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onBack) { Text(tr("رجوع", "Back")) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(tr("الوضع المحلي فقط", "Local-only mode"), Modifier.weight(1f))
                Switch(checked = localOnly, enabled = !saving, onCheckedChange = { enabled ->
                    saving = true
                    scope.launch {
                        error = !withContext(Dispatchers.IO) { PrivacyFirewall.setEnabled(enabled) }
                        saving = false
                    }
                })
            }
            if (error) Text(tr("تعذّر حفظ وضع الخصوصية.", "Could not save privacy mode."))
            Text(tr("يمنع اتصالات بريفا المعروفة وتمرير المسودات والروابط إلى أدوات خارجية. لا يوقف اتصال النظام ولا اتصال التطبيقات التي تفتحها بنفسك.",
                "Blocks PrivaGPT's supported network routes and external draft/link handoffs. It does not disconnect Android or apps you open on your own."),
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { memoryOpen = true }) { Text(tr("خزنة الذاكرة المحلية", "Local memory vault")) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(tr("آخر أحداث الخصوصية", "Recent privacy events"), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { scope.launch { dao.clear() } }) { Text(tr("مسح السجل", "Clear log")) }
            }
            Text(tr("السجل محلي. يسجّل نطاق محاولة الاتصال، بما في ذلك عمليات إعادة التوجيه عند التنزيل، دون المسار أو النص أو المفاتيح. لا تعني محاولة الاتصال نجاحه.",
                "The local log records the attempted origin, including download redirects, never URL paths, content or keys. An attempt does not mean delivery."),
                style = MaterialTheme.typography.bodySmall)
        }
        items(recent, key = { it.id }) { row ->
            val label = when(row.kind) {
                "blocked" -> tr("اتصال محظور", "Blocked transport")
                "local" -> tr("معالجة محلية", "Local processing")
                "guard" -> tr("حماية", "Privacy guard")
                else -> tr("محاولة اتصال", "Transport attempt")
            }
            Column(Modifier.fillMaxWidth()) {
                Text("$label · ${row.channel}", style = MaterialTheme.typography.labelLarge)
                val details = listOfNotNull(row.origin, row.contentType,
                    row.knownRequestBytes?.let { "$it B" },
                    row.count.takeIf { it > 1 }?.toString()).joinToString(" · ")
                if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall)
            }
        }
        item { if (recent.isEmpty()) Text(tr("لا توجد أحداث مسجلة.", "No recorded events.")) }
    }
}
