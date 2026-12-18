package com.privagpt.mobile.features.textcypher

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
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

@Composable
fun TextCypherScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) } // 0=AES-GCM, 1=Morse/Hex
    var input by remember { mutableStateOf("رسالة سرية لا يقرأها غيرنا") }
    var passphrase by remember { mutableStateOf("PrivaSecret2026") }
    var output by remember { mutableStateOf("") }

    fun copyOutput() {
        if (output.isBlank()) return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Cypher", output))
        Toast.makeText(ctx, "تم النسخ ✓", Toast.LENGTH_SHORT).show()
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
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaCyan.copy(alpha = 0.16f)) {
                Text(
                    "🕵️ تشفير الرسائل AES-256",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("🔐 قفل AES-GCM") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("••• مورس و Hex") })
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("النص أو الشفرة (PRIVA1:...)") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                if (tab == 0) {
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("كلمة السر المشتركة (4+ أحرف)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(modifier = Modifier.weight(1f), onClick = {
                            output = TextCypherEngine.encryptAesGcm(input, passphrase).fold({ it }, { "⚠️ ${it.message}" })
                        }) { Text("🔒 تشفير الرسالة") }
                        OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                            output = TextCypherEngine.decryptAesGcm(input, passphrase).fold({ it }, { "⚠️ كلمة سر خاطئة أو بيانات تالفة" })
                        }) { Text("🔓 فك التشفير") }
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(modifier = Modifier.weight(1f), onClick = { output = TextCypherEngine.toMorse(input) }) { Text("→ Morse") }
                        OutlinedButton(modifier = Modifier.weight(1f), onClick = { output = TextCypherEngine.fromMorse(input) }) { Text("Morse →") }
                        OutlinedButton(modifier = Modifier.weight(1f), onClick = { output = TextCypherEngine.toHex(input) }) { Text("→ Hex") }
                        OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                            output = TextCypherEngine.fromHex(input).fold({ it }, { "⚠️ ${it.message}" })
                        }) { Text("Hex →") }
                    }
                }
            }
        }

        if (output.isNotBlank()) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("النتيجة:", style = MaterialTheme.typography.titleSmall, color = PrivaEmerald, fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { copyOutput() }) { Text("📋 نسخ") }
                    }
                    Text(output, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
