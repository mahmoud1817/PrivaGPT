package com.privagpt.mobile.features.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

@Composable
fun SensorToolboxScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val sensorMgr = remember { ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }

    var pitchDeg by remember { mutableDoubleStateOf(0.0) }
    var rollDeg by remember { mutableDoubleStateOf(0.0) }
    var azimuthDeg by remember { mutableDoubleStateOf(0.0) }
    var magneticUt by remember { mutableDoubleStateOf(45.0) }
    var lightLux by remember { mutableFloatStateOf(-1f) }
    var proximityCm by remember { mutableFloatStateOf(-1f) }

    DisposableEffect(sensorMgr) {
        val accelVals = FloatArray(3)
        val magVals = FloatArray(3)
        var hasAccel = false
        var hasMag = false
        val rotMatrix = FloatArray(9)
        val orient = FloatArray(3)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(ev: SensorEvent) {
                when (ev.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(ev.values, 0, accelVals, 0, 3)
                        hasAccel = true
                        val (p, r) = SensorToolboxEngine.computeTiltDeg(ev.values[0], ev.values[1], ev.values[2])
                        pitchDeg = p
                        rollDeg = r
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(ev.values, 0, magVals, 0, 3)
                        hasMag = true
                        magneticUt = SensorToolboxEngine.computeMagneticFieldMicroTesla(ev.values[0], ev.values[1], ev.values[2])
                    }
                    Sensor.TYPE_LIGHT -> lightLux = ev.values[0]
                    Sensor.TYPE_PROXIMITY -> proximityCm = ev.values[0]
                }
                if (hasAccel && hasMag && SensorManager.getRotationMatrix(rotMatrix, null, accelVals, magVals)) {
                    SensorManager.getOrientation(rotMatrix, orient)
                    azimuthDeg = SensorToolboxEngine.normalizeAzimuthDeg(orient[0])
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_LIGHT, Sensor.TYPE_PROXIMITY).forEach { type ->
            sensorMgr?.getDefaultSensor(type)?.let { s ->
                sensorMgr.registerListener(listener, s, SensorManager.SENSOR_DELAY_UI)
            }
        }
        onDispose { sensorMgr?.unregisterListener(listener) }
    }

    val isFlat = SensorToolboxEngine.isLevelFlat(pitchDeg, rollDeg)
    val isAr = isArabicUi()
    val magStatus = if (isAr) {
        SensorToolboxEngine.classifyMagneticFieldAr(magneticUt)
    } else {
        SensorToolboxEngine.classifyMagneticFieldEn(magneticUt)
    }
    val sector = if (isAr) {
        SensorToolboxEngine.sectorNameAr(azimuthDeg)
    } else {
        SensorToolboxEngine.sectorNameEn(azimuthDeg)
    }
    val emerald = themeEmerald()
    val amber = themeAmber()
    val cyan = themeCyan()

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("🧭 البوصلة وميزان الماء والحساسات", "🧭 Compass, Level & Sensors"),
            badge = tr("مباشر", "Live"),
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .themeCardBorder(RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = (if (isFlat) emerald else amber).copy(alpha = 0.12f))
                ) {
                    Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("📐 ميزان الاستواء", "📐 Spirit Level"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Canvas(modifier = Modifier.size(96.dp)) {
                            drawCircle(color = if (isFlat) emerald else amber, style = Stroke(width = 4f))
                            drawCircle(color = Color.White.copy(alpha = 0.4f), radius = 16f, style = Stroke(width = 2f))
                            val dx = (rollDeg.toFloat() * 1.6f).coerceIn(-34f, 34f)
                            val dy = (pitchDeg.toFloat() * 1.6f).coerceIn(-34f, 34f)
                            drawCircle(
                                color = if (isFlat) emerald else amber,
                                radius = 12f,
                                center = Offset(size.width / 2f + dx, size.height / 2f - dy)
                            )
                        }
                        if (isFlat) {
                            Text(
                                tr("✅ مستوٍ تماماً", "✅ Perfectly level"),
                                style = MaterialTheme.typography.labelMedium,
                                color = emerald,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    "X:${pitchDeg}°  Y:${rollDeg}°",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .themeCardBorder(RoundedCornerShape(16.dp))
                ) {
                    Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("🧭 البوصلة الحية", "🧭 Live Compass"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Canvas(modifier = Modifier.size(96.dp)) {
                            drawCircle(color = cyan.copy(alpha = 0.4f), style = Stroke(width = 4f))
                            rotate(degrees = -azimuthDeg.toFloat()) {
                                drawLine(
                                    color = emerald,
                                    start = Offset(size.width / 2f, size.height / 2f),
                                    end = Offset(size.width / 2f, 12f),
                                    strokeWidth = 7f
                                )
                            }
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text("${azimuthDeg}°", style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace, color = cyan, fontWeight = FontWeight.Bold)
                        }
                        Text(sector, style = MaterialTheme.typography.labelSmall, color = cyan)
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SensorReadingRow(
                        label = tr("🧲 المجال المغناطيسي", "🧲 Magnetic field"),
                        value = "$magneticUt µT",
                        valueColor = emerald
                    )
                    Text(magStatus, style = MaterialTheme.typography.bodySmall, color = emerald)
                    SensorReadingRow(
                        label = tr("☀️ الإضاءة المحيطة", "☀️ Ambient light"),
                        value = if (lightLux >= 0f) "$lightLux lux" else tr("غير مدعوم", "Unsupported"),
                        valueColor = amber
                    )
                    SensorReadingRow(
                        label = tr("📏 حساس القرب (Proximity)", "📏 Proximity sensor"),
                        value = if (proximityCm >= 0f) "$proximityCm cm" else tr("غير مدعوم", "Unsupported"),
                        valueColor = cyan
                    )
                }
            }
        }
    }
}

@Composable
private fun SensorReadingRow(
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = valueColor.copy(alpha = 0.14f)
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = value,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = valueColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
