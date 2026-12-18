package com.privagpt.mobile.features.qrstudio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.features.photostudio.BitmapStudioProcessor
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

private fun renderQrBitmap(matrix: QrMatrix, targetPx: Int = 560): Bitmap {
    val quiet = 4
    val totalModules = matrix.size + quiet * 2
    val cellPx = (targetPx / totalModules).coerceAtLeast(6)
    val dim = totalModules * cellPx
    val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = Paint().apply {
        color = android.graphics.Color.rgb(12, 18, 30)
        style = Paint.Style.FILL
    }
    for (y in 0 until matrix.size) {
        for (x in 0 until matrix.size) {
            if (matrix.get(x, y)) {
                val left = ((x + quiet) * cellPx).toFloat()
                val top = ((y + quiet) * cellPx).toFloat()
                canvas.drawRect(left, top, left + cellPx, top + cellPx, paint)
            }
        }
    }
    return bmp
}

@Composable
fun QrStudioScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var tabIndex by remember { mutableIntStateOf(0) } // 0=Text/URL, 1=WiFi, 2=vCard, 3=Parser

    var freeText by remember { mutableStateOf("https://privagpt.app") }
    var wifiSsid by remember { mutableStateOf("") }
    var wifiPass by remember { mutableStateOf("") }
    var wifiSec by remember { mutableStateOf("WPA") }
    var wifiHidden by remember { mutableStateOf(false) }

    var cardName by remember { mutableStateOf("") }
    var cardPhone by remember { mutableStateOf("") }
    var cardEmail by remember { mutableStateOf("") }
    var cardOrg by remember { mutableStateOf("") }

    var rawInspect by remember { mutableStateOf("WIFI:T:WPA;S:Studio_5G;P:MyPass2026;;") }

    val activePayload = when (tabIndex) {
        1 -> QrStudioEngine.buildWifiPayload(wifiSsid.ifBlank { "MyNetwork" }, wifiPass, wifiSec, wifiHidden)
        2 -> QrStudioEngine.buildVCardPayload(
            cardName.ifBlank { "Contact" },
            cardPhone.ifBlank { "+201000000000" },
            cardEmail,
            cardOrg
        )
        else -> freeText.ifBlank { "PrivaGPT Mobile" }
    }

    val qrBitmap = remember(activePayload) {
        val matrix = QrStudioEngine.encode(activePayload)
        matrix to renderQrBitmap(matrix)
    }

    val parsedInfo = remember(rawInspect) { QrStudioEngine.parseQrPayload(rawInspect) }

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
                    "📱 QR & Wi-Fi Studio",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("🔗 نص/رابط", "📶 Wi-Fi", "👤 vCard", "🔍 تحليل").forEachIndexed { idx, label ->
                FilterChip(
                    selected = tabIndex == idx,
                    onClick = { tabIndex = idx },
                    label = { Text(label, maxLines = 1) }
                )
            }
        }

        if (tabIndex == 3) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("🔍 محلل محتوى رموز QR", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = rawInspect,
                        onValueChange = { rawInspect = it },
                        label = { Text("الصق النص المستخرج من أي QR") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                            if (clip.isNotBlank()) rawInspect = clip
                        }
                    ) {
                        Text("📋 لصق من الحافظة")
                    }
                    Surface(shape = RoundedCornerShape(12.dp), color = PrivaEmerald.copy(alpha = 0.12f)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(parsedInfo.kind.labelAr, style = MaterialTheme.typography.titleSmall, color = PrivaEmerald)
                            parsedInfo.details.forEach { (k, v) ->
                                Text("$k: $v", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        } else {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (tabIndex) {
                        0 -> OutlinedTextField(
                            value = freeText,
                            onValueChange = { freeText = it },
                            label = { Text("النص أو الرابط (حتى 192 بايت دون اتصال)") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        1 -> {
                            OutlinedTextField(
                                value = wifiSsid,
                                onValueChange = { wifiSsid = it },
                                label = { Text("اسم الشبكة (SSID)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = wifiPass,
                                onValueChange = { wifiPass = it },
                                label = { Text("كلمة المرور") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf("WPA", "WEP", "nopass").forEach { sec ->
                                    FilterChip(
                                        selected = wifiSec == sec,
                                        onClick = { wifiSec = sec },
                                        label = { Text(sec) }
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = wifiHidden, onCheckedChange = { wifiHidden = it })
                                Text("شبكة مخفية (Hidden SSID)", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        2 -> {
                            OutlinedTextField(value = cardName, onValueChange = { cardName = it }, label = { Text("الاسم الكامل") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = cardPhone, onValueChange = { cardPhone = it }, label = { Text("رقم الهاتف") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = cardEmail, onValueChange = { cardEmail = it }, label = { Text("البريد الإلكتروني (اختياري)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = cardOrg, onValueChange = { cardOrg = it }, label = { Text("الجهة / الوظيفة (اختياري)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    Surface(
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        shape = RoundedCornerShape(16.dp),
                        color = androidx.compose.ui.graphics.Color.White
                    ) {
                        Image(
                            bitmap = qrBitmap.second.asImageBitmap(),
                            contentDescription = "Generated QR Code",
                            modifier = Modifier
                                .padding(12.dp)
                                .size(220.dp)
                        )
                    }

                    Text(
                        text = "Version ${qrBitmap.first.version} (${qrBitmap.first.size}×${qrBitmap.first.size}) • ECC-L • ${activePayload.toByteArray().size} bytes",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )

                    Text(
                        text = activePayload,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        fontFamily = FontFamily.Monospace
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            onClick = {
                                val bytes = BitmapStudioProcessor.compressToJpegBytes(qrBitmap.second, 95)
                                val uri = BitmapStudioProcessor.saveToGalleryMediaStore(
                                    ctx,
                                    bytes,
                                    "PrivaQR_${System.currentTimeMillis()}"
                                )
                                Toast.makeText(
                                    ctx,
                                    if (uri != null) "تم حفظ رمز QR في المعرض ✓" else "فشل الحفظ",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        ) {
                            Text("💾 حفظ بالمعرض", maxLines = 1)
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("QR Payload", activePayload))
                                Toast.makeText(ctx, "تم نسخ النص ✓", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("📋 نسخ النص", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
