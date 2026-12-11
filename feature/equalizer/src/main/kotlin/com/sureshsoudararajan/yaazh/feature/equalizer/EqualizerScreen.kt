package com.sureshsoudararajan.yaazh.feature.equalizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sureshsoudararajan.yaazh.core.model.EqualizerPreset
import com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhDivider
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhSettingsOptionGroup
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EqualizerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val effects = state.effects
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    var showCreatePresetDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<EqualizerPreset?>(null) }
    var presetNameInput by remember { mutableStateOf("") }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Equalizer & Audio Effects") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            presetNameInput = ""
                            showCreatePresetDialog = true
                        },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Save custom preset")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Hardware Equalizer (${effects.bandCount}-band)", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (effects.equalizerSupported) {
                                        "Active preset: ${effects.activePresetName}"
                                    } else {
                                        "Start playback or check device audio-effect support"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = effects.equalizerEnabled,
                                onCheckedChange = viewModel::setEqualizerEnabled,
                                enabled = effects.equalizerSupported,
                            )
                        }

                        YaazhSettingsOptionGroup(title = "Presets", contentSpacing = 8.dp) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.presets, key = { "${it.id}_${it.name}" }) { preset ->
                                    FilterChip(
                                        selected = effects.activePresetName == preset.name,
                                        onClick = { viewModel.applyPreset(preset) },
                                        label = { Text(preset.name) },
                                    )
                                }
                            }

                            val activeCustom = state.presets.firstOrNull {
                                !it.isBuiltIn && it.name == effects.activePresetName
                            }
                            if (activeCustom != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            presetNameInput = activeCustom.name
                                            renameTarget = activeCustom
                                        },
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = null)
                                        Text(" Rename")
                                    }
                                    OutlinedButton(onClick = { viewModel.deletePreset(activeCustom.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = null)
                                        Text(" Delete")
                                    }
                                }
                            }
                        }

                        if (effects.bands.isNotEmpty()) {
                            YaazhSettingsOptionGroup(title = "Frequency Bands", contentSpacing = 4.dp) {
                                effects.bands.forEach { band ->
                                    val freqLabel = if (band.centerFreqHz >= 1000) {
                                        "${band.centerFreqHz / 1000} kHz"
                                    } else {
                                        "${band.centerFreqHz} Hz"
                                    }
                                    val db = band.levelMb / 100f
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(freqLabel, modifier = Modifier.weight(0.22f), style = MaterialTheme.typography.labelMedium)
                                        Slider(
                                            value = band.levelMb.toFloat(),
                                            onValueChange = { viewModel.setBandLevel(band.index, it.toInt()) },
                                            valueRange = band.minLevelMb.toFloat()..band.maxLevelMb.toFloat(),
                                            enabled = effects.equalizerEnabled && effects.equalizerSupported,
                                            modifier = Modifier.weight(0.60f),
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%+.1f dB", db),
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.weight(0.18f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Device Audio Effects", style = MaterialTheme.typography.titleMedium)

                        YaazhSettingsOptionGroup(title = "Bass & Spatial", contentSpacing = 6.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(if (effects.bassBoostSupported) "Bass Boost (${effects.bassBoostStrength / 10}%)" else "Bass Boost (Unsupported)")
                                Switch(
                                    checked = effects.bassBoostEnabled,
                                    onCheckedChange = { viewModel.setBassBoost(it, effects.bassBoostStrength) },
                                    enabled = effects.bassBoostSupported,
                                )
                            }
                            Slider(
                                value = effects.bassBoostStrength.toFloat(),
                                onValueChange = { viewModel.setBassBoost(effects.bassBoostEnabled, it.toInt()) },
                                valueRange = 0f..1000f,
                                enabled = effects.bassBoostEnabled && effects.bassBoostSupported,
                            )
                            YaazhDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(if (effects.virtualizerSupported) "Virtualizer (${effects.virtualizerStrength / 10}%)" else "Virtualizer (Unsupported)")
                                Switch(
                                    checked = effects.virtualizerEnabled,
                                    onCheckedChange = { viewModel.setVirtualizer(it, effects.virtualizerStrength) },
                                    enabled = effects.virtualizerSupported,
                                )
                            }
                            Slider(
                                value = effects.virtualizerStrength.toFloat(),
                                onValueChange = { viewModel.setVirtualizer(effects.virtualizerEnabled, it.toInt()) },
                                valueRange = 0f..1000f,
                                enabled = effects.virtualizerEnabled && effects.virtualizerSupported,
                            )
                        }

                        YaazhSettingsOptionGroup(title = "Dynamics", contentSpacing = 6.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(if (effects.loudnessSupported) "Loudness Enhancer (+${effects.loudnessGainMb / 100f} dB)" else "Loudness Enhancer (Unsupported)")
                                Switch(
                                    checked = effects.loudnessEnabled,
                                    onCheckedChange = { viewModel.setLoudness(it, effects.loudnessGainMb) },
                                    enabled = effects.loudnessSupported,
                                )
                            }
                            Slider(
                                value = effects.loudnessGainMb.toFloat(),
                                onValueChange = { viewModel.setLoudness(effects.loudnessEnabled, it.toInt()) },
                                valueRange = 0f..1500f,
                                enabled = effects.loudnessEnabled && effects.loudnessSupported,
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Yaazh DSP & Mixing", style = MaterialTheme.typography.titleMedium)

                        YaazhSettingsOptionGroup(title = "Balance & Output Gain", contentSpacing = 6.dp) {
                            Text("Channel Balance (${if (effects.balance == 0f) "Center" else String.format(Locale.US, "%.0f%%", effects.balance * 100)})")
                            Slider(
                                value = effects.balance,
                                onValueChange = viewModel::setBalance,
                                valueRange = -1f..1f,
                            )
                            YaazhDivider()
                            Text("Safe Volume Boost (+${String.format(Locale.US, "%.1f", effects.volumeBoostDb)} dB, soft-limited)")
                            Slider(
                                value = effects.volumeBoostDb,
                                onValueChange = viewModel::setVolumeBoostDb,
                                valueRange = 0f..6f,
                            )
                        }

                        YaazhSettingsOptionGroup(title = "Transitions & Channels", contentSpacing = 6.dp) {
                            Text("Crossfade Duration (${state.playbackPrefs.crossfadeDurationSec}s)")
                            Slider(
                                value = state.playbackPrefs.crossfadeDurationSec.toFloat(),
                                onValueChange = { viewModel.setCrossfadeSec(it.toInt()) },
                                valueRange = 0f..12f,
                                steps = 11,
                            )
                            YaazhDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                headlineContent = { Text("Mono Audio Mode") },
                                supportingContent = { Text("Mix stereo channels cleanly to mono") },
                                trailingContent = {
                                    Switch(checked = effects.monoEnabled, onCheckedChange = viewModel::setMono)
                                },
                            )
                            YaazhDivider()
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                headlineContent = { Text("Skip Silence") },
                                supportingContent = { Text("Skip silent segments during playback") },
                                trailingContent = {
                                    Switch(
                                        checked = state.playbackPrefs.skipSilence,
                                        onCheckedChange = viewModel::setSkipSilence,
                                    )
                                },
                            )
                        }

                        YaazhSettingsOptionGroup(title = "ReplayGain") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReplayGainMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = effects.replayGainMode == mode,
                                        onClick = { viewModel.setReplayGainMode(mode) },
                                        label = { Text(mode.name) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePresetDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePresetDialog = false },
            title = { Text("Save Custom Preset") },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text("Preset name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.saveCustomPreset(presetNameInput)
                        showCreatePresetDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePresetDialog = false }) { Text("Cancel") }
            },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Preset") },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text("New name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renamePreset(target.id, presetNameInput)
                        renameTarget = null
                    },
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }
}
