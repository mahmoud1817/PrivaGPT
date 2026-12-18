package com.privagpt.mobile.features.apitester

import com.privagpt.mobile.core.privacy.PrivacyFirewall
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Composable
fun ApiHttpTesterScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val httpClient = remember {
        PrivacyFirewall.buildClient("http_tester", OkHttpClient.Builder()
            // Report the redirect response; never forward user-supplied headers/body to another destination.
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS))
    }

    var method by remember { mutableStateOf("GET") }
    var url by remember { mutableStateOf("https://httpbin.org/get") }
    var headersText by remember { mutableStateOf("Accept: application/json") }
    var bodyText by remember { mutableStateOf("""{"hello":"PrivaGPT"}""") }
    var curlImport by remember { mutableStateOf("") }

    var busy by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf("جاهز لإرسال طلبات REST HTTP أو استيراد أمر cURL") }
    var responseCode by remember { mutableStateOf<Int?>(null) }
    var responseBody by remember { mutableStateOf("") }

    fun sendRequest() {
        val targetUrl = url.trim()
        if (!targetUrl.startsWith("http://", ignoreCase = true) && !targetUrl.startsWith("https://", ignoreCase = true)) {
            Toast.makeText(ctx, "أدخل رابط يبدأ بـ http:// أو https://", Toast.LENGTH_SHORT).show()
            return
        }
        EndpointOriginPolicy.validateRequestTransport(targetUrl)?.let {
            Toast.makeText(ctx, AppLocale.pick(
                "استخدم رابط HTTPS صالحًا للشبكة المحلية أو الإنترنت. HTTP متاح لخادم على نفس الجهاز فقط.",
                "Use a valid HTTPS URL for LAN or remote requests. HTTP is only available for servers running on this device."
            ), Toast.LENGTH_SHORT).show()
            return
        }
        busy = true
        responseCode = null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val t0 = System.currentTimeMillis()
                    val hdrs = ApiHttpTesterEngine.parseHeadersBlock(headersText)
                    val builder = Request.Builder().url(targetUrl)
                    hdrs.forEach { (k, v) -> builder.header(k, v) }
                    if (method == "GET" || method == "HEAD" || method == "DELETE") {
                        val rb = if (method == "DELETE" && bodyText.isNotBlank()) {
                            bodyText.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
                        } else null
                        builder.method(method, rb)
                    } else {
                        val cType = hdrs.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
                            ?: "application/json; charset=utf-8"
                        builder.method(method, bodyText.toRequestBody(cType.toMediaTypeOrNull()))
                    }
                    httpClient.newCall(builder.build()).execute().use { resp ->
                        val dt = System.currentTimeMillis() - t0
                        val raw = resp.body?.string().orEmpty()
                        Triple(resp.code, dt, ApiHttpTesterEngine.prettyBodyIfJson(raw))
                    }
                }
            }
            busy = false
            res.fold(
                onSuccess = { (code, dt, formatted) ->
                    responseCode = code
                    statusBanner = "HTTP $code • ${dt}ms"
                    responseBody = formatted.take(12_000)
                },
                onFailure = { err ->
                    responseCode = null
                    statusBanner = "❌ خطأ اتصال: ${err.message}"
                    responseBody = ""
                }
            )
        }
    }

    val statusColor = when {
        responseCode == null -> PrivaAmber
        responseCode!! in 200..299 -> PrivaEmerald
        else -> PrivaCrimson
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
                    "🚀 REST API & cURL Tester",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("GET", "POST", "PUT", "PATCH", "DELETE").forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
                    }
                }
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Endpoint URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = headersText, onValueChange = { headersText = it }, label = { Text("Headers (Key: Value في كل سطر)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                if (method != "GET" && method != "HEAD") {
                    OutlinedTextField(value = bodyText, onValueChange = { bodyText = it }, label = { Text("Request Body") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(modifier = Modifier.weight(1f), enabled = !busy, onClick = { sendRequest() }) {
                        Text(if (busy) "جاري الإرسال..." else "⚡ إرسال الطلب")
                    }
                    OutlinedButton(onClick = {
                        val curl = ApiHttpTesterEngine.toCurlCommand(method, url, ApiHttpTesterEngine.parseHeadersBlock(headersText), bodyText)
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("cURL", curl))
                        Toast.makeText(ctx, "تم نسخ أمر cURL ✓", Toast.LENGTH_SHORT).show()
                    }) { Text("نسخ cURL") }
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = curlImport,
                    onValueChange = { curlImport = it },
                    label = { Text("استيراد أمر cURL جاهز (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = curlImport.isNotBlank(),
                    onClick = {
                        val parsed = ApiHttpTesterEngine.parseCurlCommand(curlImport)
                        method = parsed.method
                        if (parsed.url.isNotBlank()) url = parsed.url
                        headersText = ApiHttpTesterEngine.formatHeadersBlock(parsed.headers)
                        bodyText = parsed.body
                        Toast.makeText(ctx, "تم استيراد cURL ✓", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("📥 تحليل واستيراد cURL") }
            }
        }

        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        Surface(shape = RoundedCornerShape(12.dp), color = statusColor.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
            Text(statusBanner, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace, color = statusColor, fontWeight = FontWeight.Bold)
        }

        if (responseBody.isNotBlank()) {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Response Body:", style = MaterialTheme.typography.labelMedium, color = PrivaEmerald)
                        OutlinedButton(onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("HTTP Response", responseBody))
                            Toast.makeText(ctx, "تم النسخ ✓", Toast.LENGTH_SHORT).show()
                        }) { Text("📋") }
                    }
                    Text(responseBody, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
