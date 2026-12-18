package com.privagpt.mobile.features.scamshield

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.launch

@Composable
fun ScamShieldScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()

    var input by remember {
        mutableStateOf("عاجل: تم إيقاف حسابك البنكي مؤقتاً، اضغط لتحديث البيانات وتأكيد كود التحقق: http://cib-verify.xyz/login?otp=1")
    }
    val assessment = remember(input) { ScamShieldEngine.analyze(input) }
    var aiAnalysis by remember { mutableStateOf("") }
    var aiLoading by remember { mutableStateOf(false) }

    val verdictColor = when (assessment.verdict) {
        ScamVerdict.SAFE -> PrivaEmerald
        ScamVerdict.CAUTION -> PrivaAmber
        ScamVerdict.DANGEROUS -> PrivaCrimson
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
            Surface(shape = RoundedCornerShape(999.dp), color = verdictColor.copy(alpha = 0.16f)) {
                Text(
                    "🛡️ Scam & Link Shield",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = verdictColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("الصق أي رسالة SMS أو رابط مشبوه للفحص الفوري") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                            if (clip.isNotBlank()) input = clip
                        }
                    ) { Text("📋 لصق", maxLines = 1) }

                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        onClick = {
                            input = "مبروك الفوز بجائزة نقدية! ارسل الكود الآن عبر http://192.168.1.5/win.top"
                        }
                    ) { Text("🚨 مثال احتيال", maxLines = 1) }

                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        onClick = {
                            input = "أهلاً محمود، ميعاد تسليم الملفات غداً الساعة 11 صباحاً على https://github.com/privagpt"
                        }
                    ) { Text("✅ مثال آمن", maxLines = 1) }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = verdictColor.copy(alpha = 0.12f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${assessment.verdict.emoji} ${assessment.verdict.labelAr}",
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        color = verdictColor,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Risk: ${assessment.riskScore}/100",
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                        color = verdictColor
                    )
                }

                LinearProgressIndicator(
                    progress = { assessment.riskScore / 100f },
                    color = verdictColor,
                    modifier = Modifier.fillMaxWidth()
                )

                if (assessment.hosts.isNotEmpty()) {
                    Text(
                        "النطاقات المستخرجة: ${assessment.hosts.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = PrivaCyan
                    )
                }

                assessment.reasonsAr.forEach { r ->
                    Text(
                        "• $r",
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                    )
                }
            }
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = input.isNotBlank() && !aiLoading,
            onClick = {
                aiLoading = true
                aiAnalysis = ""
                scope.launch {
                    val sb = StringBuilder()
                    runCatching {
                        container.orchestrator.runPrompt(
                            userPrompt = "أنت خبير أمن سيبراني. افحص هذه الرسالة/الرابط واذكر بالعربية سبب خطورتها أو أمانها في 3 أسطر:\n$input",
                            profile = container.refreshHardwareProfile(),
                            includeRag = false,
                            includeTools = false
                        ).collect { ev ->
                            when (ev) {
                                is AiStreamEvent.Token -> {
                                    sb.append(ev.delta)
                                    aiAnalysis = sb.toString()
                                }
                                is AiStreamEvent.Completed -> aiAnalysis = ev.fullText.ifBlank { sb.toString() }
                                is AiStreamEvent.Error -> if (aiAnalysis.isBlank()) aiAnalysis = ev.message
                                is AiStreamEvent.ToolCallsDetected -> Unit
                            }
                        }
                    }
                    aiLoading = false
                }
            }
        ) { Text(if (aiLoading) "جاري الفحص بالذكاء الاصطناعي..." else "🤖 فحص عميق بالذكاء الاصطناعي") }

        if (aiAnalysis.isNotBlank()) {
            Card(shape = RoundedCornerShape(14.dp)) {
                Text(
                    text = aiAnalysis,
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                )
            }
        }
    }
}
