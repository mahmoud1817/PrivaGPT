package com.privagpt.mobile.features.devkit

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

@Composable
fun DevSwissKnifeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) } // 0=JSON, 1=JWT, 2=Base64/URL, 3=Hash/UUID/Time, 4=Regex
    var input by remember { mutableStateOf("""{"app":"PrivaGPT","version":2,"features":["AI","Widgets","Offline"]}""") }
    var regexPattern by remember { mutableStateOf("""\b\d{4}\b""") }
    var output by remember { mutableStateOf("") }

    fun copyOut() {
        if (output.isBlank()) return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("DevTool", output))
        Toast.makeText(ctx, "تم نسخ النتيجة ✓", Toast.LENGTH_SHORT).show()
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
                    "💻 Developer Swiss-Knife",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("{ } JSON", "🪙 JWT", "🔐 Base64/URL", "# Hash & Time", "🔎 Regex").forEachIndexed { idx, label ->
                FilterChip(selected = tab == idx, onClick = { tab = idx }, label = { Text(label) })
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("الإدخال (JSON / JWT / Text / Epoch ms)") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                if (tab == 4) {
                    OutlinedTextField(
                        value = regexPattern,
                        onValueChange = { regexPattern = it },
                        label = { Text("Regex Pattern") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                        if (clip.isNotBlank()) input = clip
                    }) { Text("📋 لصق") }

                    when (tab) {
                        0 -> {
                            Button(onClick = {
                                output = DevSwissKnifeEngine.prettyJson(input).fold({ it }, { "Invalid JSON: ${it.message}" })
                            }) { Text("✨ Pretty JSON") }
                            OutlinedButton(onClick = {
                                output = DevSwissKnifeEngine.minifyJson(input).fold({ it }, { "Invalid JSON: ${it.message}" })
                            }) { Text("🗜️ Minify") }
                        }
                        1 -> {
                            Button(onClick = {
                                output = DevSwissKnifeEngine.decodeJwt(input).fold(
                                    onSuccess = { dec -> "HEADER:\n${dec.headerPretty}\n\nPAYLOAD:\n${dec.payloadPretty}\n\nEXP: ${dec.expiresIso ?: "N/A"}" },
                                    onFailure = { "Error: ${it.message}" }
                                )
                            }) { Text("🔓 Decode JWT") }
                        }
                        2 -> {
                            Button(onClick = { output = DevSwissKnifeEngine.encodeBase64(input) }) { Text("B64 Encode") }
                            OutlinedButton(onClick = {
                                output = DevSwissKnifeEngine.decodeBase64(input).fold({ it }, { "Invalid Base64" })
                            }) { Text("B64 Decode") }
                            OutlinedButton(onClick = { output = DevSwissKnifeEngine.urlEncode(input) }) { Text("URL Enc") }
                            OutlinedButton(onClick = {
                                output = DevSwissKnifeEngine.urlDecode(input).fold({ it }, { "Invalid URL encoding" })
                            }) { Text("URL Dec") }
                        }
                        3 -> {
                            Button(onClick = {
                                val sha256 = DevSwissKnifeEngine.hashHex("SHA-256", input)
                                val sha1 = DevSwissKnifeEngine.hashHex("SHA-1", input)
                                val md5 = DevSwissKnifeEngine.hashHex("MD5", input)
                                val iso = input.trim().toLongOrNull()?.let { DevSwissKnifeEngine.epochToIso(it) } ?: InstantNowLabel()
                                output = "SHA-256:\n$sha256\n\nSHA-1: $sha1\nMD5: $md5\nTimestamp ISO: $iso\nUUID v4: ${DevSwissKnifeEngine.generateUuid()}"
                            }) { Text("⚡ Hash + UUID + Epoch") }
                        }
                        else -> {
                            Button(onClick = {
                                output = DevSwissKnifeEngine.testRegex(regexPattern, input).fold(
                                    onSuccess = { m -> "Matches (${m.size}):\n${m.joinToString("\n") { "• $it" }}" },
                                    onFailure = { "Regex error: ${it.message}" }
                                )
                            }) { Text("🔎 Test Regex") }
                        }
                    }
                }
            }
        }

        if (output.isNotBlank()) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("النتيجة:", style = MaterialTheme.typography.titleSmall, color = PrivaEmerald, fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { copyOut() }) { Text("📋 نسخ") }
                    }
                    Text(output, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

private fun InstantNowLabel(): String = DevSwissKnifeEngine.epochToIso(System.currentTimeMillis())
