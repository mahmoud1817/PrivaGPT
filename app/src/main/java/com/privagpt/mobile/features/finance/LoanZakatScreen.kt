package com.privagpt.mobile.features.finance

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
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

@Composable
fun LoanZakatScreen(onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) } // 0=Zakat, 1=Loan, 2=Savings

    // Zakat states
    var cash by remember { mutableStateOf("250000") }
    var goldGrams by remember { mutableStateOf("50") }
    var goldKarat by remember { mutableIntStateOf(21) }
    var gold24Price by remember { mutableStateOf("4250") }
    var debts by remember { mutableStateOf("0") }

    // Loan states
    var principal by remember { mutableStateOf("200000") }
    var annualRate by remember { mutableStateOf("18") }
    var loanMonths by remember { mutableStateOf("36") }

    // Savings states
    var saveInit by remember { mutableStateOf("50000") }
    var saveMonthly by remember { mutableStateOf("3000") }
    var saveRate by remember { mutableStateOf("16") }
    var saveYears by remember { mutableStateOf("5") }

    val zakat = remember(cash, goldGrams, goldKarat, gold24Price, debts) {
        LoanZakatEngine.computeZakat(
            cashAndBank = cash.toDoubleOrNull() ?: 0.0,
            stocksOrTrade = 0.0,
            goldGrams = goldGrams.toDoubleOrNull() ?: 0.0,
            goldKarat = goldKarat,
            price24kPerGram = gold24Price.toDoubleOrNull() ?: 0.0,
            shortTermDebts = debts.toDoubleOrNull() ?: 0.0
        )
    }

    val loan = remember(principal, annualRate, loanMonths) {
        LoanZakatEngine.computeLoan(
            principal = principal.toDoubleOrNull() ?: 0.0,
            annualRatePct = annualRate.toDoubleOrNull() ?: 0.0,
            months = loanMonths.toIntOrNull() ?: 12
        )
    }

    val savings = remember(saveInit, saveMonthly, saveRate, saveYears) {
        LoanZakatEngine.computeCompoundSavings(
            initialDeposit = saveInit.toDoubleOrNull() ?: 0.0,
            monthlyAddition = saveMonthly.toDoubleOrNull() ?: 0.0,
            annualReturnPct = saveRate.toDoubleOrNull() ?: 0.0,
            years = saveYears.toIntOrNull() ?: 5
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
                    "🏦 الزكاة والأقساط والادخار",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("🕌 الزكاة والذهب") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("💳 الأقساط") })
            FilterChip(selected = tab == 2, onClick = { tab = 2 }, label = { Text("📈 الادخار") })
        }

        when (tab) {
            0 -> Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = cash, onValueChange = { cash = it }, label = { Text("النقد والمدخرات البنكية") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = goldGrams, onValueChange = { goldGrams = it }, label = { Text("الذهب (جرام)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = gold24Price, onValueChange = { gold24Price = it }, label = { Text("سعر جرام عيار 24") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(24, 21, 18).forEach { k ->
                            FilterChip(selected = goldKarat == k, onClick = { goldKarat = k }, label = { Text("عيار $k") })
                        }
                    }
                    OutlinedTextField(value = debts, onValueChange = { debts = it }, label = { Text("الديون المستحقة حالياً") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = (if (zakat.meetsNisab) PrivaEmerald else PrivaAmber).copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("النصاب (85 جم عيار 24): ${zakat.nisabValue}", style = MaterialTheme.typography.bodySmall)
                            Text("صافي الوعاء الزكوي: ${zakat.netZakatableWealth}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = if (zakat.meetsNisab) "الزكاة الواجبة (2.5%): ${zakat.zakatDue}"
                                else "أقل من النصاب حالياً — لا تجب الزكاة",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = FontFamily.Monospace,
                                color = if (zakat.meetsNisab) PrivaEmerald else PrivaAmber,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            1 -> Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = principal, onValueChange = { principal = it }, label = { Text("مبلغ التمويل / القسط") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = annualRate, onValueChange = { annualRate = it }, label = { Text("الفائدة السنوية %") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = loanMonths, onValueChange = { loanMonths = it }, label = { Text("الشهور") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Surface(shape = RoundedCornerShape(14.dp), color = PrivaCyan.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("القسط الشهري: ${loan.monthlyPayment}", style = MaterialTheme.typography.titleLarge, color = PrivaCyan, fontWeight = FontWeight.Bold)
                            Text("إجمالي السداد: ${loan.totalPayment} • الفوائد الكلية: ${loan.totalInterest}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            else -> Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = saveInit, onValueChange = { saveInit = it }, label = { Text("المبلغ الأولي") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = saveMonthly, onValueChange = { saveMonthly = it }, label = { Text("ادخار شهري") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = saveRate, onValueChange = { saveRate = it }, label = { Text("العائد السنوي %") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = saveYears, onValueChange = { saveYears = it }, label = { Text("السنوات") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Surface(shape = RoundedCornerShape(14.dp), color = PrivaEmerald.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("الرصيد المتوقع: ${savings.finalBalance}", style = MaterialTheme.typography.titleLarge, color = PrivaEmerald, fontWeight = FontWeight.Bold)
                            Text("المدفوع: ${savings.totalContributed} • العائد التراكمي: +${savings.interestEarned}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
