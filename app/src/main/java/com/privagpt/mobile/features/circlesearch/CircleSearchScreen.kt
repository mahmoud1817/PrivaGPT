package com.privagpt.mobile.features.circlesearch

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.R
import com.privagpt.mobile.features.magicportal.FloatingSmartPortalRail
import com.privagpt.mobile.features.magicportal.MagicPortalScreen
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.tr

@Composable
fun CircleSearchScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val running by CircleToSearchOverlayService.isRunning.collectAsState()
    val a11yReady by PrivaAccessibilityService.isConnected.collectAsState()
    var tooltipEnabled by remember { mutableStateOf(FloatingSmartPortalRail.isEnabled(ctx)) }
    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Circle Search, 1 = Smart Portal

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolBackButton(onBack = onBack)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = PrivaCyan.copy(alpha = 0.16f)
            ) {
                Text(
                    text = if (running) tr("دائرة البحث نشطة", "Overlay active")
                    else tr("دائرة البحث والبوابة", "Circle & Portal"),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text(
            tr("دائرة البحث والبوابة الذكية", "Circle Search & Smart Portal"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                label = { Text(tr("⭕ دائرة البحث والـ Tooltip", "⭕ Circle & Tooltip")) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                label = { Text(tr("⚡ البوابة الذكية", "⚡ Smart Portal")) },
                modifier = Modifier.weight(1f)
            )
        }

        if (activeTab == 1) {
            MagicPortalScreen(
                onBack = null,
                compact = true
            )
            return
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                modifier = Modifier.fillMaxWidth(),
                colors = if (running) ButtonDefaults.buttonColors(containerColor = PrivaCrimson, contentColor = com.privagpt.mobile.ui.theme.onAccentColor(PrivaCrimson)) else ButtonDefaults.buttonColors(),
                onClick = {
                    if (running) {
                        CircleToSearchOverlayService.stop(ctx)
                    } else if (!Settings.canDrawOverlays(ctx)) {
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                        )
                    } else {
                        CircleToSearchOverlayService.start(ctx)
                    }
                }
            ) {
                Icon(if (running) PrivaIcons.Stop else PrivaIcons.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (running) tr("إغلاق شاشة دائرة البحث", "Stop Circle Search") else tr("تشغيل دائرة البحث فوق التطبيقات", "Start Circle to Search Overlay"))
            }

            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (Settings.canDrawOverlays(ctx)) {
                        CircleToSearchOverlayService.showBubble(ctx)
                    } else {
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                        )
                    }
                }
            ) {
                Text(stringResource(R.string.circle_bubble_show))
            }

            // Integrated Floating Tooltip (replaces hunting inside Android's ⋮ More menu)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = PrivaEmerald.copy(alpha = 0.11f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                border = BorderStroke(1.dp, PrivaEmerald.copy(alpha = 0.4f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("الشريط العائم فوق النص المحدد (Floating Tooltip)", "Instant Selection Floating Tooltip"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = PrivaEmerald
                            )
                            Text(
                                tr(
                                    "يظهر تلقائياً عند تحديد نص في التطبيقات غير الحساسة بأزرار: ترجمة • إعادة صياغة • تلخيص • اسأل AI (يتجاوز قائمة ⋮ More مع حظر تطبيقات البنوك وكلمات المرور).",
                                    "Appears automatically on text selection in non-sensitive apps with instant Translate • Rewrite • Summarize • Ask AI pills (bypasses ⋮ More while blocking banking/password fields)."
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = tooltipEnabled,
                            onCheckedChange = { enabled ->
                                tooltipEnabled = enabled
                                FloatingSmartPortalRail.setEnabled(ctx, enabled)
                            }
                        )
                    }
                    if (!a11yReady) {
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                            }
                        ) {
                            Text(tr("تفعيل خدمة إمكانية الوصول للـ Tooltip ودائرة البحث", "Enable Accessibility for Tooltip & Circle Search"))
                        }
                    }
                }
            }

            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        tr("طريقة الاستخدام المترابطة", "Unified Workflow"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tr(
                            "1. ارسم دائرة فوق أي جزء من الشاشة للاستخراج والترجمة أو سؤال AI عن القصاصة.\n" +
                                "2. حدّد أي نص في أي تطبيق غير حساس ليظهر الشريط العائم الفوري (ترجمة • إعادة صياغة • تلخيص • اسأل AI).\n" +
                                "3. افتح تبويب «البوابة الذكية» أعلاه لتوجيه الأرقام والروابط والعناوين وحفظ النصوص في ملفاتي.",
                            "1. Circle any on-screen area to extract text, translate, or ask AI about the cropped image.\n" +
                                "2. Select text in any non-sensitive app to get instant Translate • Rewrite • Summarize • Ask AI pills.\n" +
                                "3. Switch to the Smart Portal tab above to route numbers, links, addresses, or save clips to My Files."
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                    )
                }
            }
        }
    }
}
