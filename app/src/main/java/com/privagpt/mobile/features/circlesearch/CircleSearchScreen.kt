package com.privagpt.mobile.features.circlesearch

import com.privagpt.mobile.ui.theme.PrivaIcons
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.R
import com.privagpt.mobile.features.screentranslate.ScreenTranslatorEngine
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald

@Composable
fun CircleSearchScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val running by CircleToSearchOverlayService.isRunning.collectAsState()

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
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = PrivaCyan.copy(alpha = 0.16f)
            ) {
                Text(
                    text = if (running) "Overlay active" else "Circle search",
                    style = MaterialTheme.typography.labelMedium,
                    color = PrivaCyan,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Text("دائرة البحث الذكي (Circle to Search)", style = MaterialTheme.typography.titleLarge)

        Button(
            modifier = Modifier.fillMaxWidth(),
            colors = if (running) ButtonDefaults.buttonColors(containerColor = PrivaCrimson) else ButtonDefaults.buttonColors(),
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
            Text(if (running) "إغلاق شاشة دائرة البحث" else "تشغيل دائرة البحث فوق التطبيقات")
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

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("استخدام دائرة البحث خارج التطبيق", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = "1. اضغط على الفقاعة بعد فتح الشاشة المطلوبة، أو استدعِ «Circle Search» من الإعدادات السريعة للتحديد مباشرة. يحتاج التحديد البصري خدمة إمكانية الوصول.\n" +
                        "2. ارسم حول الجزء المطلوب على الشاشة كاملة؛ خيارات البحث تظهر بعد ما تخلص الرسم. زر «ارسم من جديد» يخفيها.\n" +
                        "3. يُفتح تطبيق Google أو Bing إذا أمكنه استقبال الاستعلام؛ وإلا يُفتح الرابط في المتصفح. اسأل النموذج عن النص أو الصورة كلًّا على حدة؛ يقتصر إرفاق الصورة على القصاصة المعروضة.",
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                )
            }
        }

        val sampleNodes = ScreenTranslatorEngine.buildDemoForeignSnapshot().nodes
        val sampleBox = CircleSearchEngine.computeLassoBounds(
            listOf(LassoPoint(200f, 350f), LassoPoint(800f, 650f)),
            1080,
            2400
        )!!
        val matched = CircleSearchEngine.summarizeCircledContent(
            CircleSearchEngine.extractNodesInBounds(ScreenTranslatorEngine.buildDemoForeignSnapshot(), sampleBox)
        )
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("⚡ تجربة محاكاة فورية للاستخراج:", style = MaterialTheme.typography.labelMedium, color = PrivaEmerald)
                Text(matched.combinedText, style = MaterialTheme.typography.bodySmall)
                if (matched.prices.isNotEmpty()) {
                    Text("الأسعار المكتشفة: ${matched.prices.joinToString()}", style = MaterialTheme.typography.labelSmall, color = PrivaCyan)
                }
            }
        }
    }
}
