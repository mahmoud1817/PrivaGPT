package com.privagpt.mobile.features.memory

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** No agent/provider integration. Facts are written only by an explicit user save here. */
@Composable
fun PersonalMemoryVaultScreen(dao: PersonalMemoryDao, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(ChatMemoryPolicy.PREFS_NAME, Context.MODE_PRIVATE) }
    var enabled by remember(prefs) { mutableStateOf(prefs.getBoolean(ChatMemoryPolicy.ENABLED_KEY, false)) }
    var error by remember { mutableStateOf<MemorySaveResult?>(null) }
    var storageFailure by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(onClick = onBack) { Text(tr("رجوع", "Back")) }
            Text(tr("خزنة الذاكرة الشخصية", "Personal memory vault"), style = MaterialTheme.typography.headlineSmall)
            Text(tr(
                "احفظ ملاحظات قصيرة باختيارك على هذا الجهاز فقط. لا تُضاف للمحادثة تلقائيًا ولا تُرسل للسحابة. يمكنك استخدامها في المحادثة المحلية فقط إذا فعّلت ذلك.",
                "Save short notes by choice on this device only. The app never learns them automatically or sends them to the cloud. You can opt in to use them in local chat."
            ))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("تفعيل الخزنة", "Enable vault"), modifier = Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = {
                    enabled = it
                    prefs.edit().putBoolean(ChatMemoryPolicy.ENABLED_KEY, it).apply()
                    error = null
                    storageFailure = false
                })
            }
            if (!enabled) Text(tr("الإيقاف يخفي الملاحظات ولا يمسحها.", "Turning the vault off hides notes without deleting them."))
        }
        if (storageFailure) item { Text(tr("لم يكتمل الحفظ أو الحذف.", "Unable to save or delete the note."), color = MaterialTheme.colorScheme.error) }
        if (error != null) item {
            Text(
                when (error) {
                    MemorySaveResult.FULL -> tr("الخزنة ممتلئة. احذف ملاحظة قبل الإضافة.", "The vault is full. Delete a note before adding another.")
                    MemorySaveResult.MISSING -> tr("الملاحظة لم تعد موجودة.", "This note no longer exists.")
                    else -> tr("اكتب ملاحظة قصيرة أولًا.", "Enter a short note first.")
                },
                color = MaterialTheme.colorScheme.error
            )
        }
        if (enabled) item(key = "personal-memory-editor") {
            PersonalMemoryEditor(
                dao = dao,
                onResult = { error = it.takeUnless { result -> result == MemorySaveResult.SAVED }; storageFailure = false },
                onFailure = { error = null; storageFailure = true },
                onDelete = { id ->
                    scope.launch {
                        try {
                            error = if (dao.deleteFact(id) == 1) null else MemorySaveResult.MISSING
                            storageFailure = false
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            storageFailure = true
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun PersonalMemoryEditor(
    dao: PersonalMemoryDao,
    onResult: (MemorySaveResult) -> Unit,
    onFailure: () -> Unit,
    onDelete: (Long) -> Unit,
) {
    val flow = remember(dao) { dao.observeFacts() }
    val facts by flow.collectAsState(initial = emptyList())
    var draft by remember { mutableStateOf("") }  // Never placed in SavedState or routed to a model.
    var editingId by remember { mutableStateOf<Long?>(null) }
    var confirmingDeleteId by remember { mutableStateOf<Long?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = draft,
            onValueChange = { if (it.length <= PersonalMemoryPolicy.MAX_FACT_LENGTH) draft = it },
            label = { Text(tr("الملاحظة", "Note")) },
            supportingText = { Text("${draft.length}/${PersonalMemoryPolicy.MAX_FACT_LENGTH}") },
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = !saving && draft.isNotBlank(), onClick = {
                saving = true
                scope.launch {
                    try {
                        val result = dao.saveFact(editingId, draft)
                        onResult(result)
                        if (result == MemorySaveResult.SAVED) {
                            draft = ""
                            editingId = null
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        onFailure()
                    } finally {
                        saving = false
                    }
                }
            }) { Text(tr("احفظ على الجهاز", "Save on this device")) }
            if (editingId != null) TextButton(enabled = !saving, onClick = { editingId = null; draft = "" }) {
                Text(tr("إلغاء التعديل", "Cancel edit"))
            }
        }
        Text("${facts.size}/${PersonalMemoryPolicy.MAX_FACTS}", style = MaterialTheme.typography.labelMedium)
        facts.forEach { fact ->
            androidx.compose.runtime.key(fact.id) {
                Text(fact.text)
                Row {
                    TextButton(enabled = !saving, onClick = { draft = fact.text; editingId = fact.id }) { Text(tr("تعديل", "Edit")) }
                    TextButton(enabled = !saving, onClick = { confirmingDeleteId = fact.id }) { Text(tr("حذف", "Delete")) }
                }
            }
        }
    }
    confirmingDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmingDeleteId = null },
            title = { Text(tr("تحذف الملاحظة؟", "Delete this note?")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDeleteId = null
                    if (editingId == id) { draft = ""; editingId = null }
                    onDelete(id)
                }) { Text(tr("حذف", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDeleteId = null }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }
}
