package com.privagpt.mobile.features.livesub

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.MainActivity
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.LocalModelInfo
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.core.security.EndpointOriginPolicy
import com.privagpt.mobile.features.engine.EngineConfigUiState
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.theme.tr
import com.privagpt.mobile.ui.theme.formatBadge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal data class LiveSubtitleModelSetup(
    val ready: Boolean,
    val whisperPath: String,
    val translation: LocalModelInfo?,
    val cloudHasKey: Boolean,
    val cloudTranslation: String
)

internal fun liveSubtitleModelSetup(
    config: EngineConfigUiState,
    discovered: List<LocalModelInfo>,
    backend: SubtitleBackend,
    translate: Boolean,
    translationBackend: SubtitleBackend = backend
): LiveSubtitleModelSetup {
    val whisperPath = config.selectedWhisperPath.takeIf { it.isNotBlank() && File(it).isFile }.orEmpty()
    val translationPath = config.localRoleModels[ModelRole.TRANSLATION].orEmpty().ifBlank { config.selectedLocalModelPath }
    val translation = discovered.firstOrNull { it.pathOrUri == translationPath && ModelRole.TRANSLATION.acceptsLocalModel(it) }
    val cloudHasKey = EndpointOriginPolicy.normalizeOrigin(config.baseUrl) in config.configuredOrigins ||
        com.privagpt.mobile.ai.provider.ProviderErrorClassifier.isLocalOrLanUrl(config.baseUrl)
    val cloudTranslation = config.cloudRoleModels[ModelRole.TRANSLATION].orEmpty().ifBlank { config.apiModel }
    val sttReady = when (backend) {
        SubtitleBackend.LOCAL -> whisperPath.isNotBlank()
        SubtitleBackend.API -> cloudHasKey
    }
    val transReady = !translate || when (translationBackend) {
        SubtitleBackend.LOCAL -> translation != null
        SubtitleBackend.API -> cloudHasKey && cloudTranslation.isNotBlank()
    }
    return LiveSubtitleModelSetup(sttReady && transReady, whisperPath, translation, cloudHasKey, cloudTranslation)
}

private enum class ModelChoice { SPEECH, TRANSLATION }
private val generatedWhisperFile = Regex("""whisper-[0-9-]+\.bin""")

@Composable
internal fun LiveSubtitleModelCard(
    vm: PrivaViewModel,
    setup: LiveSubtitleModelSetup,
    backend: SubtitleBackend,
    translate: Boolean,
    busy: Boolean,
    translationBackend: SubtitleBackend = backend
) {
    val context = LocalContext.current
    val container = remember(context) { (context.applicationContext as PrivaGptApplication).container }
    val config by vm.engineConfig.collectAsState()
    val runtime by vm.localRuntimeState.collectAsState()
    val loadedWhisper by container.speechToTextEngine.loadedLocalModel.collectAsState()
    val whisperLoading by container.speechToTextEngine.isLoadingModel.collectAsState()
    val whisperLastError by container.speechToTextEngine.lastError.collectAsState()
    val scope = rememberCoroutineScope()
    var choice by remember { mutableStateOf<ModelChoice?>(null) }
    var jobRunning by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var importedWhisperFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    val loadError = tr("تعذّر تحميل النموذج. جرّب نموذجًا أصغر أو افحص الملف.", "Could not load the model. Try a smaller model or check the file.")
    val importError = tr("هذا الملف ليس نموذجًا متوافقًا لترجمة النصوص. اختر GGUF أو LiteRT-LM.", "Choose a compatible GGUF or LiteRT-LM text translation model.")
    val canEdit = !busy && !jobRunning
    val translationModels = remember(runtime.discoveredModels) {
        runtime.discoveredModels.filter(ModelRole.TRANSLATION::acceptsLocalModel)
    }

    fun prepare(block: suspend () -> Boolean) {
        if (jobRunning) return
        jobRunning = true
        note = ""
        scope.launch {
            try {
                if (!block()) note = container.speechToTextEngine.lastError.value ?: loadError
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                note = e.message?.take(140) ?: container.speechToTextEngine.lastError.value ?: loadError
            } finally {
                jobRunning = false
            }
        }
    }

    LaunchedEffect(choice, config.selectedWhisperPath) {
        if (choice == ModelChoice.SPEECH) {
            importedWhisperFiles = withContext(Dispatchers.IO) {
                (File(context.filesDir, "whisper-models").listFiles().orEmpty().filter { it.isFile && it.extension == "bin" } +
                    listOfNotNull(config.selectedWhisperPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf(File::isFile)))
                    .distinctBy { it.absolutePath }
                    .sortedByDescending(File::lastModified)
            }
        } else if (choice == ModelChoice.TRANSLATION) {
            container.modelManager.scanModels(container.refreshHardwareProfile())
        }
    }
    val chooseWhisper = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importWhisperModel(context, uri)
    }
    val chooseTextModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !jobRunning) {
            jobRunning = true
            note = ""
            scope.launch {
                try {
                    val added = container.modelManager.importOrSelectSafModel(
                        uri, container.refreshHardwareProfile(), selectAsChatIfUnset = false
                    ).getOrThrow()
                    if (ModelRole.TRANSLATION.acceptsLocalModel(added)) {
                        vm.setLocalRoleModel(ModelRole.TRANSLATION, added.pathOrUri)
                        choice = null
                    } else note = importError
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    note = importError
                } finally {
                    jobRunning = false
                }
            }
        }
    }

    Card {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("إعداد نماذج Whisper والترجمة", "Whisper & SRT translation models"), style = MaterialTheme.typography.titleMedium)
            if (busy) Text(
                tr("انتظر انتهاء التفريغ قبل تغيير النماذج.", "Wait for transcription to finish before changing models."),
                style = MaterialTheme.typography.bodySmall
            )
            if (backend == SubtitleBackend.LOCAL) {
                val whisperName = setup.whisperPath.takeIf { it.isNotBlank() }?.let { File(it).name }
                    ?.let { if (generatedWhisperFile.matches(it)) "Whisper (.bin)" else it }
                SubtitleModelRow(
                    title = tr("١. نموذج التفريغ الصوتي المحلي (Whisper .bin)", "1. Local Whisper speech model (.bin)"),
                    modelName = whisperName,
                    loaded = loadedWhisper != null && loadedWhisper == setup.whisperPath,
                    choose = { choice = ModelChoice.SPEECH },
                    reload = { prepare { container.speechToTextEngine.prepareLocal(setup.whisperPath) } },
                    enabled = canEdit && !whisperLoading
                )
            }
            if (translate && translationBackend == SubtitleBackend.LOCAL) {
                val model = setup.translation
                SubtitleModelRow(
                    title = tr("٢. نموذج ترجمة SRT المحلي (GGUF / LiteRT)", "2. Local SRT translation model (GGUF / LiteRT)"),
                    modelName = model?.let { "${it.formatBadge()} · ${it.displayName}" },
                    loaded = model != null && runtime.loadedModelPath == model.pathOrUri,
                    choose = { choice = ModelChoice.TRANSLATION },
                    reload = {
                        if (model != null) prepare {
                            container.modelManager.ensureModelLoaded(model.pathOrUri, container.refreshHardwareProfile()).isSuccess
                        }
                    },
                    enabled = canEdit && !runtime.isLoading
                )
            } else if (backend == SubtitleBackend.API || (translate && translationBackend == SubtitleBackend.API)) {
                Text(
                    when {
                        !setup.cloudHasKey -> tr("اضبط مزوّد API (مثل Google AI Studio أو خادم LAN) لترجمة الـ SRT.", "Configure an API provider (Google AI Studio or LAN server) to translate SRT.")
                        translate && setup.cloudTranslation.isBlank() -> tr("اختر معرّف نموذج في إعدادات المزوّد للترجمة.", "Select a Model ID in Provider settings for translation.")
                        translate -> tr("محرك ترجمة SRT (API): ", "SRT Translation API model: ") + setup.cloudTranslation
                        else -> tr("مزوّد API جاهز.", "API provider ready.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (setup.ready) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
                OutlinedButton(enabled = canEdit, onClick = {
                    context.startActivity(Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(MainActivity.EXTRA_OPEN_MODELS, true))
                }) { Text(tr("فتح إعدادات المحرك والـ API", "Open AI Engine & API settings")) }
            }
            if (jobRunning || whisperLoading) Text(tr("جارٍ تحميل وتجهيز نموذج Whisper…", "Loading Whisper model…"), style = MaterialTheme.typography.bodySmall)
            val errToShow = note.ifBlank { whisperLastError.orEmpty() }
            if (errToShow.isNotBlank()) Text(errToShow, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }

    choice?.let { selected ->
        val isSpeech = selected == ModelChoice.SPEECH
        AlertDialog(
            onDismissRequest = { if (!jobRunning) choice = null },
            title = { Text(if (isSpeech) tr("اختَر نموذج الصوت", "Choose a speech model") else tr("اختَر نموذج ترجمة النص", "Choose a text translation model")) },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (isSpeech) tr(
                        "يحوّل Whisper الكلام إلى نص. استورد ملف Whisper متوافقًا بامتداد ‎.bin.",
                        "Whisper turns speech into text. Import a compatible Whisper .bin file."
                    ) else tr(
                        "اختَر نموذج ترجمة نص من القائمة أو أضِف ملف ‎.gguf أو ‎.litertlm متوافق. اختيار نموذج الترجمة غير اختيار Whisper.",
                        "Choose a text translation model or add a compatible .gguf or .litertlm file. Whisper is selected separately."
                    ))
                    if (isSpeech) {
                        importedWhisperFiles.forEachIndexed { index, file ->
                            TextButton(enabled = canEdit, onClick = { vm.setWhisperModelPath(file.absolutePath); choice = null }) {
                                val name = if (generatedWhisperFile.matches(file.name)) "Whisper " + (index + 1) else file.name
                                Text(name + " · " + (file.length() / (1024 * 1024)) + " MiB")
                            }
                        }
                        if (importedWhisperFiles.isEmpty()) Text(tr("لم يُحفظ نموذج صوتي بعد.", "No speech models saved yet."))
                        config.feedbackMessage?.takeIf { it.contains("Whisper", ignoreCase = true) }?.let { Text(it) }
                    } else {
                        translationModels.forEach { model ->
                            TextButton(enabled = canEdit, onClick = { vm.setLocalRoleModel(ModelRole.TRANSLATION, model.pathOrUri); choice = null }) {
                                Text("${model.formatBadge()} · ${model.displayName} · ${model.sizeMb} MB", maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (translationModels.isEmpty()) Text(tr("لا يتوفر نموذج نصي متوافق بعد.", "No compatible text models yet."))
                    }
                    if (choice == selected && note.isNotBlank()) Text(note, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(enabled = canEdit, onClick = {
                    if (isSpeech) chooseWhisper.launch(arrayOf("*/*")) else chooseTextModel.launch(arrayOf("*/*"))
                }) { Text(if (isSpeech) tr("أضِف ملف .bin", "Add .bin file") else tr("استيراد نموذج نص", "Import text model")) }
            },
            dismissButton = { TextButton(enabled = !jobRunning, onClick = { choice = null }) { Text(tr("إغلاق", "Close")) } }
        )
    }
}

@Composable
private fun SubtitleModelRow(title: String, modelName: String?, loaded: Boolean, choose: () -> Unit, reload: () -> Unit, enabled: Boolean) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Text(
        when {
            modelName == null -> tr("لم تختر نموذجًا بعد.", "No model selected yet.")
            loaded -> modelName + tr(" • محمّل في الذاكرة", " • loaded in memory")
            else -> modelName + tr(" • محدّد ويُحمّل عند الاستخدام", " • selected, loads when needed")
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (modelName == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
    OutlinedButton(onClick = choose, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(if (modelName == null) tr("اختَر أو أضِف نموذج", "Choose or add a model") else tr("غيّر النموذج", "Change model"))
    }
    if (modelName != null && !loaded) {
        TextButton(onClick = reload, enabled = enabled) { Text(tr("حمّل النموذج الآن", "Load model now")) }
    }
}
