package com.privagpt.mobile.ui.screens

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.R
import com.privagpt.mobile.features.superhub.SuperToolCategory
import com.privagpt.mobile.features.superhub.UnifiedToolCatalog
import com.privagpt.mobile.ui.PrivaViewModel
import com.privagpt.mobile.ui.components.EmbeddedToolHost
import com.privagpt.mobile.ui.components.launchToolEntry
import com.privagpt.mobile.ui.theme.featureIcon
import com.privagpt.mobile.ui.theme.isArabicUi
import com.privagpt.mobile.ui.theme.sectionIcon
import com.privagpt.mobile.ui.theme.themeAmber
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

private const val UI_HUB_PREFS = "privagpt_ui_hub"
private const val KEY_FAVORITES = "favorite_tool_keys"
private const val KEY_RECENTS = "recent_tool_keys"

@Composable
internal fun UnifiedToolsScreen(
    vm: PrivaViewModel,
    onOpenFilesTab: () -> Unit,
    onOpenSetup: (AssistantSetupSection) -> Unit,
    onOpenSpecialTool: (String) -> Boolean,
    header: @Composable () -> Unit = {},
    initialToolKey: String? = null,
    onConsumeInitialToolKey: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val isAr = isArabicUi()
    val prefs = remember { ctx.getSharedPreferences(UI_HUB_PREFS, Context.MODE_PRIVATE) }

    var activeToolKey by rememberSaveable { mutableStateOf<String?>(null) }
    var smartNotesSeed by rememberSaveable { mutableStateOf("") }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<AssistantToolSection?>(null) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }

    var favoriteKeys by remember {
        mutableStateOf(
            UnifiedToolCatalog.decodeKeys(prefs.getString(KEY_FAVORITES, null), UnifiedToolCatalog.DEFAULT_FAVORITE_KEYS)
        )
    }
    var recentKeys by remember {
        mutableStateOf(UnifiedToolCatalog.decodeKeys(prefs.getString(KEY_RECENTS, null), emptyList()))
    }

    fun launchToolKey(key: String) {
        val nextRecents = UnifiedToolCatalog.recordRecent(recentKeys, key)
        recentKeys = nextRecents
        prefs.edit().putString(KEY_RECENTS, UnifiedToolCatalog.encodeKeys(nextRecents)).apply()
        if (!onOpenSpecialTool(key)) launchToolEntry(ctx, key) { activeToolKey = it }
    }

    LaunchedEffect(initialToolKey) {
        if (!initialToolKey.isNullOrBlank()) {
            launchToolKey(initialToolKey)
            onConsumeInitialToolKey()
        }
    }

    val catalogScroll = rememberLazyListState()
    val openKey = activeToolKey
    if (openKey != null) {
        EmbeddedToolHost(
            openKey = openKey,
            vm = vm,
            smartNotesSeed = smartNotesSeed,
            onSetSmartNotesSeed = { smartNotesSeed = it },
            onOpenToolKey = { activeToolKey = it },
            onOpenFilesTab = onOpenFilesTab,
            onClose = { activeToolKey = null }
        )
        return
    }

    val catalogPool = AssistantToolOrganization.tools
    val favSet = remember(favoriteKeys) {
        favoriteKeys.filter { AssistantToolOrganization.find(it) != null }.toSet()
    }
    val filteredTools = remember(searchQuery, selectedCategory, favSet, favoritesOnly) {
        UnifiedToolCatalog.searchAndFilter(
            query = searchQuery,
            category = SuperToolCategory.ALL,
            favoriteKeys = favSet,
            favoritesOnly = favoritesOnly,
            pool = catalogPool
        ).filter { selectedCategory == null || AssistantToolOrganization.section(it) == selectedCategory }
    }
    val sections = remember(filteredTools) { filteredTools.groupBy(AssistantToolOrganization::section) }
    val cyan = themeCyan()
    val emerald = themeEmerald()
    val amber = themeAmber()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val columns = toolsGridColumnCount(
            contentWidthDp = (maxWidth - 32.dp).value,
            fontScale = LocalDensity.current.fontScale
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = catalogScroll,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = emerald.copy(alpha = 0.14f),
                        contentColor = emerald
                    ) {
                        Text(
                            text = tr(
                                "Developer Preview · مركز المساعد الذكي بالخصوصية أولاً",
                                "Developer Preview · Privacy-First AI Assistant Hub"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        stringResource(R.string.nav_assistant),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr(
                            "${filteredTools.size} وحدات أساسية مدمجة",
                            "${filteredTools.size} core integrated modules"
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item { header() }
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(stringResource(R.string.tool_filter)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = favoritesOnly,
                        onClick = { favoritesOnly = !favoritesOnly },
                        label = { Text(tr("المفضلة (${favSet.size})", "Favorites (${favSet.size})")) }
                    )
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text(tr("الكل", "All")) }
                    )
                    AssistantToolSection.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(tr(cat.ar, cat.en), maxLines = 1) }
                        )
                    }
                }
            }

            if (filteredTools.isEmpty()) item {
                Text(stringResource(R.string.filter_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = {
                    searchQuery = ""
                    favoritesOnly = false
                    selectedCategory = null
                }) { Text(stringResource(R.string.filter_reset)) }
            }
            AssistantToolSection.entries.forEach { section ->
                val entries = sections[section].orEmpty()
                if (entries.isEmpty()) return@forEach
                item(key = "catalog-section-${section.name}") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(sectionIcon(section.name), contentDescription = null, modifier = Modifier.size(20.dp), tint = cyan)
                            Text(
                                tr(section.ar, section.en),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text("${entries.size}", style = MaterialTheme.typography.labelLarge, color = cyan)
                        }
                    }
                }
                items(entries.chunked(columns), key = { it.first().key }) { rowEntries ->
                    Row(
                        modifier = Modifier.fillMaxWidth().then(
                            if (rowEntries.size > 1) Modifier.height(IntrinsicSize.Min) else Modifier
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowEntries.forEach { entry ->
                            val isFav = entry.key in favSet
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .then(if (rowEntries.size > 1) Modifier.fillMaxHeight() else Modifier)
                                    .themeCardBorder(MaterialTheme.shapes.medium),
                                shape = MaterialTheme.shapes.medium,
                                onClick = { launchToolKey(entry.key) }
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
                                            featureIcon(entry),
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                            tint = cyan
                                        )
                                        val favoriteLabel = tr(
                                            "تثبيت ${entry.title(isAr)} في المفضلة",
                                            "Favorite ${entry.title(isAr)}"
                                        )
                                        IconToggleButton(
                                            checked = isFav,
                                            onCheckedChange = {
                                                val next = UnifiedToolCatalog.toggleFavorite(favoriteKeys, entry.key)
                                                favoriteKeys = next
                                                prefs.edit().putString(KEY_FAVORITES, UnifiedToolCatalog.encodeKeys(next)).apply()
                                            },
                                            modifier = Modifier.size(48.dp).semantics {
                                                contentDescription = favoriteLabel
                                            }
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isFav) cyan.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
                                            ) {
                                                Icon(
                                                    Icons.Default.Star,
                                                    contentDescription = null,
                                                    tint = if (isFav) cyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(5.dp).size(17.dp)
                                                )
                                            }
                                        }
                                    }
                                    entry.previewBadge?.let { badge ->
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = amber.copy(alpha = 0.18f),
                                            contentColor = amber
                                        ) {
                                            Text(
                                                text = badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = entry.title(isAr),
                                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = entry.subtitle(isAr),
                                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    AssistantToolOrganization.settingsFor(entry.key)?.let { setup ->
                                        IconButton(
                                            onClick = { onOpenSetup(setup) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.Settings,
                                                contentDescription = tr(
                                                    "إعدادات ${entry.title(isAr)}: ${setup.ar}",
                                                    "Set up ${entry.title(isAr)}: ${setup.en}"
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
