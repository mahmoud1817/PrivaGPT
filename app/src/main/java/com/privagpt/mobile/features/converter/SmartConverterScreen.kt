package com.privagpt.mobile.features.converter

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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

@Composable
fun SmartConverterScreen(onBack: () -> Unit) {
    var naturalQuery by remember { mutableStateOf("100 usd to egp") }
    var usdToEgp by remember { mutableStateOf("49.50") }
    var usdToSar by remember { mutableStateOf("3.75") }

    val customRates = remember(usdToEgp, usdToSar) {
        SmartConverterEngine.DEFAULT_CURRENCY_PER_USD.toMutableMap().apply {
            usdToEgp.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { put("EGP", it) }
            usdToSar.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { put("SAR", it) }
        }
    }

    val naturalRes = remember(naturalQuery, customRates) {
        SmartConverterEngine.evaluateQuery(naturalQuery, customRates)
    }

    var selectedCat by remember { mutableStateOf(ConverterCategory.CURRENCY) }
    val units = remember(selectedCat) { SmartConverterEngine.UNITS_BY_CATEGORY[selectedCat].orEmpty() }
    var fromUnit by remember(selectedCat) { mutableStateOf(units.firstOrNull()?.code ?: "USD") }
    var toUnit by remember(selectedCat) { mutableStateOf(units.getOrNull(1)?.code ?: "EGP") }
    var valueDraft by remember { mutableStateOf("100") }

    val convertedNum = remember(valueDraft, fromUnit, toUnit, customRates) {
        valueDraft.toDoubleOrNull()?.let { v ->
            SmartConverterEngine.convert(v, fromUnit, toUnit, customRates)
        }
    }

    // Discount & VAT calculator
    var origPrice by remember { mutableStateOf("1200") }
    var discPct by remember { mutableStateOf("15") }
    var vatPct by remember { mutableStateOf("14") }
    val vatRes = remember(origPrice, discPct, vatPct) {
        SmartConverterEngine.computeDiscountAndVat(
            origPrice.toDoubleOrNull() ?: 0.0,
            discPct.toDoubleOrNull() ?: 0.0,
            vatPct.toDoubleOrNull() ?: 0.0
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
                    "💱 المحول الذكي والعملات والضرائب",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("⚡ البحث الفوري الطبيعي (عربي / إنجليزي)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = naturalQuery,
                    onValueChange = { naturalQuery = it },
                    label = { Text("مثال: 100 usd to egp أو 37 c to f أو 2 feddan to sqm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PrivaEmerald.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = naturalRes?.formattedText ?: "اكتب الصيغة: [رقم] [وحدة] to/إلى [وحدة]",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        fontFamily = FontFamily.Monospace,
                        color = PrivaEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ConverterCategory.entries.forEach { cat ->
                FilterChip(selected = selectedCat == cat, onClick = { selectedCat = cat }, label = { Text(cat.labelAr) })
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = valueDraft,
                    onValueChange = { valueDraft = it },
                    label = { Text("القيمة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("من:", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    units.forEach { u ->
                        FilterChip(selected = fromUnit == u.code, onClick = { fromUnit = u.code }, label = { Text(u.label) })
                    }
                }
                Text("إلى:", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    units.forEach { u ->
                        FilterChip(selected = toUnit == u.code, onClick = { toUnit = u.code }, label = { Text(u.label) })
                    }
                }
                Surface(shape = RoundedCornerShape(12.dp), color = PrivaCyan.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = convertedNum?.let { "= ${SmartConverterEngine.formatNum(it)} $toUnit" } ?: "أدخل قيمة صحيحة",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = FontFamily.Monospace,
                        color = PrivaCyan,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (selectedCat == ConverterCategory.CURRENCY) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = usdToEgp, onValueChange = { usdToEgp = it }, label = { Text("سعر USD -> EGP") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = usdToSar, onValueChange = { usdToSar = it }, label = { Text("سعر USD -> SAR") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🏷️ حاسبة الخصم + الضريبة (VAT)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = origPrice, onValueChange = { origPrice = it }, label = { Text("السعر") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = discPct, onValueChange = { discPct = it }, label = { Text("خصم %") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = vatPct, onValueChange = { vatPct = it }, label = { Text("ضريبة %") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text(
                    "الخصم: -${vatRes.discountAmount} • بعد الخصم: ${vatRes.discountedPrice} • الضريبة: +${vatRes.vatAmount} • الصافي: ${vatRes.finalTotal}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = PrivaEmerald
                )
            }
        }
    }
}
