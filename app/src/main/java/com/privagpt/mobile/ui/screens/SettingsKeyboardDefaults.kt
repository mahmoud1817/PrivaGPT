package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.privagpt.mobile.features.keyboardtranslate.KeyboardDefaults
import com.privagpt.mobile.features.keyboardtranslate.KeyboardLanguage
import com.privagpt.mobile.features.keyboardtranslate.KeyboardTranslationLanguages
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.tr

@Composable
internal fun SettingsKeyboardDefaults() {
    val ctx = LocalContext.current.applicationContext
    val defaults = remember(ctx) { KeyboardDefaults(ctx) }
    val ar = isArabicUi()
    var layout by remember(defaults, ar) { mutableStateOf(defaults.layout(ar)) }
    var source by remember(defaults) { mutableStateOf(defaults.source()) }
    var target by remember(defaults, ar) { mutableStateOf(defaults.target(ar)) }
    var picker by rememberSaveable { mutableIntStateOf(0) }
    LifecycleResumeEffect(defaults, ar) {
        layout = defaults.layout(ar)
        source = defaults.source()
        target = defaults.target(ar)
        onPauseOrDispose { }
    }
    val auto = tr("اكتشاف تلقائي", "Auto detect")
    val titles = listOf(tr("لغة الكتابة", "Typing language"), tr("لغة المصدر", "Source language"),
        tr("لغة الترجمة", "Target language"))
    Text(tr("اللغات الافتراضية للوحة", "Keyboard language defaults"), style = MaterialTheme.typography.titleMedium)
    listOf(layout.label, source?.label ?: auto, target.label).forEachIndexed { index, label ->
        OutlinedButton(onClick = { picker = index + 1 }, modifier = Modifier.fillMaxWidth()) {
            Text(titles[index] + ": " + label)
        }
    }
    if (picker != 0) {
        val chooseLayout = picker == 1
        val chooseSource = picker == 2
        val pairs = if (chooseLayout) KeyboardLanguage.entries.map { it.tag to it.label }
            else (if (chooseSource) listOf("" to auto) else emptyList()) +
                KeyboardTranslationLanguages.options.map { it.code to it.label }
        val selected = if (chooseLayout) layout.tag else if (chooseSource) source?.code.orEmpty() else target.code
        AlertDialog(onDismissRequest = { picker = 0 },
            title = { Text(titles[picker - 1]) },
            text = {
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    pairs.forEach { (code, label) ->
                        TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                            when {
                                chooseLayout -> { layout = KeyboardLanguage.entries.first { it.tag == code }; defaults.setLayout(layout) }
                                chooseSource -> { source = KeyboardTranslationLanguages.option(code); defaults.setSource(source) }
                                else -> {
                                    val option = KeyboardTranslationLanguages.option(code)
                                    if (option != null) { target = option; defaults.setTarget(option) }
                                }
                            }
                            picker = 0
                        }) { Text(if (code == selected) "$label ✓" else label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picker = 0 }) { Text(tr("إغلاق", "Close")) } }
        )
    }
    if (!KeyboardTranslationLanguages.acceptsPair(source, target)) {
        Text(tr("لغتا المصدر والهدف متطابقتان. اختر لغتين مختلفتين للترجمة.",
            "Source and target match. Choose different languages to translate."),
            color = MaterialTheme.colorScheme.error)
    }
}
