package com.sureshsoudararajan.yaazh.feature.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.material3.MaterialTheme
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
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_COVER_DIMENSION_PX = 1024
private const val MAX_COVER_ENCODED_BYTES = 2 * 1024 * 1024
private const val PENDING_ART_CACHE_DIR = "pending_edit_art"

internal fun calculateArtworkSampleSize(
    width: Int,
    height: Int,
    maxDim: Int = MAX_COVER_DIMENSION_PX,
): Int {
    if (width <= 0 || height <= 0 || maxDim <= 0) return 1
    var inSampleSize = 1
    val halfWidth = width / 2
    val halfHeight = height / 2
    while ((halfWidth / inSampleSize) >= maxDim || (halfHeight / inSampleSize) >= maxDim) {
        inSampleSize *= 2
    }
    return inSampleSize
}

internal fun computeScaledArtworkDimensions(
    width: Int,
    height: Int,
    maxDim: Int = MAX_COVER_DIMENSION_PX,
): Pair<Int, Int> {
    if (width <= 0 || height <= 0 || maxDim <= 0) return 1 to 1
    if (width <= maxDim && height <= maxDim) return width to height
    val scale = maxDim.toFloat() / max(width, height).toFloat()
    val targetW = (width * scale).roundToInt().coerceAtLeast(1)
    val targetH = (height * scale).roundToInt().coerceAtLeast(1)
    return targetW to targetH
}

private fun saveDownscaledArtworkToCache(
    context: Context,
    uri: Uri,
    songId: Long,
): File? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    } ?: return null

    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = calculateArtworkSampleSize(bounds.outWidth, bounds.outHeight)
    }
    val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
    } ?: return null

    var scaled: Bitmap? = null
    return try {
        val (targetW, targetH) = computeScaledArtworkDimensions(decoded.width, decoded.height)
        val bitmapToEncode = if (targetW < decoded.width || targetH < decoded.height) {
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also { scaled = it }
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        if (!bitmapToEncode.compress(Bitmap.CompressFormat.JPEG, 88, out)) return null
        if (out.size() > MAX_COVER_ENCODED_BYTES) {
            out.reset()
            if (!bitmapToEncode.compress(Bitmap.CompressFormat.JPEG, 72, out)) return null
            if (out.size() > MAX_COVER_ENCODED_BYTES) return null
        }
        val dir = File(context.cacheDir, PENDING_ART_CACHE_DIR).apply { mkdirs() }
        // Clean stale temp artwork older than 24h from interrupted sessions
        val staleCutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { old ->
            if (old.isFile && old.lastModified() < staleCutoff) old.delete()
        }
        val targetFile = File(dir, "art_${songId}_${System.currentTimeMillis()}.jpg")
        val tmpFile = File(dir, ".tmp_${songId}_${System.currentTimeMillis()}.jpg")
        tmpFile.writeBytes(out.toByteArray())
        if (!tmpFile.renameTo(targetFile)) {
            targetFile.writeBytes(out.toByteArray())
            tmpFile.delete()
        }
        targetFile
    } finally {
        if (scaled != null && scaled !== decoded) {
            scaled?.recycle()
        }
        decoded.recycle()
    }
}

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
    var newArtTempPath by rememberSaveable(initial.songId) { mutableStateOf<String?>(null) }
    var hasInitialArt by rememberSaveable(initial.songId) { mutableStateOf(initial.newArtworkBytes != null) }
    var removeArt by rememberSaveable(initial.songId) { mutableStateOf(initial.removeArtwork) }
    var artErrorMessage by rememberSaveable(initial.songId) { mutableStateOf<String?>(null) }
    var isProcessingArt by remember { mutableStateOf(false) }
    var showWriteConfirmation by rememberSaveable { mutableStateOf(false) }

    fun deleteTempArtAsync(path: String?) {
        if (path.isNullOrBlank()) return
        coroutineScope.launch(Dispatchers.IO) {
            runCatching { File(path).delete() }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                isProcessingArt = true
                artErrorMessage = null
                val savedFile = withContext(Dispatchers.IO) {
                    runCatching {
                        saveDownscaledArtworkToCache(context, uri, initial.songId)
                    }.getOrNull()
                }
                isProcessingArt = false
                if (savedFile != null) {
                    val previous = newArtTempPath
                    newArtTempPath = savedFile.absolutePath
                    hasInitialArt = false
                    removeArt = false
                    if (previous != null && previous != savedFile.absolutePath) {
                        deleteTempArtAsync(previous)
                    }
                } else {
                    artErrorMessage = "Could not load selected image (unsupported or too large)."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            deleteTempArtAsync(newArtTempPath)
            onDismiss()
        },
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
                    OutlinedButton(
                        enabled = !isProcessingArt,
                        onClick = { imagePicker.launch(arrayOf("image/*")) },
                    ) {
                        Text(
                            when {
                                isProcessingArt -> "Processing Artwork..."
                                newArtTempPath != null || hasInitialArt -> "Artwork Selected"
                                else -> "Change Artwork"
                            },
                        )
                    }
                    OutlinedButton(
                        enabled = !isProcessingArt,
                        onClick = {
                            deleteTempArtAsync(newArtTempPath)
                            newArtTempPath = null
                            hasInitialArt = false
                            artErrorMessage = null
                            removeArt = true
                        },
                    ) {
                        Text("Remove Art")
                    }
                }
                artErrorMessage?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isProcessingArt,
                onClick = { showWriteConfirmation = true },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    deleteTempArtAsync(newArtTempPath)
                    onDismiss()
                },
            ) {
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
                    enabled = !isProcessingArt,
                    onClick = {
                        showWriteConfirmation = false
                        val tempPath = newArtTempPath
                        coroutineScope.launch {
                            val artBytes = when {
                                removeArt -> {
                                    if (tempPath != null) {
                                        withContext(Dispatchers.IO) { runCatching { File(tempPath).delete() } }
                                    }
                                    null
                                }
                                tempPath != null -> withContext(Dispatchers.IO) {
                                    val file = File(tempPath)
                                    try {
                                        runCatching { file.takeIf { it.exists() }?.readBytes() }.getOrNull()
                                    } finally {
                                        runCatching { file.delete() }
                                    }
                                }
                                hasInitialArt -> initial.newArtworkBytes
                                else -> null
                            }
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
                                    newArtworkBytes = artBytes,
                                    removeArtwork = removeArt,
                                ),
                            )
                        }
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
