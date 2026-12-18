package com.privagpt.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ai.local.LocalRuntimeState
import com.privagpt.mobile.features.engine.ModelUnloadState
import com.privagpt.mobile.ui.theme.tr

@Composable
internal fun LocalModelUnloadControl(
    runtime: LocalRuntimeState,
    state: ModelUnloadState,
    onUnload: () -> Unit
) {
    val isResident = runtime.loadedModelPath != null || runtime.isLoading
    val pending = state == ModelUnloadState.WAITING
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = !pending && isResident,
            onClick = onUnload
        ) {
            Text(tr("تفريغ النموذج من الذاكرة", "Unload model from memory"))
        }
        val note = when {
            pending -> tr("سيُفرّغ النموذج بعد انتهاء العملية الجارية.", "The model will unload after the current operation.")
            state == ModelUnloadState.FAILED && isResident -> tr("تعذّر تفريغ النموذج. حاول مرة أخرى بعد انتهاء العملية الجارية.",
                "Could not unload the model. Try again after the current operation.")
            !isResident && state == ModelUnloadState.RELEASED -> tr("فُرّغ النموذج من الذاكرة، وبقي ملفه واختيارك محفوظَين.",
                "Model unloaded. Its file and your selection were kept.")
            !isResident -> tr("لا يوجد نموذج محمّل في الذاكرة.", "No model is loaded in memory.")
            else -> tr("يبقى ملف النموذج محفوظًا، ويُعاد تحميله عند الحاجة.",
                "The model file is kept and can be loaded again when needed.")
        }
        Text(
            note,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
