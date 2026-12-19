package com.privagpt.mobile.ui.screens

import androidx.compose.material.icons.filled.Search
import com.privagpt.mobile.ai.common.ModelRole

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import android.os.Build
import com.privagpt.mobile.core.privacy.PrivacyFirewall
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.R
import com.privagpt.mobile.BuildConfig
import com.privagpt.mobile.features.chat.ChatErrorFormatter
import com.privagpt.mobile.ui.FilesQaMode
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.AuroraPulse
import com.privagpt.mobile.ui.theme.LocalThemeSpec
import com.privagpt.mobile.ui.theme.LocalReducedMotion
import com.privagpt.mobile.ui.theme.PrivaIcons
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr
import com.privagpt.mobile.ui.theme.formatBadge

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesQaScreen(
    vm: PrivaViewModel,
    onOpenEngineSettings: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val isAr = isArabicUi()
    val cyan = themeCyan()
    val emerald = themeEmerald()
    val amber = themeAmber()
    val themeSpec = LocalThemeSpec.current

    val ragDocs by vm.ragDocuments.collectAsState()
    val qaState by vm.filesQaState.collectAsState()
    val localOnly by PrivacyFirewall.enabled.collectAsState()
    val runtime by vm.localRuntimeState.collectAsState()
    val engine by vm.engineConfig.collectAsState()
    var showLocalPicker by rememberSaveable { mutableStateOf(false) }

    var questionDraft by rememberSaveable { mutableStateOf("") }
    var showNoteDialog by remember { mutableStateOf(false) }
    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }
    var sourcesExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(qaState.question, qaState.mode, qaState.selectedDocIds) {
        sourcesExpanded = false
    }

    val multiFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri -> vm.importRagTextUri(uri) }
    }

    val ocrPdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importScannedPdf)
    }
    val ocrModelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.take(2).forEach(vm::installOcrModel)
    }

    var showLibrary by rememberSaveable { mutableStateOf(false) }
    var deleteDocId by remember { mutableStateOf<Long?>(null) }
    val copiedToast = tr("تم النسخ", "Copied")

    fun copyText(text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("PrivaGPT Files Answer", text))
        Toast.makeText(ctx, copiedToast, Toast.LENGTH_SHORT).show()
    }

    if (showLocalPicker) {
        AlertDialog(
            onDismissRequest = { showLocalPicker = false },
            title = { Text(tr("اختيار النموذج المحلي", "Choose local model")) },
            text = {
                val models = runtime.discoveredModels.filter(ModelRole.FILES_QA::acceptsLocalModel)
                if (models.isEmpty()) {
                    Text(tr("لا يتوفر نموذج نصي محلي متوافق. استورد نموذج GGUF أو LiteRT-LM من محرك الذكاء.", "No compatible local text model. Import GGUF or LiteRT-LM in AI Engine."))
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(models, key = { it.pathOrUri }) { model ->
                            TextButton(onClick = {
                                vm.setLocalRoleModel(ModelRole.FILES_QA, model.pathOrUri)
                                showLocalPicker = false
                            }) { Text("${model.formatBadge()} · ${model.displayName}") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLocalPicker = false; onOpenEngineSettings() }) {
                    Text(tr("محرك الذكاء", "AI Engine"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLocalPicker = false }) { Text(tr("إغلاق", "Close")) }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Fixed labels get the full available width; controls wrap underneath.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.files_header),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = tr(
                    "البحث والسؤال من الملفات المحددة فقط (${ragDocs.size})",
                    "Search and ask only in selected files (${ragDocs.size} indexed)"
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedButton(
                    onClick = { multiFilePicker.launch(filesImportTypes()) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(PrivaIcons.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.import_label), style = MaterialTheme.typography.labelMedium)
                }
                Button(
                    onClick = { showNoteDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.note_label), style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // 3-Way Answering Mode Selector (Search | Offline AI | Online AI)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilesQaMode.entries.forEach { mode ->
                FilterChip(
                    selected = qaState.mode == mode,
                    onClick = { vm.setFilesQaMode(mode) },
                    leadingIcon = {
                        Icon(when (mode) {
                            FilesQaMode.INSTANT -> Icons.Default.Search
                            FilesQaMode.OFFLINE -> PrivaIcons.Memory
                            FilesQaMode.ONLINE -> PrivaIcons.AutoAwesome
                        }, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(mode.title(isAr)) }
                )
            }
        }

        if (qaState.mode != FilesQaMode.INSTANT) {
            val offline = qaState.mode == FilesQaMode.OFFLINE
            val filesPath = engine.localRoleModels[ModelRole.FILES_QA].orEmpty().ifBlank {
                engine.selectedLocalModelPath.ifBlank {
                    runtime.discoveredModels.firstOrNull(ModelRole.FILES_QA::acceptsLocalModel)?.pathOrUri.orEmpty()
                }
            }
            val filesCloud = engine.cloudRoleModels[ModelRole.FILES_QA].orEmpty().ifBlank { engine.apiModel }
            val modelLabel = if (offline) {
                runtime.discoveredModels.firstOrNull { it.pathOrUri == filesPath && ModelRole.FILES_QA.acceptsLocalModel(it) }
                    ?.let { "${it.formatBadge()} · ${it.displayName}" }
                    ?: filesPath.substringAfterLast('/').ifBlank { tr("لم يُختَر نموذج", "No model selected") }
            } else filesCloud.ifBlank { tr("لم يُضبط نموذج", "No model configured") }
            OutlinedButton(
                onClick = { if (offline) showLocalPicker = true else onOpenEngineSettings() },
                enabled = !qaState.isAnswering,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (offline) tr("النموذج المحلي: ", "Local model: ") + modelLabel
                else tr("النموذج السحابي: ", "Cloud model: ") + modelLabel)
            }
        }

        if (qaState.mode == FilesQaMode.OFFLINE && runtime.loadedModelPath == null && runtime.discoveredModels.none(ModelRole.FILES_QA::acceptsLocalModel)) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = amber.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr(
                            "لا يتوفر نموذج نصي محلي بعد. استخدم «بحث في النص» أو أضِف نموذجًا.",
                            "No local text model installed. Use Search or add a model."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenEngineSettings) {
                        Text(tr("المحرك", "Engine"))
                    }
                }
            }
        }

        if (BuildConfig.PRIVA_OFFLINE_OCR && android.os.Build.VERSION.SDK_INT >= 35) {
            Text(tr("القراءة الضوئية هنا محلية وتحتاج بيانات اللغة. الصفحات ذات النص القليل تُقرأ بالصورة أيضًا.",
                "OCR runs locally and requires language data. Pages with sparse text are also read as images."),
                style = MaterialTheme.typography.labelSmall)
            TextButton(enabled = !qaState.importingFiles, onClick = { ocrPdfPicker.launch(arrayOf("application/pdf")) }) {
                Text(tr("استيراد PDF بالقراءة الضوئية", "Import PDF with OCR"))
            }
            TextButton(enabled = !qaState.importingFiles, onClick = { ocrModelPicker.launch(arrayOf("*/*")) }) {
                Text(tr("إضافة نماذج القراءة الضوئية", "Add offline OCR models"))
            }
        }
        if (android.os.Build.VERSION.SDK_INT < 35) {
            Text(tr("استيراد PDF يتطلب أندرويد 15 أو أحدث. يمكنك استيراد TXT أو DOCX.",
                "PDF import requires Android 15 or later. You can import TXT or DOCX."),
                style = MaterialTheme.typography.labelSmall)
        }
        qaState.importStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (qaState.importingFiles) {
            TextButton(onClick = vm::cancelFileImport) {
                Text(tr("إيقاف الاستيراد", "Stop importing"))
            }
        }
        if (qaState.mode == FilesQaMode.ONLINE && localOnly) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    tr(
                        "الوضع المحلي فقط نشط؛ أوقفه من مركز الخصوصية أو اختر وضع عدم الاتصال/البحث.",
                        "Local-only mode is active; disable it in Privacy Center or use Offline / Search mode."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
        if (qaState.mode == FilesQaMode.ONLINE) {
            Text(
                tr(
                    "يرسل الذكاء السحابي سؤالك والمقاطع المطابقة فقط إلى المزوّد المضبوط.",
                    "Online AI sends your question and matching excerpts to your configured provider."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = amber
            )
        }
        if (qaState.selectedDocIds?.isEmpty() == true) {
            Text(
                tr("اختر ملفاً واحداً على الأقل أو اضغط «الكل» للبحث.", "Select a file or choose All to search."),
                style = MaterialTheme.typography.bodySmall
            )
        }

        // Indexed Files Scope Selector
        if (ragDocs.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .themeCardBorder()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.empty_files),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = tr(
                            "استورد TXT أو DOCX (حتى 4 MiB)، أو PDF نصيًا (أندرويد 15+، 16 MiB، 150 صفحة). البحث يعمل بدون إنترنت.",
                            "Import UTF-8 text or DOCX (4 MiB), or a text PDF (Android 15+, 16 MiB, 150 pages). Search runs offline."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(tr(
                        "جرّب ملفًا عربيًا تجريبيًا من دون نموذج أو مفتاح. ابحث عن موعد التسليم وافتح الفقرة. ثم ابحث عن مدة الضمان، وهي معلومة غير موجودة في الملف.",
                        "Try a sample file without a model or API key. Search for the deadline and open its paragraph. Then search for a warranty period; that fact isn't in the sample."
                    ), style = MaterialTheme.typography.bodySmall)
                    AssistChip(
                        enabled = !qaState.importingFiles,
                        onClick = {
                            vm.setFilesQaMode(FilesQaMode.INSTANT)
                            questionDraft = if (isAr) "موعد تسليم المشروع" else "project deadline"
                            vm.addRagNote(
                                title = if (isAr) "ملاحظات المشروع التجريبية.txt" else "Sample Meeting Notes.txt",
                                content = if (isAr) {
                                    "موعد تسليم المشروع: 15 ديسمبر 2026.\nحد الميزانية: 45,000 جنيه مصري.\nقائد الخلفية: أحمد.\nكود الاختبار: PRIVAGPT-2026."
                                } else {
                                    "Project deadline: December 15, 2026.\nBudget limit: 45,000 EGP.\nBackend lead: Ahmed.\nOffline test code: PRIVAGPT-2026."
                                }
                            )
                        },
                        label = { Text(tr("جرّب البحث المحلي", "Try local search")) }
                    )
                }
            }
        } else {
            val selection = qaState.selectedDocIds
            val scopeLabel = when {
                selection == null -> tr("كل الملفات (${ragDocs.size})", "All files (${ragDocs.size})")
                selection.size == 1 -> ragDocs.find { it.id in selection }?.title.orEmpty()
                else -> tr("ملفات محددة (${selection.size})", "Selected files (${selection.size})")
            }
            Card(onClick = { showLibrary = true }, modifier = Modifier.fillMaxWidth().themeCardBorder()) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(PrivaIcons.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(tr("مصادر الإجابة", "Answer sources"), style = MaterialTheme.typography.labelMedium)
                        Text(scopeLabel, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    Text(tr("اختيار", "Choose"), color = MaterialTheme.colorScheme.primary)
                }
            }
            if (showLibrary) {
                FileLibrarySheet(ragDocs, selection, onToggle = vm::toggleFileSelection, onAll = vm::selectAllFiles,
                    onPreview = { showLibrary = false; vm.openFilePreview(it) },
                    onDelete = { showLibrary = false; deleteDocId = it }, onDismiss = { showLibrary = false })
            }
        }

        // Question / Search Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = questionDraft,
                onValueChange = { questionDraft = it },
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                placeholder = { Text(stringResource(R.string.files_hint)) },
                maxLines = 4,
                trailingIcon = if (questionDraft.isNotEmpty() && !qaState.isAnswering) {
                    {
                        IconButton(
                            onClick = {
                                questionDraft = ""
                                vm.clearFilesQa()
                            }
                        ) {
                            Icon(Icons.Default.Close, contentDescription = tr("مسح", "Clear Question"))
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier.weight(1f)
            )
            if (qaState.isAnswering) {
                FilledIconButton(
                    onClick = { vm.stopFilesQa() },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(PrivaIcons.Stop, contentDescription = tr("إيقاف", "Stop"))
                }
            } else {
                FilledIconButton(
                    enabled = questionDraft.isNotBlank() && ragDocs.isNotEmpty() && qaState.selectedDocIds?.isEmpty() != true &&
                        !(qaState.mode == FilesQaMode.ONLINE && localOnly),
                    onClick = { vm.askFilesOnly(questionDraft) }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = tr("إرسال", "Ask Files"))
                }
            }
        }

        if (qaState.isAnswering) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        qaState.statusText?.let { status ->
            Text(
                text = status,
                style = MaterialTheme.typography.labelSmall,
                color = cyan
            )
        }

        if ((qaState.answerMode ?: qaState.mode) == FilesQaMode.INSTANT) {
            // Search mode: show clean direct matches once (no duplicate double cards!)
            if (qaState.grounded == false && qaState.answer.isNotBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .themeCardBorder()
                ) {
                    Text(
                        text = qaState.answer,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        color = amber,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else if (qaState.matchedChunks.isNotEmpty()) {
                // Only exact reassembled paragraphs are presented/copied as search text.
                val visibleHits = qaState.matchedChunks.filter { it.sourceParagraph == true }
                val legacyCount = qaState.matchedChunks.size - visibleHits.size
                val pageNumber = qaState.textBack.size + 1
                Text(
                    text = tr(
                        "الصفحة $pageNumber • ${visibleHits.size} فقرة كاملة",
                        "Page $pageNumber • ${visibleHits.size} complete paragraphs"
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = emerald
                )
                if (visibleHits.isNotEmpty()) {
                    TextButton(onClick = {
                        copyText(visibleHits.joinToString("\n\n") { "${it.docTitle}\n${it.content}" })
                    }) {
                        Icon(PrivaIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("نسخ فقرات الصفحة", "Copy page paragraphs"))
                    }
                }
                if (legacyCount > 0) {
                    Text(
                        tr(
                            "توجد نتائج من فهرس قديم ($legacyCount) لا يحفظ الفقرات كاملة. أعد استيراد الملفات الأصلية لعرضها دون اقتطاع.",
                            "$legacyCount matches were indexed as fragments. Re-import their original files to see complete paragraphs."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(qaState.matchedChunks.filter { it.sourceParagraph != true }.distinctBy { it.docId }
                        .joinToString("\n") { it.docTitle.ifBlank { "File #${it.docId}" } },
                        style = MaterialTheme.typography.labelMedium)
                    OutlinedButton(onClick = { multiFilePicker.launch(filesImportTypes()) }) {
                        Text(tr("استيراد الملفات الأصلية", "Import original files"))
                    }
                }
                visibleHits.forEach { hit ->
                    val label = hit.docTitle.ifBlank { "File #${hit.docId}" }
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .themeCardBorder()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "📄 $label",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cyan
                            )
                            sourceLocation(hit)?.let { location ->
                                TextButton(onClick = { vm.openFileSource(hit) }) { Text(location) }
                            }
                            SelectionContainer {
                                Text(
                                    text = hit.content,
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                                )
                            }
                        }
                    }
                }

            }
            if (qaState.textBack.isNotEmpty() || qaState.textPage?.next != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !qaState.isAnswering && qaState.textBack.isNotEmpty(),
                        onClick = { vm.moveFilesTextPage(forward = false) }
                    ) { Text(tr("السابق", "Previous")) }
                    OutlinedButton(
                        enabled = !qaState.isAnswering && qaState.textPage?.next != null,
                        onClick = { vm.moveFilesTextPage(forward = true) }
                    ) { Text(tr("التالي", "Next")) }
                }
            }
        } else {
            // AI Mode (Offline AI / Online AI): Answer-First Card, with sources collapsed by default!
            if (qaState.isAnswering || qaState.answer.isNotBlank()) {
                val badgeColor = when (qaState.grounded) {
                    false -> amber
                    true -> emerald
                    null -> cyan
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .themeCardBorder()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = buildString {
                                    append(
                                        when {
                                            qaState.isAnswering && qaState.answer.isBlank() ->
                                                tr("جارٍ صياغة الإجابة...", "Generating answer...")
                                            qaState.grounded == false ->
                                                tr("⚠️ لا توجد إجابة موثّقة في المقاطع المحددة", "⚠️ No verified answer from selected excerpts")
                                            qaState.grounded == true ->
                                                tr("اقتباس مطابق للمصدر", "Quote verified against source")
                                            else ->
                                                tr("نتيجة التحليل", "Answer status")
                                        }
                                    )
                                    if (qaState.latencyMs > 0L) append(" • ${qaState.latencyMs}ms")
                                },
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor
                            )
                            if (qaState.answer.isNotBlank()) {
                                TextButton(
                                    onClick = { copyText(qaState.answer) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(PrivaIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("نسخ", "Copy"), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        if (qaState.isAnswering && qaState.answer.isBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (themeSpec.hasAmbientMotion && !LocalReducedMotion.current) {
                                    AuroraPulse()
                                }
                                Text(
                                    text = tr(
                                        "جارٍ تحليل المقاطع المرجعية وصياغة الإجابة...",
                                        "Analyzing source passages and generating answer..."
                                    ),
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            SelectionContainer {
                                Text(
                                    text = qaState.answer,
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                                )
                            }
                        }

                        if (qaState.grounded == true && qaState.matchedChunks.size == 1) {
                            val evidence = qaState.matchedChunks.first()
                            sourceLocation(evidence)?.let { location ->
                                TextButton(onClick = { vm.openFileSource(evidence) }) {
                                    Text(tr("قراءة الفقرة كاملة", "Read full paragraph") + " · $location")
                                }
                            }
                        }

                        if (ChatErrorFormatter.isConfigurationError(qaState.answer)) {
                            OutlinedButton(
                                onClick = onOpenEngineSettings,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    tr("فتح إعدادات المحرك", "Open Engine Settings"),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }

            if (qaState.matchedChunks.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sourcesExpanded = !sourcesExpanded }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (sourcesExpanded) {
                                tr("▲ إخفاء مراجع الفقرات (${qaState.matchedChunks.size})", "▲ Hide Paragraph Sources (${qaState.matchedChunks.size})")
                            } else {
                                tr("📄 عرض مراجع الفقرات (${qaState.matchedChunks.size})", "📄 View Paragraph Sources (${qaState.matchedChunks.size})")
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = cyan
                        )
                    }
                }
                if (sourcesExpanded) {
                    qaState.matchedChunks.forEach { hit ->
                        val label = hit.docTitle.ifBlank { "File #${hit.docId}" }
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "📄 $label",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cyan
                                )
                                val location = sourceLocation(hit)
                                if (location != null) {
                                    TextButton(onClick = { vm.openFileSource(hit) }) {
                                        Text(tr("قراءة الفقرة كاملة", "Read full paragraph") + " · $location")
                                    }
                                } else {
                                    Text(tr("الفهرس القديم لا يحفظ هذه الفقرة كاملة.", "The older index doesn't contain the full paragraph."),
                                        style = MaterialTheme.typography.labelSmall)
                                    TextButton(onClick = { multiFilePicker.launch(filesImportTypes()) }) {
                                        Text(tr("استيراد الملف الأصلي", "Import original file"))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent Questions History Strip
        if (qaState.history.isNotEmpty()) {
            Text(
                text = tr("الأسئلة الأخيرة (${qaState.history.size})", "Recent Questions (${qaState.history.size})"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                qaState.history.forEach { item ->
                    AssistChip(
                        onClick = {
                            questionDraft = item.question
                            vm.loadFilesHistory(item)
                        },
                        leadingIcon = {
                            Icon(
                                PrivaIcons.History,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = {
                            val scope = item.scopeIds?.let { ids ->
                                ragDocs.filter { it.id in ids }.joinToString { it.title }
                            } ?: tr("كل الملفات", "All files")
                            Column(Modifier.widthIn(max = 230.dp).padding(vertical = 4.dp)) {
                                Text(
                                    item.question,
                                    style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${item.mode.title(isAr)} · $scope",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    deleteDocId?.let { id ->
        val document = ragDocs.firstOrNull { it.id == id }
        if (document != null) AlertDialog(
            onDismissRequest = { deleteDocId = null },
            title = { Text(tr("حذف الملف المفهرس؟", "Remove indexed file?")) },
            text = {
                Text(
                    tr(
                        "هل تريد إزالة «${document.title}» ومقاطعه المفهرسة من PrivaGPT؟",
                        "Remove ${document.title} and its indexed excerpts from PrivaGPT?"
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteRagDoc(id); deleteDocId = null }) {
                    Text(tr("حذف", "Remove"))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDocId = null }) {
                    Text(tr("إلغاء", "Cancel"))
                }
            }
        )
    }

    if (showNoteDialog) {
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text(tr("إضافة ملاحظة إلى الملفات", "Add Text Note to Files")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = noteTitle,
                        onValueChange = { noteTitle = it },
                        label = { Text(tr("العنوان (مثلاً: جدول العمل.txt)", "Title (e.g. Work Schedule.txt)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteBody,
                        onValueChange = { noteBody = it },
                        label = { Text(tr("المحتوى", "Content")) },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = noteBody.isNotBlank(),
                    onClick = {
                        vm.addRagNote(noteTitle.ifBlank { "Note ${ragDocs.size + 1}.txt" }, noteBody)
                        noteTitle = ""
                        noteBody = ""
                        showNoteDialog = false
                    }
                ) {
                    Text(tr("حفظ", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) {
                    Text(tr("إلغاء", "Cancel"))
                }
            }
        )
    }

    qaState.pendingOnlineDisclosureTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { vm.dismissFilesOnlineDisclosure() },
            title = { Text(tr("إرسال مقاطع من ملفاتك إلى السحابة؟", "Send file excerpts to the cloud?")) },
            text = {
                Text(
                    tr(
                        "سيُرسَل سؤالك والمقاطع المطابقة إلى ${target.origin} باستخدام النموذج ${target.model}.",
                        "Your question and matching excerpts will be sent to ${target.origin} using model ${target.model}."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.approveFilesOnlineDisclosure() }) { Text(tr("موافق وإرسال", "Approve & send")) }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissFilesOnlineDisclosure() }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    qaState.previewDocTitle?.let { docTitle ->
        val content = qaState.previewDocContent.orEmpty()
        AlertDialog(
            onDismissRequest = { vm.closeFilePreview() },
            title = {
                if (qaState.previewSource == null) {
                    Text(tr("معاينة الملف", "File preview"))
                } else {
                    Text(tr("الفقرة كاملة", "Full paragraph"))
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(docTitle, style = MaterialTheme.typography.labelLarge)
                    if (docTitle.endsWith(" [OCR]")) {
                        Text(tr("قد يختلف النص المستخرج آليًا عن الصفحة الأصلية.", "OCR text may differ from the original page."),
                            style = MaterialTheme.typography.labelSmall)
                    }
                    qaState.previewSource?.let { source ->
                        sourceLocation(source)?.let { location ->
                            Text(location, style = MaterialTheme.typography.labelLarge)
                        }
                        Text(tr("النص المفهرس", "Indexed text"), style = MaterialTheme.typography.labelSmall)
                    }
                    SelectionContainer {
                        Text(
                            text = content,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { copyText(content) }) {
                    Text(if (qaState.previewSource != null) tr("نسخ الفقرة", "Copy paragraph") else tr("نسخ الكل", "Copy all"))
                }
            },
            dismissButton = {
                Button(onClick = { vm.closeFilePreview() }) {
                    Text(tr("إغلاق", "Close"))
                }
            }
        )
    }
}

@Composable
private fun sourceLocation(hit: com.privagpt.mobile.ai.rag.RagMatch): String? {
    val paragraph = hit.sourceParagraphIndex?.plus(1) ?: return null
    return hit.sourcePage?.let { page -> tr("ص $page • فقرة $paragraph", "p. $page • ¶ $paragraph") }
        ?: tr("فقرة $paragraph", "Paragraph $paragraph")
}


private fun filesImportTypes(): Array<String> = buildList {
    add("text/*")
    add("application/json")
    add("application/xml")
    if (Build.VERSION.SDK_INT >= 35) add("application/pdf")
    add("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
}.toTypedArray()
