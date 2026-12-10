package com.sureshsoudararajan.yaazh.feature.player

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sureshsoudararajan.yaazh.core.model.MetadataEditRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MetadataEditorDialog(
    initial: MetadataEditRequest,
    onDismiss: () -> Unit,
    onConfirmSave: (MetadataEditRequest) -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var title by rememberSaveable(initial.songId) { mutableStateOf(initial.title) }
    var artist by rememberSaveable(initial.songId) { mutableStateOf(initial.artist) }
    var album by rememberSaveable(initial.songId) { mutableStateOf(initial.album) }
    var albumArtist by rememberSaveable(initial.songId) { mutableStateOf(initial.albumArtist) }
    var genre by rememberSaveable(initial.songId) { mutableStateOf(initial.genre) }
    var year by rememberSaveable(initial.songId) { mutableStateOf(if (initial.year > 0) initial.year.toString() else "") }
    var track by rememberSaveable(initial.songId) { mutableStateOf(if (initial.trackNumber > 0) initial.trackNumber.toString() else "") }
    var disc by rememberSaveable(initial.songId) { mutableStateOf(if (initial.discNumber > 0) initial.discNumber.toString() else "") }
    var composer by rememberSaveable(initial.songId) { mutableStateOf(initial.composer) }
    var lyrics by rememberSaveable(initial.songId) { mutableStateOf(initial.lyrics.orEmpty()) }
    var newArtBytes by remember(initial.songId) { mutableStateOf<ByteArray?>(initial.newArtworkBytes) }
    var removeArt by rememberSaveable(initial.songId) { mutableStateOf(initial.removeArtwork) }
    var showWriteConfirmation by rememberSaveable { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }.getOrNull()
                }
                if (bytes != null) {
                    newArtBytes = bytes
                    removeArt = false
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Metadata") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist") }, singleLine = true)
                OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true)
                OutlinedTextField(value = albumArtist, onValueChange = { albumArtist = it }, label = { Text("Album Artist") }, singleLine = true)
                OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = year,
                        onValueChange = { year = it },
                        label = { Text("Year") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = track,
                        onValueChange = { track = it },
                        label = { Text("Track") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = disc,
                        onValueChange = { disc = it },
                        label = { Text("Disc") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(value = composer, onValueChange = { composer = it }, label = { Text("Composer") }, singleLine = true)
                OutlinedTextField(
                    value = lyrics,
                    onValueChange = { lyrics = it },
                    label = { Text("Lyrics (plain or LRC)") },
                    minLines = 3,
                    maxLines = 6,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { imagePicker.launch(arrayOf("image/*")) }) {
                        Text(if (newArtBytes != null) "Artwork Selected" else "Change Artwork")
                    }
                    OutlinedButton(
                        onClick = {
                            newArtBytes = null
                            removeArt = true
                        },
                    ) {
                        Text("Remove Art")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { showWriteConfirmation = true }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )

    if (showWriteConfirmation) {
        AlertDialog(
            onDismissRequest = { showWriteConfirmation = false },
            title = { Text("Confirm File Modification") },
            text = {
                Text("Write updated tags (ID3 / Vorbis / library database) to this audio file? Original tags will be overwritten where storage permissions allow.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showWriteConfirmation = false
                        onConfirmSave(
                            initial.copy(
                                title = title,
                                artist = artist,
                                album = album,
                                albumArtist = albumArtist,
                                genre = genre,
                                year = year.toIntOrNull() ?: 0,
                                trackNumber = track.toIntOrNull() ?: 0,
                                discNumber = disc.toIntOrNull() ?: 0,
                                composer = composer,
                                lyrics = lyrics.takeIf { it.isNotBlank() },
                                newArtworkBytes = newArtBytes,
                                removeArtwork = removeArt,
                            ),
                        )
                    },
                ) {
                    Text("Write Tags")
                }
            },
            dismissButton = {
                TextButton(onClick = { showWriteConfirmation = false }) {
                    Text("Back")
                }
            },
        )
    }
}
