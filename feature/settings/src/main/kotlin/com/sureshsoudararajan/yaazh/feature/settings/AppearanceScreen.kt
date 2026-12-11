package com.sureshsoudararajan.yaazh.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sureshsoudararajan.yaazh.core.ui.theme.isDynamicColorActive
import com.sureshsoudararajan.yaazh.core.ui.theme.isDynamicColorSupported
import com.sureshsoudararajan.yaazh.core.model.ArtworkPlayerStyle
import com.sureshsoudararajan.yaazh.core.model.ArtworkShape
import com.sureshsoudararajan.yaazh.core.model.HomeSection
import com.sureshsoudararajan.yaazh.core.model.LibraryCategory
import com.sureshsoudararajan.yaazh.core.model.ListDensity
import com.sureshsoudararajan.yaazh.core.model.NowPlayingLayout
import com.sureshsoudararajan.yaazh.core.model.ProgressBarStyle
import com.sureshsoudararajan.yaazh.core.model.ThemeMode
import com.sureshsoudararajan.yaazh.core.model.ThemePreset
import com.sureshsoudararajan.yaazh.core.model.WidgetThemeStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val appearance = state.appearance
    var showHomeSectionsDialog by remember { mutableStateOf(false) }
    var showCategoriesDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Appearance") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // 1. Theme Mode
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Theme Mode",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = appearance.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(mode.displayName) },
                                )
                            }
                        }
                    }
                }
            }

            // 2. Color Presets 2-column grid (Nizhal style)
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Color Presets",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        val supportsDynamicColor = isDynamicColorSupported()
                        val dynamicColorActive = isDynamicColorActive(appearance)
                        ThemePreset.entries.chunked(2).forEach { row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                row.forEach { preset ->
                                    val selected = appearance.themePreset == preset && !dynamicColorActive
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainer
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { viewModel.setThemePreset(preset) },
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(10.dp),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(preset.primaryArgb)),
                                            ) {
                                                if (selected) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = preset.displayName,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 2,
                                            )
                                        }
                                    }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Dynamic Color (Material You)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (supportsDynamicColor) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                if (!supportsDynamicColor) {
                                    Text(
                                        text = "Requires Android 12 or higher",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = dynamicColorActive,
                                onCheckedChange = viewModel::setDynamicColor,
                                enabled = supportsDynamicColor,
                            )
                        }
                    }
                }
            }

            // 3. Player & Library Layout Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Player & Library Layout",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text("Now Playing Layout", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NowPlayingLayout.entries.forEach { layout ->
                                FilterChip(
                                    selected = appearance.nowPlayingLayout == layout,
                                    onClick = { viewModel.setNowPlayingLayout(layout) },
                                    label = { Text(layout.displayName) },
                                )
                            }
                        }

                        Text("Album Artwork Shape", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ArtworkShape.entries.forEach { shape ->
                                FilterChip(
                                    selected = appearance.artworkShape == shape,
                                    onClick = { viewModel.setArtworkShape(shape) },
                                    label = { Text(shape.displayName) },
                                )
                            }
                        }

                        Text("Grid Columns: ${appearance.gridColumns}", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = appearance.gridColumns.toFloat(),
                            onValueChange = { viewModel.setGridColumns(it.toInt()) },
                            valueRange = 2f..4f,
                            steps = 1,
                        )

                        Text("List Density", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ListDensity.entries.forEach { density ->
                                FilterChip(
                                    selected = appearance.listDensity == density,
                                    onClick = { viewModel.setListDensity(density) },
                                    label = { Text(density.displayName) },
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Compact Mini Player", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = appearance.miniPlayerCompact, onCheckedChange = viewModel::setMiniPlayerCompact)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Smooth Animations", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = appearance.animationsEnabled, onCheckedChange = viewModel::setAnimationsEnabled)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Artwork Blur Effects", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = appearance.blurEffectsEnabled, onCheckedChange = viewModel::setBlurEffectsEnabled)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { showHomeSectionsDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("Home Sections (${appearance.visibleHomeSections.size})")
                            }
                            OutlinedButton(onClick = { showCategoriesDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("Categories (${LibraryCategory.entries.size - appearance.hiddenLibraryCategories.size})")
                            }
                        }
                    }
                }
            }

            // 4. Now Playing Artwork & Wave Styles (12 artwork + 6 progress wave bars)
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Now Playing Visuals",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Artwork Animation (${ArtworkPlayerStyle.entries.size} styles)",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ArtworkPlayerStyle.entries) { style ->
                                FilterChip(
                                    selected = appearance.artworkPlayerStyle == style,
                                    onClick = { viewModel.setArtworkPlayerStyle(style) },
                                    label = { Text(style.displayName) },
                                )
                            }
                        }

                        Text(
                            text = "Progress Wave Bar (${ProgressBarStyle.entries.size} styles)",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ProgressBarStyle.entries) { style ->
                                FilterChip(
                                    selected = appearance.progressBarStyle == style,
                                    onClick = { viewModel.setProgressBarStyle(style) },
                                    label = { Text(style.displayName) },
                                )
                            }
                        }
                    }
                }
            }

            // 5. Home Screen Widget Customization
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Home Screen Widgets",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text("Widget Theme Style", style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            WidgetThemeStyle.entries.forEach { wStyle ->
                                FilterChip(
                                    selected = appearance.widgetThemeStyle == wStyle,
                                    onClick = { viewModel.setWidgetThemeStyle(wStyle) },
                                    label = { Text(wStyle.displayName) },
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Show Album Name on Large Widget", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = appearance.widgetShowAlbum, onCheckedChange = viewModel::setWidgetShowAlbum)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Show Previous Track Button", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = appearance.widgetShowPreviousButton, onCheckedChange = viewModel::setWidgetShowPreviousButton)
                        }
                        Text("Widget Corner Radius: ${appearance.widgetCornerRadiusDp} dp", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = appearance.widgetCornerRadiusDp.toFloat(),
                            onValueChange = { viewModel.setWidgetCornerRadiusDp(it.toInt()) },
                            valueRange = 0f..32f,
                            steps = 7,
                        )
                        Text(
                            text = "Widget Transparency: ${appearance.widgetTransparencyPercent}%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "1% solid background • 100% fully transparent",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = appearance.widgetTransparencyPercent.toFloat(),
                            onValueChange = { viewModel.setWidgetTransparencyPercent(it.roundToInt()) },
                            valueRange = 1f..100f,
                        )
                        OutlinedButton(
                            onClick = viewModel::refreshWidgets,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Refresh Home Widgets")
                        }
                    }
                }
            }
        }
    }

    if (showHomeSectionsDialog) {
        AlertDialog(
            onDismissRequest = { showHomeSectionsDialog = false },
            title = { Text("Customize Home Sections") },
            text = {
                Column {
                    HomeSection.entries.forEach { section ->
                        val enabled = section in appearance.visibleHomeSections
                        ListItem(
                            headlineContent = { Text(section.displayName) },
                            trailingContent = {
                                Switch(checked = enabled, onCheckedChange = { viewModel.toggleHomeSection(section) })
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHomeSectionsDialog = false }) { Text("Done") }
            },
        )
    }

    if (showCategoriesDialog) {
        AlertDialog(
            onDismissRequest = { showCategoriesDialog = false },
            title = { Text("Visible Library Categories") },
            text = {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(LibraryCategory.entries) { category ->
                        val visible = category !in appearance.hiddenLibraryCategories
                        ListItem(
                            headlineContent = { Text(category.displayName) },
                            trailingContent = {
                                Switch(
                                    checked = visible,
                                    onCheckedChange = { viewModel.toggleHiddenLibraryCategory(category) },
                                )
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCategoriesDialog = false }) { Text("Done") }
            },
        )
    }
}
