package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.R
import com.privagpt.mobile.ui.theme.*

@Composable
internal fun appearanceThemeLabel(id: String): String = when (id) {
    SYSTEM_AUTO -> tr("تلقائي (حسب النظام)", "Auto (System)")
    AURORA -> stringResource(R.string.aurora)
    DAYLIGHT -> stringResource(R.string.daylight)
    CYBER -> stringResource(R.string.cyber)
    OCEAN -> stringResource(R.string.ocean)
    else -> stringResource(R.string.emerald)
}

@Composable
internal fun LanguageChoices(selectedTag: String, arabicLabels: Boolean, onSelect: (String) -> Unit) {
    val choices = listOf(
        UiLanguagePolicy.FOLLOW_SYSTEM to if (arabicLabels) "اتبع لغة النظام" else "Use system language",
        "ar" to "العربية",
        "en" to "English"
    )
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { (tag, label) ->
            AppearanceChoice(label, selectedTag == tag, "language-$tag", { onSelect(tag) })
        }
    }
}

@Composable
internal fun ThemeChoices(selectedId: String, onSelect: (String) -> Unit) {
    val activeIsLight = LocalThemeSpec.current.isLight
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(SYSTEM_AUTO, EMERALD, DAYLIGHT, AURORA, CYBER, OCEAN).forEach { id ->
            val previewId = if (id == SYSTEM_AUTO) EMERALD else id
            val previewLight = when (id) {
                DAYLIGHT -> true
                SYSTEM_AUTO -> activeIsLight
                else -> activeIsLight
            }
            val palette = remember(previewId, previewLight) {
                resolveThemeSpec(previewId, isLightOverride = previewLight).colorScheme
            }
            AppearanceChoice(appearanceThemeLabel(id), selectedId == id, "theme-$id", { onSelect(id) }) {
                Surface(color = palette.background, shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, palette.outline)) {
                    Row(Modifier.padding(7.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(12.dp).background(palette.primary, CircleShape))
                        Box(Modifier.size(12.dp).background(palette.secondary, CircleShape))
                        Box(Modifier.size(12.dp).background(palette.tertiary, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceChoice(
    label: String, selected: Boolean, tag: String, onClick: () -> Unit,
    sample: (@Composable () -> Unit)? = null
) {
    val palette = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) palette.secondaryContainer else palette.surfaceContainer,
        contentColor = if (selected) palette.onSecondaryContainer else palette.onSurface,
        border = BorderStroke(1.dp, if (selected) palette.primary else palette.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag(tag).selectable(
            selected = selected, role = Role.RadioButton, onClick = onClick
        )
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            sample?.invoke()
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            if (selected) Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}
