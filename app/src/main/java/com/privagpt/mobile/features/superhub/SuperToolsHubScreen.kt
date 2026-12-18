package com.privagpt.mobile.features.superhub

import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import com.privagpt.mobile.ui.theme.featureIcon
import android.content.Intent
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
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

@Composable
fun SuperToolsHubScreen(
    onBack: () -> Unit,
    onOpenTool: (SuperToolId) -> Unit
) {
    val ctx = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(SuperToolCategory.ALL) }
    val isAr = isArabicUi()
    val emerald = themeEmerald()
    val cyan = themeCyan()

    val filteredTools = remember(searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        SuperToolId.entries.filter { tool ->
            val catOk = selectedCategory == SuperToolCategory.ALL || tool.category == selectedCategory
            val qOk = q.isEmpty() ||
                tool.titleAr.lowercase().contains(q) ||
                tool.titleEn.lowercase().contains(q) ||
                tool.id.lowercase().contains(q)
            catOk && qOk
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("🚀 كل الأدوات (${SuperToolId.entries.size})", "🚀 All Tools (${SuperToolId.entries.size})"),
            badge = tr("دون اتصال", "Offline"),
            badgeColor = emerald,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = cyan.copy(alpha = 0.12f)),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr(
                            "🤖 المساعد العائم الشامل (بديل Gemini / Google)",
                            "🤖 Floating Assistant Overlay (System Assistant)"
                        ),
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tr(
                            "يمكنك استدعاء المساعد بزر التشغيل أو الذكاء الاصطناعي، أو بالضغط مرتين على زر رفع الصوت، أو من بلاطة الإعدادات السريعة.",
                            "Invoke anytime via power/assistant button, double-press volume up, or the Quick Settings tile."
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                ctx.startActivity(
                                    Intent(ctx, AssistantPopupActivity::class.java).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    }
                                )
                            }
                        ) {
                            Text(tr("🚀 جرّب المساعد العائم", "🚀 Launch Overlay"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenTool(SuperToolId.ASSISTANT_SHORTCUTS) }
                        ) {
                            Text(tr("🎛️ ضبط الأزرار", "🎛️ Shortcuts"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text(tr("ابحث بين الأدوات (مثلاً: QR، مصاريف، PDF، حماية...)", "Search tools (e.g. QR, expenses, PDF, vault...)")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SuperToolCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label(isAr), maxLines = 1) }
                    )
                }
            }

            filteredTools.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { tool ->
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .themeCardBorder(RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp),
                            onClick = { onOpenTool(tool) }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(featureIcon(tool.id, tool.category), contentDescription = null, modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = emerald.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = if (isSuperToolImplemented(tool)) tr("جاهز", "Ready") else tr("قريباً", "Soon"),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSuperToolImplemented(tool)) emerald else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = if (isAr) tool.titleAr else tool.titleEn,
                                    style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isAr) tool.titleEn else tool.titleAr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    onClick = { onOpenTool(tool) }
                                ) {
                                    Text(tr("فتح", "Open"), maxLines = 1)
                                }
                            }
                        }
                    }
                    if (pair.size == 1) {
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
