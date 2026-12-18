package com.privagpt.mobile.features.expenses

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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

private const val EXPENSE_PREFS = "privagpt_expenses"
private const val KEY_EXPENSE_ITEMS = "items_json"

@Composable
fun ExpenseTrackerScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(EXPENSE_PREFS, Context.MODE_PRIVATE) }
    var items by remember { mutableStateOf(ExpenseTrackerEngine.decodeList(prefs.getString(KEY_EXPENSE_ITEMS, null))) }
    var tab by remember { mutableIntStateOf(0) } // 0=Tracker, 1=Split Bill
    var quickInput by remember { mutableStateOf("") }

    // Split Bill states
    var billSub by remember { mutableStateOf("650") }
    var billTax by remember { mutableStateOf("14") }
    var billService by remember { mutableStateOf("12") }
    var billPeople by remember { mutableStateOf("4") }

    fun save(next: List<ExpenseItem>) {
        items = next
        prefs.edit().putString(KEY_EXPENSE_ITEMS, ExpenseTrackerEngine.encodeList(next)).apply()
    }

    val totalSpent = remember(items) { ExpenseTrackerEngine.totalAmount(items) }
    val catTotals = remember(items) { ExpenseTrackerEngine.summarizeByCategory(items) }
    val splitRes = remember(billSub, billTax, billService, billPeople) {
        ExpenseTrackerEngine.computeSplitBill(
            subtotal = billSub.toDoubleOrNull() ?: 0.0,
            taxPercent = billTax.toDoubleOrNull() ?: 0.0,
            servicePercent = billService.toDoubleOrNull() ?: 0.0,
            people = billPeople.toIntOrNull() ?: 1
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
                    "💳 المصاريف وتقسيم الفواتير",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("📒 دفتر المصاريف") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("🧮 تقسيم الفاتورة") })
        }

        if (tab == 1) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = billSub, onValueChange = { billSub = it }, label = { Text("قيمة الفاتورة الأساسية") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = billTax, onValueChange = { billTax = it }, label = { Text("الضريبة %") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = billService, onValueChange = { billService = it }, label = { Text("الخدمة %") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = billPeople, onValueChange = { billPeople = it }, label = { Text("عدد الأفراد") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    Surface(shape = RoundedCornerShape(14.dp), color = PrivaCyan.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("الإجمالي النهائي: ${splitRes.total}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("الضريبة: ${splitRes.taxAmount} • الخدمة: ${splitRes.serviceAmount}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                "نصيب الفرد الواحد (${splitRes.people}): ${splitRes.perPerson}",
                                style = MaterialTheme.typography.titleLarge,
                                color = PrivaEmerald,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        } else {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quickInput,
                        onValueChange = { quickInput = it },
                        label = { Text("اكتب بطريقتك: مثلاً \"قهوة 85\" أو \"Uber 140 EGP\"") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val parsed = ExpenseTrackerEngine.parseQuickExpense(quickInput, System.currentTimeMillis())
                                if (parsed == null) {
                                    Toast.makeText(ctx, "أضف رقماً مع الوصف مثلاً: غداء 180", Toast.LENGTH_SHORT).show()
                                } else {
                                    save(listOf(parsed) + items)
                                    quickInput = ""
                                }
                            }
                        ) { Text("➕ تسجيل مصروف") }

                        OutlinedButton(
                            enabled = items.isNotEmpty(),
                            onClick = { save(emptyList()) }
                        ) { Text("مسح") }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PrivaEmerald.copy(alpha = 0.12f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "الإجمالي المسجّل: $totalSpent (${items.size} عمليات)",
                        style = MaterialTheme.typography.titleMedium,
                        color = PrivaEmerald,
                        fontWeight = FontWeight.Bold
                    )
                    catTotals.forEach { (cat, sum) ->
                        Text("${cat.emoji} ${cat.labelAr}: $sum", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            items.forEach { exp ->
                Card(shape = RoundedCornerShape(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${exp.category.emoji} ${exp.title}",
                                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                                fontWeight = FontWeight.Bold
                            )
                            Text(exp.category.labelAr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${exp.amount} ${exp.currency}",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = FontFamily.Monospace,
                                color = PrivaCyan,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedButton(onClick = { save(items.filterNot { it.id == exp.id }) }) {
                                Text("🗑️")
                            }
                        }
                    }
                }
            }
        }
    }
}
