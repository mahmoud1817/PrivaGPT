package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ai.provider.HybridRouteExplanation
import com.privagpt.mobile.ui.theme.tr

@Composable
internal fun HybridRouteBadge(explanation: HybridRouteExplanation, modifier: Modifier = Modifier) {
    val label = when (explanation) {
        HybridRouteExplanation.DEVICE_FOR_TOOL_PLANNING ->
            tr("على الجهاز: تخطيط الأدوات محلي في الوضع الهجين", "On-device: Hybrid plans tools locally")
        HybridRouteExplanation.DEVICE_FOR_PRIVACY ->
            tr("على الجهاز فقط: سياق خاص", "On-device only: private context")
        HybridRouteExplanation.DEVICE_FOR_LOCAL_ONLY ->
            tr("على الجهاز: وضع محلي فقط مفعّل", "On-device: local-only mode is on")
        HybridRouteExplanation.DEVICE_BY_PREFERENCE ->
            tr("على الجهاز: النموذج المحلي مناسب للطلب", "On-device: the local model fits this request")
        HybridRouteExplanation.DEVICE_NO_PROVIDER ->
            tr("على الجهاز: لا يوجد مزوّد سحابي متاح", "On-device: no cloud provider available")
        HybridRouteExplanation.CLOUD_NO_LOCAL_MODEL ->
            tr("السحابة: لا يوجد نموذج محلي مختار", "Cloud: no on-device model selected")
        HybridRouteExplanation.CLOUD_ABOVE_LOCAL_BUDGET ->
            tr("السحابة: يتجاوز حجم الطلب حد التشغيل المحلي في الوضع الهجين",
               "Cloud: request exceeds Hybrid's local processing limit")
        HybridRouteExplanation.BLOCKED_TOOL_PLANNING ->
            tr("لم يُرسل: تخطيط الأدوات يحتاج نموذجًا محليًا", "Not sent: tool planning needs a local model")
        HybridRouteExplanation.BLOCKED_PRIVATE ->
            tr("لم يُرسل: السياق الخاص يحتاج نموذجًا محليًا", "Not sent: private context needs a local model")
        HybridRouteExplanation.BLOCKED_LOCAL_ONLY ->
            tr("لم يُرسل: اختر نموذجًا محليًا", "Not sent: select a local model")
        HybridRouteExplanation.BLOCKED_IMAGE ->
            tr("لم تُرسل الصورة: راجع وجهتها أولًا", "Image not sent: review its destination first")
        HybridRouteExplanation.BLOCKED_RETRY ->
            tr("لم يُكرر الطلب: المسار السابق غير متاح", "Not retried: the previous route is unavailable")
        HybridRouteExplanation.UNCONFIGURED ->
            tr("لم يُرسل: اختر نموذجًا أو مزوّدًا", "Not sent: select a model or provider")
    }
    Surface(modifier = modifier, shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}
