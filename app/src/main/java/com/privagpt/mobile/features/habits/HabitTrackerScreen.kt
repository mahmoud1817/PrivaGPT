package com.privagpt.mobile.features.habits

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import java.time.LocalDate

private const val HABITS_PREFS = "privagpt_habits"
private const val KEY_HABITS = "habits_json"

@Composable
fun HabitTrackerScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(HABITS_PREFS, Context.MODE_PRIVATE) }
    val today = remember { LocalDate.now().toEpochDay() }
    var habits by remember { mutableStateOf(HabitTrackerEngine.decodeList(prefs.getString(KEY_HABITS, null))) }
    var newTitle by remember { mutableStateOf("") }

    fun persist(next: List<HabitEntry>) {
        habits = next
        prefs.edit().putString(KEY_HABITS, HabitTrackerEngine.encodeList(next)).apply()
    }

    val todayPct = remember(habits, today) { HabitTrackerEngine.todayCompletionPercent(habits, today) }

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
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaEmerald.copy(alpha = 0.16f)) {
                Text(
                    "🔥 العادات اليومية ($todayPct%)",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        LinearProgressIndicator(progress = { todayPct / 100f }, modifier = Modifier.fillMaxWidth())

        Card(shape = RoundedCornerShape(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("عادة جديدة (مثلاً: قراءة 20 صفحة)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    val clean = newTitle.trim()
                    if (clean.isEmpty()) {
                        Toast.makeText(ctx, "أدخل اسم العادة", Toast.LENGTH_SHORT).show()
                    } else {
                        persist(listOf(HabitEntry("h_${System.currentTimeMillis()}", clean, "⭐")) + habits)
                        newTitle = ""
                    }
                }) { Text("➕") }
            }
        }

        habits.forEach { habit ->
            val stats = remember(habit, today) { HabitTrackerEngine.computeStats(habit, today) }
            val last7 = remember(habit, today) { HabitTrackerEngine.last7DaysHistory(habit, today) }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (stats.checkedToday) PrivaEmerald.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${habit.emoji} ${habit.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "السلسلة الحالية: ${stats.currentStreak} يوم • الأفضل: ${stats.bestStreak} • الإجمالي: ${stats.totalDays}",
                                style = MaterialTheme.typography.labelSmall,
                                color = PrivaCyan
                            )
                        }
                        OutlinedButton(onClick = { persist(habits.filterNot { it.id == habit.id }) }) { Text("🗑️") }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            last7.forEach { (_, checked) ->
                                Surface(
                                    shape = CircleShape,
                                    color = if (checked) PrivaEmerald else MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(if (checked) "✓" else "·", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        Button(onClick = {
                            persist(habits.map { if (it.id == habit.id) HabitTrackerEngine.toggleDay(it, today) else it })
                        }) {
                            Text(if (stats.checkedToday) "✅ تم اليوم" else "⬜ أنجزتها اليوم")
                        }
                    }
                }
            }
        }
    }
}
