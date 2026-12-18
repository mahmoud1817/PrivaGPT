package com.privagpt.mobile.features.docdiff

import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import com.privagpt.mobile.ui.theme.PrivaIcons
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCrimson
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

@Composable
fun DocDiffCleanerScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) } // 0=Diff, 1=Text Cleaner

    var oldText by remember { mutableStateOf("السطر الأول ثابت\nالسعر القديم: 450 جنيه\nملاحظة مؤقتة") }
    var newText by remember { mutableStateOf("السطر الأول ثابت\nالسعر المحدث: 520 جنيه\nإضافة بند ضمان سنة") }

    var dirtyText by remember { mutableStateOf("بِسْمِ اللَّهِ — رقم ١٢٣٤\n\ncontact@privagpt.app\ncontact@privagpt.app\nhttps://privagpt.app") }
    var stripTashkeel by remember { mutableStateOf(true) }
    var asciiDigits by remember { mutableStateOf(true) }
    var collapseBlank by remember { mutableStateOf(true) }
    var dedupeLines by remember { mutableStateOf(true) }
    var sortLines by remember { mutableStateOf(false) }

    val diff = remember(oldText, newText) { DocDiffCleanerEngine.computeLineDiff(oldText, newText) }
    val cleaned = remember(dirtyText, stripTashkeel, asciiDigits, collapseBlank, dedupeLines, sortLines) {
        DocDiffCleanerEngine.cleanText(dirtyText, stripTashkeel, asciiDigits, collapseBlank, dedupeLines, sortLines)
    }
    val entities = remember(dirtyText) { DocDiffCleanerEngine.analyzeEntities(dirtyText) }

    val cyan = themeCyan()
    val emerald = themeEmerald()
    val crimson = themeCrimson()

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("🔀 مقارنة وتنظيف النصوص", "🔀 Diff & Text Cleaner"),
            badgeColor = cyan,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text(tr("مقارنة نصين (Diff)", "Compare texts (Diff)")) })
                FilterChip(selected = tab == 1, onClick = { tab = 1 }, leadingIcon = { Icon(PrivaIcons.Filter, contentDescription = null, modifier = Modifier.size(18.dp)) }, label = { Text(tr("تنظيف واستخراج", "Clean & extract")) })
            }

            if (tab == 0) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = oldText,
                            onValueChange = { oldText = it },
                            label = { Text(tr("النص الأصلي", "Original text")) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = newText,
                            onValueChange = { newText = it },
                            label = { Text(tr("النص المعدّل", "Modified text")) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DiffStatChip(
                                label = tr("إضافات", "Added"),
                                countText = "+${diff.addedCount}",
                                color = emerald
                            )
                            DiffStatChip(
                                label = tr("محذوفات", "Removed"),
                                countText = "-${diff.removedCount}",
                                color = crimson
                            )
                            DiffStatChip(
                                label = tr("متطابق", "Same"),
                                countText = "${diff.equalCount}",
                                color = cyan
                            )
                        }
                        diff.lines.forEach { ln ->
                            val bg = when (ln.op) {
                                DiffOp.ADDED -> emerald.copy(alpha = 0.18f)
                                DiffOp.REMOVED -> crimson.copy(alpha = 0.18f)
                                DiffOp.EQUAL -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            }
                            val opColor = when (ln.op) {
                                DiffOp.ADDED -> emerald
                                DiffOp.REMOVED -> crimson
                                DiffOp.EQUAL -> cyan
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(bg, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = ln.op.prefix,
                                        modifier = Modifier.width(16.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = opColor
                                    )
                                }
                                Text(
                                    text = ln.text,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            } else {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = dirtyText,
                            onValueChange = { dirtyText = it },
                            label = { Text(tr("النص المراد تنظيفه", "Text to clean")) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            minLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            tr(
                                "كلمات: ${entities.wordCount} • أسطر: ${entities.lineCount} • إيميلات: ${entities.emails.size} • روابط: ${entities.urls.size}",
                                "Words: ${entities.wordCount} • Lines: ${entities.lineCount} • Emails: ${entities.emails.size} • URLs: ${entities.urls.size}"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = cyan
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(stripTashkeel, { stripTashkeel = it }); Text(tr("إزالة التشكيل والمد (ـ)", "Strip Arabic diacritics & tatweel")) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(asciiDigits, { asciiDigits = it }); Text(tr("تحويل الأرقام العربية ٠-٩ إلى 0-9", "Convert Arabic numerals ٠-٩ to 0-9")) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(collapseBlank, { collapseBlank = it }); Text(tr("حذف الأسطر الفارغة الزائدة", "Collapse extra blank lines")) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(dedupeLines, { dedupeLines = it }); Text(tr("حذف الأسطر المكررة", "Remove duplicate lines")) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(sortLines, { sortLines = it }); Text(tr("ترتيب الأسطر أبجدياً", "Sort lines alphabetically")) }

                        Surface(shape = RoundedCornerShape(12.dp), color = emerald.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                            Text(cleaned, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content))
                        }
                        Button(modifier = Modifier.fillMaxWidth(), onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Cleaned", cleaned))
                            Toast.makeText(
                                ctx,
                                if (AppLocale.isArabic()) "تم نسخ النص المنظف ✓" else "Cleaned text copied ✓",
                                Toast.LENGTH_SHORT
                            ).show()
                        }) { Text(tr("📋 نسخ الناتج المنظف", "📋 Copy Cleaned Output")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffStatChip(
    label: String,
    countText: String,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = color)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    countText,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = color
                )
            }
        }
    }
}
