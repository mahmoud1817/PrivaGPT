package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.data.db.RagDocumentEntity
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileLibrarySheet(
    documents: List<RagDocumentEntity>,
    selected: Set<Long>?,
    onToggle: (Long) -> Unit,
    onAll: () -> Unit,
    onPreview: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val visible = remember(documents, query) {
        documents.filter { it.title.contains(query.trim(), ignoreCase = true) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("مصادر الإجابة", "Answer sources"), style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(tr("بحث باسم الملف", "Search by filename")) })
            FilterChip(selected = selected == null, onClick = onAll,
                label = { Text(tr("كل الملفات (${documents.size})", "All files (${documents.size})")) })
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                if (visible.isEmpty()) item {
                    Text(tr("لا يوجد ملف بهذا الاسم", "No matching files"), Modifier.padding(vertical = 16.dp))
                }
                items(visible, key = { it.id }) { doc ->
                    val checked = selected?.contains(doc.id) == true
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).heightIn(min = 56.dp)
                            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle(doc.id) }),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Checkbox(checked, onCheckedChange = null)
                            Text(doc.title, style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { onPreview(doc.id) }) {
                            Icon(PrivaIcons.Visibility, tr("معاينة ${doc.title}", "Preview ${doc.title}"))
                        }
                        IconButton(onClick = { onDelete(doc.id) }) {
                            Icon(Icons.Default.Delete, tr("حذف ${doc.title}", "Remove ${doc.title}"))
                        }
                    }
                    HorizontalDivider()
                }
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Text(tr("تم", "Done"))
            }
        }
    }
}
