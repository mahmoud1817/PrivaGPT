package com.privagpt.mobile.features.appinspector

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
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
import com.privagpt.mobile.ui.theme.tr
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
                val flags = info.requestedPermissionsFlags
                val granted = buildList {
                    perms.forEachIndexed { idx, perm ->
                        val isGranted = flags != null && idx < flags.size &&
                            (flags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                        if (isGranted) add(perm)
                    }
                }
                AppInspectorEngine.scorePermissions(
                    packageName = info.packageName,
                    appLabel = label,
                    isSystemApp = isSystem,
                    requestedPermissions = perms,
                    grantedPermissions = granted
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
                    tr("فاحص الصلاحيات (${filtered.size})", "Permission Inspector (${filtered.size})"),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Text(
            tr(
                "التقييم واللون الأحمر مبنيان على الصلاحيات الممنوحة فعلياً (GRANTED) فقط — الصلاحيات المرفوضة لا ترفع الخطورة.",
                "Risk score and red alerts are calibrated strictly on actually GRANTED permissions — denied requests do not raise risk."
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text(tr("ابحث باسم التطبيق أو الحزمة (package)", "Search app name or package")) },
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
                label = { Text(tr("الكل", "All")) }
            )
            FilterChip(
                selected = highRiskOnly,
                onClick = { highRiskOnly = !highRiskOnly },
                label = { Text(tr("🚨 عالي الخطورة (70+)", "🚨 High Risk (70+)")) }
            )
            FilterChip(
                selected = includeSystem,
                onClick = { includeSystem = !includeSystem },
                label = { Text(tr("📱 تضمين النظام", "📱 Include System")) }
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

                    if (app.grantedTags.isNotEmpty()) {
                        Text(
                            tr("ممنوحة فعلياً: ", "Granted: ") + app.grantedTags.joinToString(" • ") { it.labelAr },
                            style = MaterialTheme.typography.bodySmall,
                            color = bandColor,
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        Text(
                            tr("لا توجد صلاحيات حساسة ممنوحة فعلياً ✓", "No sensitive permissions currently granted ✓"),
                            style = MaterialTheme.typography.bodySmall,
                            color = PrivaEmerald
                        )
                    }

                    if (app.deniedTags.isNotEmpty()) {
                        Text(
                            tr("مطلوبة غير ممنوحة: ", "Not granted: ") + app.deniedTags.joinToString(" • ") { it.labelAr },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr(
                                "الممنوحة: ${app.totalGrantedPermissions} من ${app.totalRequestedPermissions}",
                                "Granted: ${app.totalGrantedPermissions} of ${app.totalRequestedPermissions}"
                            ),
                            style = MaterialTheme.typography.labelSmall
                        )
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
                        ) { Text(tr("⚙️ مراجعة الصلاحيات", "⚙️ Manage")) }
                    }
                }
            }
        }
    }
}
