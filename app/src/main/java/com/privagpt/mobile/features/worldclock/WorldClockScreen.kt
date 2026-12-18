package com.privagpt.mobile.features.worldclock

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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCrimson
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

@Composable
fun WorldClockScreen(onBack: () -> Unit) {
    var baseCity by remember { mutableStateOf(WorldClockEngine.CITIES.first()) }
    var selectedCityIds by remember { mutableStateOf(setOf("cairo", "riyadh", "london", "nyc", "tokyo")) }
    var selectedHour by remember { mutableIntStateOf(LocalTime.now().hour) }

    val tracked = remember(selectedCityIds) {
        WorldClockEngine.CITIES.filter { it.id in selectedCityIds }.ifEmpty { WorldClockEngine.CITIES.take(4) }
    }
    val slots = remember(baseCity, selectedHour, tracked) {
        WorldClockEngine.evaluateMeetingAtBaseHour(baseCity.zoneId, selectedHour, tracked, LocalDate.now())
    }
    val bestHours = remember(baseCity, tracked) {
        WorldClockEngine.suggestBestMeetingHours(baseCity.zoneId, tracked, LocalDate.now())
    }

    val isAr = isArabicUi()
    val cyan = themeCyan()
    val emerald = themeEmerald()
    val amber = themeAmber()
    val crimson = themeCrimson()

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("🕰️ الساعة العالمية والاجتماعات", "🕰️ World Clock & Meetings"),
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
            Card(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val baseCityName = if (isAr) baseCity.labelAr else baseCity.labelEn
                    Text(
                        tr("المدينة المرجعية: $baseCityName", "Reference city: $baseCityName"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WorldClockEngine.CITIES.take(6).forEach { c ->
                            FilterChip(
                                selected = baseCity.id == c.id,
                                onClick = { baseCity = c },
                                label = { Text(if (isAr) c.labelAr else c.labelEn) }
                            )
                        }
                    }
                    Text(
                        tr(
                            "ساعة الاجتماع المختارة بتوقيت $baseCityName: %02d:00".format(selectedHour),
                            "Selected meeting hour ($baseCityName): %02d:00".format(selectedHour)
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = emerald,
                        fontWeight = FontWeight.Bold
                    )
                    Slider(
                        value = selectedHour.toFloat(),
                        onValueChange = { selectedHour = it.roundToInt().coerceIn(0, 23) },
                        valueRange = 0f..23f,
                        steps = 22
                    )
                    Text(tr("أفضل ساعات مشتركة للاجتماع:", "Best overlapping meeting hours:"), style = MaterialTheme.typography.labelSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        bestHours.forEach { (hr, _) ->
                            AssistChip(onClick = { selectedHour = hr }, label = { Text("✨ %02d:00".format(hr)) })
                        }
                    }
                }
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WorldClockEngine.CITIES.forEach { city ->
                    val checked = city.id in selectedCityIds
                    FilterChip(
                        selected = checked,
                        onClick = {
                            selectedCityIds = if (checked && selectedCityIds.size > 1) selectedCityIds - city.id else selectedCityIds + city.id
                        },
                        label = { Text(if (isAr) city.labelAr else city.labelEn) }
                    )
                }
            }

            slots.forEach { slot ->
                val badgeColor = when (slot.suitability) {
                    HourSuitability.WORK_HOURS -> emerald
                    HourSuitability.FLEX_HOURS -> amber
                    HourSuitability.SLEEP_HOURS -> crimson
                }
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = badgeColor.copy(alpha = 0.09f)),
                    modifier = Modifier.themeCardBorder(RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (isAr) slot.city.labelAr else slot.city.labelEn, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${slot.suitability.emoji} ${if (isAr) slot.suitability.labelAr else slot.suitability.labelEn} • ${if (isAr) slot.dayOffsetLabel else slot.dayOffsetLabelEn}",
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor
                            )
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(slot.localTimeText, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
