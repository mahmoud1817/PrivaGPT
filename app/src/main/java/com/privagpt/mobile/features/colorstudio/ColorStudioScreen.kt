package com.privagpt.mobile.features.colorstudio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.features.photostudio.BitmapStudioProcessor
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ColorStudioScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var fgHex by remember { mutableStateOf("#FFFFFF") }
    var bgHex by remember { mutableStateOf("#0F172A") }
    var extractedPalette by remember {
        mutableStateOf(
            listOf(
                ColorStudioEngine.rgbToInt(15, 23, 42),
                ColorStudioEngine.rgbToInt(16, 185, 129),
                ColorStudioEngine.rgbToInt(6, 182, 212),
                ColorStudioEngine.rgbToInt(245, 158, 11)
            )
        )
    }

    val fgColorInt = remember(fgHex) { ColorStudioEngine.parseHex(fgHex) ?: ColorStudioEngine.rgbToInt(255, 255, 255) }
    val bgColorInt = remember(bgHex) { ColorStudioEngine.parseHex(bgHex) ?: ColorStudioEngine.rgbToInt(15, 23, 42) }
    val ratio = remember(fgColorInt, bgColorInt) { ColorStudioEngine.contrastRatio(fgColorInt, bgColorInt) }
    val grade = remember(ratio) { ColorStudioEngine.wcagGrade(ratio) }
    val harmonies = remember(bgColorInt) { ColorStudioEngine.buildHarmonies(bgColorInt) }
    val bgHsl = remember(bgColorInt) { ColorStudioEngine.rgbToHsl(bgColorInt) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val colors = withContext(Dispatchers.IO) {
                    val bmp = BitmapStudioProcessor.decodeDownsampledUri(ctx, uri, 220) ?: return@withContext emptyList()
                    val arr = IntArray(bmp.width * bmp.height)
                    bmp.getPixels(arr, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                    bmp.recycle()
                    ColorStudioEngine.extractPalette(arr, 6)
                }
                if (colors.isNotEmpty()) {
                    extractedPalette = colors
                    bgHex = ColorStudioEngine.toHex(colors.first())
                }
            }
        }
    }

    fun copyHex(hex: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Color", hex))
        Toast.makeText(ctx, "تم نسخ $hex ✓", Toast.LENGTH_SHORT).show()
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
                    "🎨 الألوان والتباين WCAG",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(modifier = Modifier.fillMaxWidth(), onClick = { picker.launch("image/*") }) {
                    Text("🖼️ استخراج باليت ألوان من صورة")
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    extractedPalette.forEach { argb ->
                        val hex = ColorStudioEngine.toHex(argb)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    bgHex = hex
                                    copyHex(hex)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(argb))
                            )
                            Text(hex, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("👁️ فاحص تباين القراءة (WCAG 2.1)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = fgHex, onValueChange = { fgHex = it }, label = { Text("لون النص (FG)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = bgHex, onValueChange = { bgHex = it }, label = { Text("الخلفية (BG)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(bgColorInt))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "معاينة التباين $ratio:1 • PrivaGPT Color Lab",
                        color = Color(fgColorInt),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text("النتيجة: $ratio : 1 — ${grade.labelAr}", style = MaterialTheme.typography.bodySmall, color = PrivaEmerald, fontWeight = FontWeight.Bold)
                Text("HSL الخلفية: H=${bgHsl.h}° S=${bgHsl.s}% L=${bgHsl.l}%", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🌈 تناسق الألوان المقترح للخلفية:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                listOf(
                    "المكمل" to harmonies.complementaryHex,
                    "ثلاثي 1" to harmonies.triadicHex1,
                    "ثلاثي 2" to harmonies.triadicHex2,
                    "متجاور 1" to harmonies.analogousHex1,
                    "متجاور 2" to harmonies.analogousHex2
                ).forEach { (label, hex) ->
                    val parsed = ColorStudioEngine.parseHex(hex) ?: 0xFF000000.toInt()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { copyHex(hex) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(Color(parsed)))
                            Text(label, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(hex, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = PrivaCyan)
                    }
                }
            }
        }
    }
}
