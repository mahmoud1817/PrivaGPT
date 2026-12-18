package com.privagpt.mobile.features.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.features.magicportal.MagicPortalActivity
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

private const val CLIP_PREFS_NAME = "privagpt_clipboard_vault"
private const val CLIP_KEY_ITEMS = "items_json"

@Composable
fun ClipboardVaultScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(CLIP_PREFS_NAME, Context.MODE_PRIVATE) }
    val clipboardMgr = remember { ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager }

    var items by remember { mutableStateOf(ClipboardVaultEngine.decodeList(prefs.getString(CLIP_KEY_ITEMS, null))) }
    var query by remember { mutableStateOf("") }
    var selectedCat by remember { mutableStateOf(ClipboardCategory.ALL) }
    var manualDraft by remember { mutableStateOf("") }

    fun persist(next: List<ClipboardVaultItem>) {
        items = next
        prefs.edit().putString(CLIP_KEY_ITEMS, ClipboardVaultEngine.encodeList(next)).apply()
    }

    fun captureCurrentClipboard(showToast: Boolean) {
        val current = clipboardMgr?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
        if (current.isNotBlank()) {
            persist(ClipboardVaultEngine.addOrPromote(items, current, System.currentTimeMillis()))
            if (showToast) Toast.makeText(ctx, "تم التقاط الحافظة وحفظها ✓", Toast.LENGTH_SHORT).show()
        } else if (showToast) {
            Toast.makeText(ctx, "الحافظة فارغة حالياً", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        captureCurrentClipboard(showToast = false)
    }

    val filtered = remember(items, query, selectedCat) {
        ClipboardVaultEngine.filter(items, query, selectedCat)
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
            Button(onClick = { captureCurrentClipboard(showToast = true) }) {
                Text("📥 التقط الحافظة الآن")
            }
        }

        Text(
            text = "📋 حافظة النصوص الذكية والمثبتات (${items.size})",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("بحث في المحفوظات...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ClipboardCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCat == cat,
                    onClick = { selectedCat = cat },
                    label = { Text("${cat.emoji} ${cat.labelAr}", maxLines = 1) }
                )
            }
        }

        Card(shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = manualDraft,
                    onValueChange = { manualDraft = it },
                    label = { Text("أضف نص أو ملاحظة دائمة للخزنة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = manualDraft.isNotBlank(),
                        onClick = {
                            persist(ClipboardVaultEngine.addOrPromote(items, manualDraft, System.currentTimeMillis()))
                            manualDraft = ""
                        }
                    ) { Text("➕ حفظ عنصر") }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            persist(ClipboardVaultEngine.clearUnpinned(items))
                            Toast.makeText(ctx, "تم مسح غير المثبتين", Toast.LENGTH_SHORT).show()
                        }
                    ) { Text("مسح غير المثبت") }
                }
            }
        }

        if (filtered.isEmpty()) {
            Card(shape = RoundedCornerShape(14.dp)) {
                Text(
                    "لا توجد عناصر مطابقة. انسخ أي نص من أي تطبيق وسيتم تصنيفه تلقائياً هنا.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                )
            }
        }

        filtered.forEach { item ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (item.pinned) PrivaEmerald.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = RoundedCornerShape(999.dp), color = PrivaCyan.copy(alpha = 0.15f)) {
                            Text(
                                "${item.category.emoji} ${item.category.labelAr}",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = PrivaCyan
                            )
                        }
                        if (item.pinned) {
                            Text("📌 مثبّت", style = MaterialTheme.typography.labelSmall, color = PrivaEmerald, fontWeight = FontWeight.Bold)
                        }
                    }

                    Text(
                        text = item.text,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            onClick = {
                                clipboardMgr?.setPrimaryClip(ClipData.newPlainText("ClipVault", item.text))
                                persist(ClipboardVaultEngine.addOrPromote(items, item.text, System.currentTimeMillis()))
                                Toast.makeText(ctx, "تم النسخ ✓", Toast.LENGTH_SHORT).show()
                            }
                        ) { Text("📋 نسخ", maxLines = 1) }

                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            onClick = {
                                persist(ClipboardVaultEngine.togglePin(items, item.id))
                            }
                        ) { Text(if (item.pinned) "إلغاء تثبيت" else "📌 تثبيت", maxLines = 1) }

                        OutlinedButton(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            onClick = {
                                ctx.startActivity(
                                    Intent(ctx, MagicPortalActivity::class.java).apply {
                                        putExtra(MagicPortalActivity.EXTRA_INITIAL_TEXT, item.text)
                                    }
                                )
                            }
                        ) { Text("⚡", maxLines = 1) }
                    }
                }
            }
        }
    }
}
