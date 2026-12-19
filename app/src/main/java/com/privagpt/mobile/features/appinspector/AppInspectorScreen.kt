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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppInspectorScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val isAr = isArabicUi()
    val accent = themeCyan()
    var loading by remember { mutableStateOf(true) }
    var allApps by remember { mutableStateOf<List<InspectedAppSummary>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<PrivacyCapTag?>(null) }
    var onlyWithGranted by remember { mutableStateOf(false) }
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
                AppInspectorEngine.inspectPermissions(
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

    val filtered = remember(allApps, search, selectedTag, onlyWithGranted, includeSystem) {
        AppInspectorEngine.filterApps(
            apps = allApps,
            query = search,
            requiredTag = selectedTag,
            onlyWithGrantedCapabilities = onlyWithGranted,
            includeSystem = includeSystem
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
            Surface(shape = RoundedCornerShape(999.dp), color = accent.copy(alpha = 0.14f)) {
                Text(
                    tr("فاحص الصلاحيات (${filtered.size})", "Permission Inspector (${filtered.size})"),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Text(
            tr(
                "يعرض الصلاحيات الممنوحة فعلياً (GRANTED) لكل تطبيق بصورة واضحة ومحايدة. اختر أي إذن أدناه لتصفية التطبيقات التي تملكه.",
                "Lists only the permissions actually GRANTED to each app in a clean, neutral view. Pick any permission below to filter matching apps."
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
                selected = selectedTag == null && !onlyWithGranted,
                onClick = { selectedTag = null; onlyWithGranted = false },
                label = { Text(tr("الكل", "All")) }
            )
            FilterChip(
                selected = onlyWithGranted,
                onClick = { onlyWithGranted = !onlyWithGranted },
                label = { Text(tr("لديها صلاحيات ممنوحة", "With granted permissions")) }
            )
            FilterChip(
                selected = includeSystem,
                onClick = { includeSystem = !includeSystem },
                label = { Text(tr("تضمين تطبيقات النظام", "Include system apps")) }
            )
            PrivacyCapTag.entries.forEach { tag ->
                FilterChip(
                    selected = selectedTag == tag,
                    onClick = { selectedTag = if (selectedTag == tag) null else tag },
                    label = { Text(tag.localizedLabel(isAr)) }
                )
            }
        }

        filtered.take(80).forEach { app ->
            Card(
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().themeCardBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                AppInspectorEngine.formatGrantedCountLabel(app.grantedTags.size, isAr),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (app.grantedTags.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            app.grantedTags.forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = tag.localizedLabel(isAr),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            tr("لا يملك صلاحيات وصول ممنوحة في الفئات الرئيسية.", "No main access permissions granted."),
                            style = MaterialTheme.typography.bodySmall,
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
                                "إجمالي أذونات النظام الممنوحة: ${app.totalGrantedPermissions}",
                                "Total granted OS permissions: ${app.totalGrantedPermissions}"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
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
                        ) { Text(tr("مراجعة الصلاحيات", "Manage Permissions")) }
                    }
                }
            }
        }
    }
}
