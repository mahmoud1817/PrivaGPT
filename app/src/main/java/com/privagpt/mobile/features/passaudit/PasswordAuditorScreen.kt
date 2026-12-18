package com.privagpt.mobile.features.passaudit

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCrimson
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

@Composable
fun PasswordAuditorScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var password by remember { mutableStateOf("Atlas-Falcon-94!") }
    var wordCount by remember { mutableIntStateOf(4) }
    var appendNumSym by remember { mutableStateOf(true) }

    val emerald = themeEmerald()
    val amber = themeAmber()
    val crimson = themeCrimson()
    val cyan = themeCyan()

    val report = remember(password) { PasswordAuditorEngine.audit(password) }
    val color = when (report.level) {
        PasswordStrengthLevel.EXCELLENT, PasswordStrengthLevel.STRONG -> emerald
        PasswordStrengthLevel.FAIR -> amber
        else -> crimson
    }
    val levelLabel = when (report.level) {
        PasswordStrengthLevel.VERY_WEAK -> tr("ضعيفة جداً — معرضة للكسر فوراً", "Very weak — easily cracked")
        PasswordStrengthLevel.WEAK -> tr("ضعيفة — يسهل تخمينها", "Weak — predictable pattern")
        PasswordStrengthLevel.FAIR -> tr("متوسطة — تحتاج تقوية", "Fair — could be stronger")
        PasswordStrengthLevel.STRONG -> tr("قوية وموثوقة", "Strong and reliable")
        PasswordStrengthLevel.EXCELLENT -> tr("ممتازة جداً ومقاومة للكسر", "Excellent — high resistance")
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("🔑 فاحص القوة وتوليد العبارات", "🔑 Password Auditor & Passphrases"),
            badgeColor = color,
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
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(tr("كلمة السر أو العبارة (تُفحص محلياً 100%)", "Password or passphrase (100% local check)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = { password = PasswordAuditorEngine.generatePassphrase(wordCount, "-", true, appendNumSym) }
                        ) { Text(tr("✨ توليد عبارة قوية", "✨ Generate passphrase")) }
                        OutlinedButton(onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Passphrase", password))
                            Toast.makeText(ctx, if (com.privagpt.mobile.ui.theme.AppLocale.isArabic()) "تم النسخ ✓" else "Copied ✓", Toast.LENGTH_SHORT).show()
                        }) { Text(tr("📋 نسخ", "📋 Copy")) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = appendNumSym, onCheckedChange = { appendNumSym = it })
                        Text(tr("إضافة رقم ورمز بنهاية العبارة", "Append number and symbol"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f)),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(levelLabel, style = MaterialTheme.typography.titleSmall, color = color, fontWeight = FontWeight.Bold)
                        Text("${report.score0To100}/100", style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace, color = color)
                    }
                    LinearProgressIndicator(progress = { report.score0To100 / 100f }, color = color, modifier = Modifier.fillMaxWidth())
                    Text(
                        tr(
                            "الإنتروبيا: ${report.entropyBits} bits • زمن الكسر التقديري: ${report.estimatedCrackTimeAr}",
                            "Entropy: ${report.entropyBits} bits • Est. crack time: ${report.estimatedCrackTimeAr}"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cyan
                    )
                    report.warningsAr.forEach { w ->
                        Text("• $w", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
