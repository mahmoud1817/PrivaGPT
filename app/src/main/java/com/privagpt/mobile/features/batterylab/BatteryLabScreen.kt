package com.privagpt.mobile.features.batterylab

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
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
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.delay

@Composable
fun BatteryLabScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val bm = remember { ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager }

    var pct by remember { mutableIntStateOf(50) }
    var isCharging by remember { mutableStateOf(false) }
    var rawCurrentNow by remember { mutableIntStateOf(0) }
    var voltageMv by remember { mutableIntStateOf(3900) }
    var tempC by remember { mutableDoubleStateOf(30.0) }
    var healthText by remember { mutableStateOf("جيدة") }
    var techText by remember { mutableStateOf("Li-ion") }
    var plugText by remember { mutableStateOf("غير موصل") }

    LaunchedEffect(Unit) {
        while (true) {
            val intent = runCatching { ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (level >= 0 && scale > 0) pct = (level * 100) / scale
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 3900) ?: 3900
            tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300) / 10.0
            techText = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Li-ion" }
            plugText = when (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) {
                BatteryManager.BATTERY_PLUGGED_AC -> "شاحن كهرباء (AC)"
                BatteryManager.BATTERY_PLUGGED_USB -> "كابل USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "شاحن لاسلكي"
                else -> "يعمل بالبطارية"
            }
            healthText = when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "ممتازة (Good) ✓"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "سخونة زائدة ⚠️"
                BatteryManager.BATTERY_HEALTH_DEAD -> "تحتاج استبدال"
                else -> "جيدة"
            }
            rawCurrentNow = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
            delay(1500L)
        }
    }

    val analysis = remember(pct, isCharging, rawCurrentNow, voltageMv) {
        BatteryLabEngine.analyze(pct, isCharging, rawCurrentNow, voltageMv)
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
            Surface(shape = RoundedCornerShape(999.dp), color = (if (isCharging) PrivaEmerald else PrivaCyan).copy(alpha = 0.16f)) {
                Text(
                    "🔋 مختبر البطارية المباشر",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCharging) PrivaEmerald else PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = (if (isCharging) PrivaEmerald else PrivaCyan).copy(alpha = 0.12f))
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${analysis.watts} Watt • ${analysis.currentMa} mA", style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold)
                Text(analysis.speedTierAr, style = MaterialTheme.typography.titleSmall, color = if (isCharging) PrivaEmerald else PrivaCyan)
                Text(analysis.remainingEstimateAr, style = MaterialTheme.typography.bodySmall)
            }
        }

        listOf(
            "نسبة الشحن والمصدر" to "$pct% ($plugText)",
            "الفولت الفعلي (Voltage)" to "${analysis.voltageVolts} V ($voltageMv mV)",
            "حرارة البطارية" to "$tempC °C",
            "صحة البطارية" to healthText,
            "التقنية" to techText
        ).forEach { (k, v) ->
            Card(shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(k, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        v,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (tempC >= 42.0 && k.contains("حرارة")) PrivaAmber else PrivaEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
