package com.privagpt.mobile.features.prayerhijri

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr
import java.time.LocalDate

@Composable
fun PrayerHijriScreen(onBack: () -> Unit) {
    var selectedCity by remember { mutableStateOf(PrayerHijriEngine.CITIES.first()) }
    var convention by remember { mutableStateOf(PrayerConvention.EGYPTIAN_SURVEY) }
    var dayOffset by remember { mutableIntStateOf(0) }
    var customLat by remember { mutableStateOf(selectedCity.lat.toString()) }
    var customLon by remember { mutableStateOf(selectedCity.lon.toString()) }
    var customTz by remember { mutableStateOf(selectedCity.timeZoneHours.toString()) }

    val targetDate = remember(dayOffset) { LocalDate.now().plusDays(dayOffset.toLong()) }
    val hijri = remember(targetDate) { PrayerHijriEngine.gregorianToHijri(targetDate) }

    val times = remember(targetDate, customLat, customLon, customTz, convention) {
        PrayerHijriEngine.calculatePrayerTimes(
            date = targetDate,
            lat = customLat.toDoubleOrNull() ?: selectedCity.lat,
            lon = customLon.toDoubleOrNull() ?: selectedCity.lon,
            timeZoneHours = customTz.toDoubleOrNull() ?: selectedCity.timeZoneHours,
            convention = convention
        )
    }

    val isAr = isArabicUi()
    val emerald = themeEmerald()
    val cyan = themeCyan()

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("🕌 مواقيت الصلاة والهجري", "🕌 Prayer Times & Hijri"),
            badge = tr("حساب فلكي دون اتصال", "Offline Solar"),
            badgeColor = emerald,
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
                colors = CardDefaults.cardColors(containerColor = emerald.copy(alpha = 0.12f)),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (isAr) hijri.formattedAr else hijri.formattedEn,
                        style = MaterialTheme.typography.titleLarge,
                        color = emerald,
                        fontWeight = FontWeight.Bold
                    )
                    Text(tr("الموافق ميلادياً: $targetDate", "Gregorian date: $targetDate"), style = MaterialTheme.typography.bodySmall)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            onClick = { dayOffset-- }
                        ) { Text(tr("◀ السابق", "◀ Prev"), maxLines = 1, softWrap = false) }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            onClick = { dayOffset = 0 }
                        ) { Text(tr("اليوم", "Today"), maxLines = 1, softWrap = false) }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            onClick = { dayOffset++ }
                        ) { Text(tr("التالي ▶", "Next ▶"), maxLines = 1, softWrap = false) }
                    }
                }
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PrayerHijriEngine.CITIES.forEach { city ->
                    FilterChip(
                        selected = selectedCity.id == city.id,
                        onClick = {
                            selectedCity = city
                            customLat = city.lat.toString()
                            customLon = city.lon.toString()
                            customTz = city.timeZoneHours.toString()
                        },
                        label = { Text(if (isAr) city.nameAr else city.nameEn) }
                    )
                }
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PrayerConvention.entries.forEach { conv ->
                    FilterChip(
                        selected = convention == conv,
                        onClick = { convention = conv },
                        label = { Text(if (isAr) conv.labelAr else conv.labelEn) }
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        tr("🌌 الفجر", "🌌 Fajr") to times.fajr,
                        tr("🌅 الشروق", "🌅 Sunrise") to times.sunrise,
                        tr("☀️ الظهر", "☀️ Dhuhr") to times.dhuhr,
                        tr("🌤️ العصر", "🌤️ Asr") to times.asr,
                        tr("🌇 المغرب", "🌇 Maghrib") to times.maghrib,
                        tr("🌙 العشاء", "🌙 Isha") to times.isha
                    ).chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (name, tm) ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(name, style = MaterialTheme.typography.titleSmall)
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            Text(tm, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = cyan, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(tr("🧭 زاوية القبلة من الشمال الحقيقي", "🧭 Qibla bearing from true North"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${times.qiblaDegrees}° — ${if (isAr) times.qiblaDirectionAr else times.qiblaDirectionEn}",
                            style = MaterialTheme.typography.titleMedium,
                            color = emerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Canvas(modifier = Modifier.size(72.dp)) {
                        drawCircle(color = cyan.copy(alpha = 0.25f), style = Stroke(width = 4f))
                        rotate(degrees = times.qiblaDegrees.toFloat()) {
                            drawLine(
                                color = emerald,
                                start = Offset(size.width / 2f, size.height / 2f),
                                end = Offset(size.width / 2f, 10f),
                                strokeWidth = 7f
                            )
                        }
                        drawCircle(color = Color.White, radius = 6f)
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("إحداثيات مخصصة (اختياري):", "Custom coordinates (optional):"), style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = customLat, onValueChange = { customLat = it }, label = { Text("Lat") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = customLon, onValueChange = { customLon = it }, label = { Text("Lon") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = customTz, onValueChange = { customTz = it }, label = { Text("UTC+") }, singleLine = true, modifier = Modifier.weight(0.8f))
                    }
                }
            }
        }
    }
}
