package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ai.common.generationBlock
import com.privagpt.mobile.ai.provider.ProviderErrorClassifier
import com.privagpt.mobile.ai.local.CuratedModelCatalog
import com.privagpt.mobile.ai.local.ModelFit
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.features.chat.cloudChatReady
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.tr

/** General assistant configuration, not a claim that every feature uses this model. */
@Composable
internal fun ModelStatusBar(vm: PrivaViewModel, onManage: () -> Unit, modifier: Modifier = Modifier) {
    val config by vm.engineConfig.collectAsState()
    val runtime by vm.localRuntimeState.collectAsState()
    val chatBusy by vm.isChatStreaming.collectAsState()
    val agentBusy by vm.isAgentBusy.collectAsState()
    val hardwareProfile by vm.hardwareProfile.collectAsState()
    val localOnlyFlag by PrivacyFirewall.enabled.collectAsState()
    val localOnly = localOnlyFlag || PrivacyFirewall.isBlocked()
    val localRoute = config.activeMode == PreferredAiMode.LOCAL_GGUF || config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD
    val hybrid = config.activeMode == PreferredAiMode.HYBRID_LOCAL_CLOUD
    val path = config.selectedLocalModelPath
    val localInfo = runtime.discoveredModels.firstOrNull { it.pathOrUri == path }
    val incompatible = localInfo?.let(::generationBlock) != null
    val loaded = path.isNotBlank() && runtime.loadedModelPath == path && !incompatible
    val localName = localInfo?.displayName
        ?: runtime.loadedModelName.takeIf { loaded && it.isNotBlank() }
        ?: path.takeUnless { it.startsWith("content://") }?.substringAfterLast('/')
        ?: tr("نموذج على الجهاز", "On-device model")
    val origin = EndpointOriginPolicy.normalizeOrigin(config.baseUrl)
    val cloud = cloudChatReady(origin.isNotBlank(), origin in config.configuredOrigins, config.apiModel,
        ProviderErrorClassifier.isLocalOrLanUrl(config.baseUrl))
    val localApplicable = localRoute && (path.isNotBlank() || !hybrid || !cloud)
    val selected = when {
        localApplicable -> localName.takeIf { path.isNotBlank() && !incompatible }.orEmpty()
        cloud -> config.apiModel
        else -> ""
    }
    val cloudBlocked = !localApplicable && localOnly
    val healthy = if (localApplicable) loaded else selected.isNotBlank() && !cloudBlocked
    val wontFit = localInfo != null &&
        CuratedModelCatalog.evaluateFit(localInfo.sizeMb, hardwareProfile) == ModelFit.WONT_FIT && !cloudBlocked
    val baseStatus = when {
        localApplicable && incompatible -> tr("النموذج غير مناسب للمحادثة", "Not a chat model")
        localApplicable && runtime.isLoading -> tr("جارٍ تحميل نموذج على الجهاز", "Loading an on-device model")
        localApplicable && loaded -> tr("محلي • محمّل في الذاكرة", "Local • loaded in memory")
        localApplicable && path.isNotBlank() -> tr("محلي • مختار وغير محمّل", "Local • selected, not loaded")
        localApplicable -> tr("لم تختَر نموذجًا محليًا", "No local model selected")
        cloudBlocked -> tr("الوضع المحلي فقط نشط • السحابة محجوبة", "Local-only active • Cloud blocked")
        cloud -> tr("السحابة مضبوطة", "Cloud configured")
        else -> tr("النموذج السحابي غير مضبوط", "Cloud model not configured")
    }
    val status = if (hybrid) tr("هجين · ", "Hybrid · ") + baseStatus else baseStatus
    val canReload = localApplicable && path.isNotBlank() && !loaded && !incompatible
    val openLabel = tr("إدارة النماذج", "Manage models")
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                Modifier.weight(1f).clickable(onClickLabel = openLabel, role = Role.Button, onClick = onManage)
                    .padding(vertical = 5.dp, horizontal = 3.dp)
            ) {
                Text(selected.ifBlank { tr("إعداد النموذج", "Model setup") },
                    maxLines = if (selected.isBlank()) Int.MAX_VALUE else 2,
                    overflow = if (selected.isBlank()) TextOverflow.Clip else TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge)
                Text(status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (healthy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (canReload) {
                TextButton(
                    onClick = { if (wontFit) onManage() else vm.loadSelectedLocalModel() },
                    enabled = !runtime.isLoading && !chatBusy && !agentBusy,
                    contentPadding = PaddingValues(horizontal = 7.dp)
                ) { Text(tr("حمّل", "Load")) }
            }
            TextButton(onClick = onManage, contentPadding = PaddingValues(horizontal = 7.dp)) {
                Text(if (selected.isBlank()) tr("اختَر", "Choose") else tr("إدارة", "Manage"))
            }
        }
    }
}
