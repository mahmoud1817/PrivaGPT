package com.privagpt.mobile.features.gpacalc

import android.content.Context
import android.widget.Toast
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

private const val GPA_PREFS = "privagpt_gpa"
private const val KEY_COURSES = "courses_json"

@Composable
fun GpaCalculatorScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(GPA_PREFS, Context.MODE_PRIVATE) }
    var courses by remember {
        mutableStateOf(
            GpaCalculatorEngine.decodeCourses(prefs.getString(KEY_COURSES, null)).ifEmpty {
                listOf(
                    CourseGradeEntry("c1", "Algorithms", 3.0, 91.0),
                    CourseGradeEntry("c2", "Operating Systems", 3.0, 86.0)
                )
            }
        )
    }
    var scale by remember { mutableStateOf(GpaScale.SCALE_4) }

    var courseName by remember { mutableStateOf("") }
    var courseCredits by remember { mutableStateOf("3") }
    var courseScore by remember { mutableStateOf("88") }

    var prevGpa by remember { mutableStateOf("3.4") }
    var prevCredits by remember { mutableStateOf("60") }

    var cwScore by remember { mutableStateOf("82") }
    var cwWeight by remember { mutableStateOf("40") }
    var targetGrade by remember { mutableStateOf("90") }

    fun persist(next: List<CourseGradeEntry>) {
        courses = next
        prefs.edit().putString(KEY_COURSES, GpaCalculatorEngine.encodeCourses(next)).apply()
    }

    val semSummary = remember(courses, scale) { GpaCalculatorEngine.computeSemester(courses, scale) }
    val cumulativeGpa = remember(prevGpa, prevCredits, semSummary) {
        GpaCalculatorEngine.computeCumulative(
            prevGpa.toDoubleOrNull() ?: 0.0,
            prevCredits.toDoubleOrNull() ?: 0.0,
            semSummary.gpaValue,
            semSummary.totalCredits
        )
    }
    val reqFinal = remember(cwScore, cwWeight, targetGrade) {
        GpaCalculatorEngine.requiredFinalExamPercent(
            cwScore.toDoubleOrNull() ?: 0.0,
            cwWeight.toDoubleOrNull() ?: 40.0,
            targetGrade.toDoubleOrNull() ?: 85.0
        )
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
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaEmerald.copy(alpha = 0.16f)) {
                Text(
                    "🎯 حاسبة المعدل والدرجات",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GpaScale.entries.forEach { sc ->
                FilterChip(selected = scale == sc, onClick = { scale = sc }, label = { Text("مقياس ${sc.label}") })
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = PrivaEmerald.copy(alpha = 0.14f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "المعدل الفصلي: ${semSummary.gpaValue} / ${scale.label} (${semSummary.overallLetter})",
                    style = MaterialTheme.typography.titleMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.Bold
                )
                Text("المتوسط: ${semSummary.averagePercent}% • الساعات: ${semSummary.totalCredits}", style = MaterialTheme.typography.bodySmall)
                Text("التراكمي بعد الفصل: $cumulativeGpa", style = MaterialTheme.typography.titleSmall, color = PrivaCyan)
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("➕ إضافة مادة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = courseName, onValueChange = { courseName = it }, label = { Text("اسم المادة") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = courseCredits, onValueChange = { courseCredits = it }, label = { Text("الساعات") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = courseScore, onValueChange = { courseScore = it }, label = { Text("الدرجة %") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Button(modifier = Modifier.fillMaxWidth(), onClick = {
                    val cr = courseCredits.toDoubleOrNull()
                    val sc = courseScore.toDoubleOrNull()
                    if (cr == null || cr <= 0 || sc == null) {
                        Toast.makeText(ctx, "تحقق من الساعات والدرجة", Toast.LENGTH_SHORT).show()
                    } else {
                        persist(courses + CourseGradeEntry("c_${System.currentTimeMillis()}", courseName.ifBlank { "مادة" }, cr, sc))
                        courseName = ""
                    }
                }) { Text("إضافة للمواد") }
            }
        }

        courses.forEach { c ->
            Card(shape = RoundedCornerShape(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${c.credits} ساعات • ${c.scorePercent}% (${GpaCalculatorEngine.letterForPercent(c.scorePercent)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = PrivaCyan
                        )
                    }
                    OutlinedButton(onClick = { persist(courses.filterNot { it.id == c.id }) }) { Text("🗑️") }
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("📈 حساب المعدل التراكمي مع الفصول السابقة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = prevGpa, onValueChange = { prevGpa = it }, label = { Text("المعدل السابق") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = prevCredits, onValueChange = { prevCredits = it }, label = { Text("الساعات السابقة") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🎓 كم تحتاج في امتحان الفاينل؟", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = cwScore, onValueChange = { cwScore = it }, label = { Text("أعمال السنة %") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = cwWeight, onValueChange = { cwWeight = it }, label = { Text("وزنها %") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = targetGrade, onValueChange = { targetGrade = it }, label = { Text("المستهدف %") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Surface(shape = RoundedCornerShape(12.dp), color = PrivaCyan.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                    val hint = when {
                        reqFinal == null -> "أدخل نسبة وزن صالحة"
                        reqFinal > 100.0 -> "تحتاج $reqFinal% في الفاينل (أعلى من 100%!)"
                        reqFinal <= 0.0 -> "مبروك! حققت الهدف بالفعل ($reqFinal%)"
                        else -> "المطلوب في الفاينل للوصول لـ $targetGrade%: $reqFinal%"
                    }
                    Text(hint, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace, color = PrivaCyan)
                }
            }
        }
    }
}
