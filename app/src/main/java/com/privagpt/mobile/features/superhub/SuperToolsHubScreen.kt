package com.privagpt.mobile.features.superhub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.featureIcon
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

@Composable
fun SuperToolsHubScreen(
    onBack: () -> Unit,
    onOpenTool: (SuperToolId) -> Unit
) {
    val isAr = isArabicUi()
    val emerald = themeEmerald()

    val coreTools = remember {
        UnifiedToolCatalog.ALL_TOOLS.mapNotNull { it.superToolId }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("وحدات PrivaGPT الأساسية", "PrivaGPT Core Modules"),
            badge = "Developer Preview",
            badgeColor = emerald,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            coreTools.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { tool ->
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .themeCardBorder(RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp),
                            onClick = { onOpenTool(tool) }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        featureIcon(tool.id, tool.category),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = emerald.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = tr("جاهز", "Ready"),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = emerald
                                        )
                                    }
                                }
                                Text(
                                    text = if (isAr) tool.titleAr else tool.titleEn,
                                    style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    onClick = { onOpenTool(tool) }
                                ) {
                                    Text(tr("فتح", "Open"), maxLines = 1)
                                }
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
