package com.privagpt.mobile.features.scisolver

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

@Composable
fun ScientificSolverScreen(onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) } // 0=Sci Eval, 1=Quadratic, 2=2x2 System
    var expr by remember { mutableStateOf("2*sin(30) + sqrt(144) - 5!") }
    var useDegrees by remember { mutableStateOf(true) }

    var qa by remember { mutableStateOf("1") }
    var qb by remember { mutableStateOf("-5") }
    var qc by remember { mutableStateOf("6") }

    var a1 by remember { mutableStateOf("2") }
    var b1 by remember { mutableStateOf("3") }
    var c1 by remember { mutableStateOf("13") }
    var a2 by remember { mutableStateOf("1") }
    var b2 by remember { mutableStateOf("-1") }
    var c2 by remember { mutableStateOf("-1") }

    val evalResult = remember(expr, useDegrees) {
        ScientificSolverEngine.evaluate(expr, useDegrees)
    }

    val quadSolution = remember(qa, qb, qc) {
        ScientificSolverEngine.solveQuadratic(
            qa.toDoubleOrNull() ?: 0.0,
            qb.toDoubleOrNull() ?: 0.0,
            qc.toDoubleOrNull() ?: 0.0
        )
    }

    val sysSolution = remember(a1, b1, c1, a2, b2, c2) {
        ScientificSolverEngine.solveLinear2x2(
            a1.toDoubleOrNull() ?: 0.0,
            b1.toDoubleOrNull() ?: 0.0,
            c1.toDoubleOrNull() ?: 0.0,
            a2.toDoubleOrNull() ?: 0.0,
            b2.toDoubleOrNull() ?: 0.0,
            c2.toDoubleOrNull() ?: 0.0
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
            Surface(shape = RoundedCornerShape(999.dp), color = PrivaCyan.copy(alpha = 0.16f)) {
                Text(
                    "🧮 الآلة العلمية وحلّال المعادلات",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("𝑓(x) آلة علمية") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("ax²+bx+c=0") })
            FilterChip(selected = tab == 2, onClick = { tab = 2 }, label = { Text("نظام 2×2") })
        }

        when (tab) {
            0 -> Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = useDegrees, onClick = { useDegrees = true }, label = { Text("DEG (°)") })
                        FilterChip(selected = !useDegrees, onClick = { useDegrees = false }, label = { Text("RAD (π)") })
                    }
                    OutlinedTextField(
                        value = expr,
                        onValueChange = { expr = it },
                        label = { Text("المعادلة (sin, cos, tan, sqrt, ln, log, ^, !, pi)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("sin(", "cos(", "tan(", "sqrt(", "log(", "ln(", "pi", "^", "!", "(", ")").forEach { tok ->
                            AssistChip(onClick = { expr += tok }, label = { Text(tok, fontFamily = FontFamily.Monospace) })
                        }
                    }
                    Surface(shape = RoundedCornerShape(14.dp), color = PrivaEmerald.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = evalResult.fold(
                                onSuccess = { "= ${ScientificSolverEngine.formatValue(it)}" },
                                onFailure = { "⚠️ ${it.message}" }
                            ),
                            modifier = Modifier.padding(14.dp),
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = FontFamily.Monospace,
                            color = PrivaEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Button(modifier = Modifier.fillMaxWidth(), onClick = { expr = "" }) {
                        Text("مسح المعادلة")
                    }
                }
            }

            1 -> Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("حل المعادلة التربيعية: ax² + bx + c = 0", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = qa, onValueChange = { qa = it }, label = { Text("a") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = qb, onValueChange = { qb = it }, label = { Text("b") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = qc, onValueChange = { qc = it }, label = { Text("c") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Surface(shape = RoundedCornerShape(14.dp), color = PrivaCyan.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Text(quadSolution.summaryAr, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = PrivaCyan)
                    }
                }
            }

            else -> Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("حل معادلتين خطيتين (قاعدة كرامر):", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = a1, onValueChange = { a1 = it }, label = { Text("a₁ x") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = b1, onValueChange = { b1 = it }, label = { Text("b₁ y") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = c1, onValueChange = { c1 = it }, label = { Text("= c₁") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = a2, onValueChange = { a2 = it }, label = { Text("a₂ x") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = b2, onValueChange = { b2 = it }, label = { Text("b₂ y") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = c2, onValueChange = { c2 = it }, label = { Text("= c₂") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Surface(shape = RoundedCornerShape(14.dp), color = PrivaEmerald.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Text(sysSolution.summaryAr, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = PrivaEmerald)
                    }
                }
            }
        }
    }
}
