package com.privagpt.mobile.features.widgets

import androidx.compose.material3.Icon as ComposeIcon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.vector.ImageVector
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.sectionIcon
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.privagpt.mobile.R
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.assistanttrigger.ShortcutTargetAction
import com.privagpt.mobile.features.superhub.SuperToolActivity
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.tr

private data class WidgetSpecItem(
    val icon: ImageVector,
    val titleAr: String,
    val titleEn: String,
    val sizeLabel: String,
    val descAr: String,
    val previewLine: String,
    val providerClass: Class<*>
)

@Composable
fun WidgetsGalleryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val isAr = isArabicUi()
    fun choose(ar: String, en: String) = if (isAr) ar else en
    var showMoreShortcuts by remember { mutableStateOf(false) }
    val mgr = remember { AppWidgetManager.getInstance(ctx) }
    val pinSupported = remember {
        mgr.isRequestPinAppWidgetSupported
    }
    var refreshTick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(ctx) {
        refreshTick++
        onPauseOrDispose { }
    }

    val widgets = remember {
        listOf(
            WidgetSpecItem(
                icon = sectionIcon("SCREEN"),
                titleAr = "شريط المساعد الذكي والبحث",
                titleEn = "AI Search & Voice Bar",
                sizeLabel = "4×1",
                descAr = "اكتب سؤالك أو اضغط على الميكروفون لبدء الاستماع فورًا. تتوفر أيضًا اختصارات لدائرة البحث والترجمة وملفاتي.",
                previewLine = "اسأل PrivaGPT · صوت · دائرة البحث · ترجمة · ملفاتي",
                providerClass = PrivaSearchBarWidgetProvider::class.java
            ),
            WidgetSpecItem(
                icon = PrivaIcons.Dashboard,
                titleAr = "لوحة التحكم السريعة للخصائص",
                titleEn = "Flagship AI Command Deck",
                sizeLabel = "4×2",
                descAr = "اختصارات لدائرة البحث، والترجمة الحية، وترجمة الشاشة، وتبويب المساعد، وQR، وإعدادات الاختصارات.",
                previewLine = "دائرة البحث · ترجمة حية · ترجمة الشاشة · المساعد · QR · الاختصارات",
                providerClass = PrivaCommandDeckWidgetProvider::class.java
            ),
            WidgetSpecItem(
                icon = PrivaIcons.Memory,
                titleAr = "نبض النظام والبطارية",
                titleEn = "System Pulse & Engine",
                sizeLabel = "4×1",
                descAr = "يعرض الذاكرة المتاحة ونسبة شحن البطارية وحرارتها والنموذج النشط، مع خيارَي التحديث والتفريغ السريع.",
                previewLine = "الذاكرة المتاحة والإجمالية · حرارة البطارية · النموذج المحمّل",
                providerClass = PrivaSystemPulseWidgetProvider::class.java
            ),
            WidgetSpecItem(
                icon = PrivaIcons.EditNote,
                titleAr = "ملاحظة سريعة ولصق من الحافظة",
                titleEn = "Quick Note & Clipboard Pin",
                sizeLabel = "3×2",
                descAr = "يعرض آخر عنصر منسوخ ويفتح التسجيل الصوتي، الحافظة، أو مسجل الأفكار السريعة بلمسة.",
                previewLine = "آخر نص منسوخ · تسجيل صوتي · حافظة · ملاحظة",
                providerClass = PrivaQuickNoteWidgetProvider::class.java
            ),
            WidgetSpecItem(
                icon = PrivaIcons.History,
                titleAr = "الملخص اليومي والتركيز",
                titleEn = "Daily Digest & Study Brief",
                sizeLabel = "4×2",
                descAr = "يعرض عدد التنبيهات الملتقطة وحالة المحرك مع اختصارات البطاقات التعليمية ومؤقت التركيز.",
                previewLine = "التنبيهات · بطاقات المذاكرة · مؤقت التركيز · التطبيقات",
                providerClass = PrivaDailyBriefWidgetProvider::class.java
            ),
            WidgetSpecItem(
                icon = PrivaIcons.Mic,
                titleAr = "الصوت والقراءة",
                titleEn = "Audio and reading",
                sizeLabel = "3×2",
                descAr = "افتح المذكرات للتسجيل أو استيراد ملف، أو انتقل إلى القارئ والمحادثة. يفتح زر المساعد نافذته دون تشغيل الميكروفون تلقائيًا.",
                previewLine = "مذكرة صوتية · قارئ صوتي · سؤال مكتوب · مساعد صوتي",
                providerClass = PrivaAudioScenarioWidgetProvider::class.java
            ),
            WidgetSpecItem(
                icon = PrivaIcons.Layers,
                titleAr = "الدراسة والتركيز",
                titleEn = "Study and focus",
                sizeLabel = "3×2",
                descAr = "تنقّل مباشرة بين مؤقت التركيز وبطاقات المذاكرة والمهام وتتبع العادات.",
                previewLine = "مؤقت التركيز · بطاقات المذاكرة · المهام · العادات",
                providerClass = PrivaStudyScenarioWidgetProvider::class.java
            ),
            WidgetSpecItem(
                icon = PrivaIcons.ContentCopy,
                titleAr = "الملفات والمستندات",
                titleEn = "Files and documents",
                sizeLabel = "3×2",
                descAr = "افتح ملفاتي أو أدوات PDF، ورموز QR، وتنسيق النص بمجرد اللمس.",
                previewLine = "ملفاتي · أدوات PDF · رموز QR · تنسيق النص",
                providerClass = PrivaDocumentsScenarioWidgetProvider::class.java
            )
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
            Button(
                onClick = {
                    WidgetDataHelper.refreshAllWidgets(ctx)
                    refreshTick++
                    Toast.makeText(ctx, choose("تم تحديث الأدوات المصغّرة المثبتة", "Installed widgets refreshed"), Toast.LENGTH_SHORT).show()
                }
            ) {
                Text(tr("تحديث الكل", "Refresh all"))
            }
        }

        Text(
            text = tr("الأدوات المصغّرة للشاشة الرئيسية (${widgets.size})", "Home screen widgets (${widgets.size})"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = tr(
                "ثبّت الأداة من هنا أو من قائمة الأدوات المصغّرة في الشاشة الرئيسية. بعد التثبيت اضغط مطولًا على الأداة واسحبها لتحريكها، أو اسحب مقابضها لتغيير الحجم إذا أظهرها المشغّل.",
                "Pin a widget here or use the launcher’s widget picker. Once placed, touch and hold to move it, or drag the resize handles if your launcher shows them."
            ),
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("اختصارات بزر واحد", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "ثبّت زرًا مستقلًا إذا لم تكن بحاجة إلى الأداة المصغّرة كاملةً. يفتح زر الميكروفون نافذة الاستماع، ويمكنك الضغط مطولًا على الميكروفون فيها.",
                    style = MaterialTheme.typography.bodySmall
                )
                val shortcuts = listOf(
                    Triple("priva_voice_home", "المساعد الصوتي", null),
                    Triple("priva_circle_home", "دائرة البحث", ShortcutTargetAction.CIRCLE_TO_SEARCH),
                    Triple("priva_translate_home", "ترجمة الشاشة", ShortcutTargetAction.SCREEN_TRANSLATE)
                )
                fun pinShortcut(id: String, label: String, launch: Intent) {
                    val manager = ctx.getSystemService(ShortcutManager::class.java)
                    val accepted = runCatching {
                        manager?.isRequestPinShortcutSupported == true &&
                            manager.requestPinShortcut(
                                ShortcutInfo.Builder(ctx, id)
                                    .setShortLabel(label)
                                    .setIcon(Icon.createWithResource(ctx, R.mipmap.ic_launcher))
                                    .setIntent(launch)
                                    .build(), null
                            )
                    }.getOrDefault(false)
                    Toast.makeText(
                        ctx,
                        if (accepted) choose("أكّد إضافة الاختصار على الشاشة الرئيسية", "Confirm adding the shortcut on your home screen")
                        else choose("لم يقبل مشغّل الشاشة الرئيسية طلب الإضافة", "Your launcher did not accept the pin request"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                shortcuts.forEach { (id, label, action) ->
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val launch = if (action == null) AssistantPopupActivity.newSystemVoiceEntryIntent(ctx, autoStartVoice = true)
                            else Intent(ctx, SuperToolActivity::class.java).apply {
                                this.action = Intent.ACTION_VIEW
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                putExtra(SuperToolActivity.EXTRA_DISPATCH_SHORTCUT, action.name)
                            }
                            pinShortcut(id, label, launch)
                        }
                    ) { Text(label) }
                }
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showMoreShortcuts = !showMoreShortcuts }
                ) {
                    Text(if (showMoreShortcuts) tr("إخفاء الاختصارات الإضافية", "Hide more shortcuts")
                         else tr("المزيد من الاختصارات", "More shortcuts"))
                }
                if (showMoreShortcuts) {
                    val labels = com.privagpt.mobile.ui.theme.AppLocale.localizedContext(ctx)
                    ScenarioAction.entries.filter { it != ScenarioAction.VOICE }.forEach { item ->
                        val label = labels.getString(item.label)
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { pinShortcut("priva_scenario_" + item.name, label, item.intent(ctx)) }
                        ) { Text(label) }
                    }
                }

            }
        }

        widgets.forEach { item ->
            val pinnedCount = remember(refreshTick) {
                runCatching {
                    mgr.getAppWidgetIds(ComponentName(ctx, item.providerClass)).size
                }.getOrDefault(0)
            }
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ComposeIcon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAr) item.titleAr else item.titleEn,
                                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = tr("المقاس المقترح: ${item.sizeLabel}", "Suggested size: ${item.sizeLabel}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = PrivaCyan
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (pinnedCount > 0) PrivaEmerald.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = if (pinnedCount > 0) tr("مثبّت ($pinnedCount)", "Pinned ($pinnedCount)") else tr("متاح", "Available"),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (pinnedCount > 0) PrivaEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = item.descAr,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = item.previewLine,
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content)
                        )
                    }

                    FilledTonalButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (pinSupported) {
                                val ok = runCatching {
                                    mgr.requestPinAppWidget(ComponentName(ctx, item.providerClass), null, null)
                                }.getOrDefault(false)
                                if (ok) {
                                    refreshTick++
                                    Toast.makeText(ctx, "اختر إضافة الأداة المصغّرة إلى الشاشة الرئيسية", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(ctx, choose("لم يقبل المشغّل الإضافة. استخدم قائمة الأدوات المصغّرة", "Pinning was unavailable. Use the launcher’s widget picker"), Toast.LENGTH_LONG).show()
                                }
                            } else {
                                Toast.makeText(ctx, choose("اضغط مطولًا على الشاشة الرئيسية واختر الأدوات المصغّرة ثم PrivaGPT", "Touch and hold the home screen, then choose Widgets and PrivaGPT"), Toast.LENGTH_LONG).show()
                            }
                        }
                    ) {
                        Text(tr("تثبيت على الشاشة الرئيسية", "Pin to home screen"))
                    }
                }
            }
        }
    }
}
