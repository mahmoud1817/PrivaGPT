package com.privagpt.mobile.features.clipsanitizer

import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import com.privagpt.mobile.ui.theme.PrivaIcons
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

@Composable
fun ClipboardSanitizerScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var rawText by remember {
        mutableStateOf(
            "شاهد الفيديو: https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=tracking99&utm_source=ig_share\n" +
                "للتواصل: mahmoud@example.com أو 01012345678\n" +
                "API: sk-live-secret9876543210abcd"
        )
    }
    var stripTrackers by remember { mutableStateOf(true) }
    var redactPii by remember { mutableStateOf(true) }

    val result = remember(rawText, stripTrackers, redactPii) {
        ClipboardSanitizerEngine.sanitize(rawText, stripTrackers, redactPii)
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
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaEmerald.copy(alpha = 0.16f)) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(PrivaIcons.Filter, contentDescription = null, tint = PrivaEmerald, modifier = Modifier.size(16.dp))
                    Text("تنظيف الروابط والخصوصية", style = MaterialTheme.typography.labelMedium,
                        color = PrivaEmerald, fontWeight = FontWeight.Bold)
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                        if (clip.isNotBlank()) rawText = clip
                        else Toast.makeText(ctx, "الحافظة فارغة", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("📋 لصق من الحافظة الحالية") }

                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("النص أو الرابط المراد تنظيفه قبل المشاركة") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(stripTrackers, { stripTrackers = it })
                    Text("حذف بارامترات التتبع (utm, fbclid, gclid, si, igshid)")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(redactPii, { redactPii = it })
                    Text("إخفاء الإيميلات والهواتف والبطاقات ومفاتيح الـ API")
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = PrivaCyan.copy(alpha = 0.1f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "تمت إزالة: ${result.strippedTrackingParams} متتبع روابط • ${result.redactedPiiCount} بيان حساس",
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.Bold
                )
                Text(result.cleanedText, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content))
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Sanitized", result.cleanedText))
                        Toast.makeText(ctx, "تم نسخ النسخة النظيفة الآمنة ✓", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("✅ نسخ النسخة النظيفة للحافظة") }
            }
        }
    }
}
