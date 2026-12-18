package com.privagpt.mobile.features.appinspector

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppInspectorScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var allApps by remember { mutableStateOf<List<InspectedAppSummary>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<PrivacyCapTag?>(null) }
    var highRiskOnly by remember { mutableStateOf(false) }
    var includeSystem by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        allApps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val pkgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            }
            pkgs.mapNotNull { info ->
                val appInfo = info.applicationInfo ?: return@mapNotNull null
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(info.packageName)
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val perms = info.requestedPermissions?.toList().orEmpty()
                AppInspectorEngine.scorePermissions(
                    packageName = info.packageName,
                    appLabel = label,
                    isSystemApp = isSystem,
                    requestedPermissions = perms
                )
            }
        }
        loading = false
    }

    val filtered = remember(allApps, search, selectedTag, highRiskOnly, includeSystem) {
        AppInspectorEngine.filterApps(allApps, search, selectedTag, highRiskOnly, includeSystem)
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
                    "فاحص الخصوصية (${filtered.size})",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("ابحث باسم التطبيق أو الحزمة (package)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = selectedTag == null && !highRiskOnly,
                onClick = { selectedTag = null; highRiskOnly = false },
                label = { Text("الكل") }
            )
            FilterChip(
                selected = highRiskOnly,
                onClick = { highRiskOnly = !highRiskOnly },
                label = { Text("🚨 عالي الخطورة فقط") }
            )
            FilterChip(
                selected = includeSystem,
                onClick = { includeSystem = !includeSystem },
                label = { Text("📱 تضمين النظام") }
            )
            PrivacyCapTag.entries.forEach { tag ->
                FilterChip(
                    selected = selectedTag == tag,
                    onClick = { selectedTag = if (selectedTag == tag) null else tag },
                    label = { Text(tag.labelAr) }
                )
            }
        }

        filtered.take(60).forEach { app ->
            val bandColor = when (app.riskBand) {
                RiskBand.HIGH -> PrivaCrimson
                RiskBand.MEDIUM -> PrivaAmber
                RiskBand.LOW -> PrivaEmerald
            }
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = bandColor.copy(alpha = 0.08f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.appLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(shape = RoundedCornerShape(999.dp), color = bandColor.copy(alpha = 0.16f)) {
                            Text(
                                "${app.riskScore}/100 • ${app.riskBand.labelAr}",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = bandColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (app.tags.isNotEmpty()) {
                        Text(
                            app.tags.joinToString(" • ") { it.labelAr },
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Text("لا يطلب صلاحيات مراقبة حساسة", style = MaterialTheme.typography.bodySmall, color = PrivaEmerald)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("إجمالي الأذونات: ${app.totalRequestedPermissions}", style = MaterialTheme.typography.labelSmall)
                        Button(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", app.packageName, null)
                                        )
                                    )
                                }
                            }
                        ) { Text("⚙️ مراجعة الصلاحيات") }
                    }
                }
            }
        }
    }
}
