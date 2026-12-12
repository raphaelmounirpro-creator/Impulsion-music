package be.raph.pulse.feature.edit

import android.Manifest
import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.download.AudioFormat
import be.raph.pulse.data.edit.AudioEditRules
import be.raph.pulse.data.edit.FileTags

/** Shows the final message of [model] through [notify] and closes the dialog. */
@Composable
private fun CloseOnResult(model: AudioEditViewModel, notify: (String) -> Unit, close: () -> Unit) {
    val result by model.result.collectAsStateWithLifecycle()
    LaunchedEffect(result) {
        result?.let { notify(it); model.consumeResult(); close() }
    }
}

/** Title, artist, album and cover written into the file itself, without re-encoding (from AudioForge). */
@Composable
fun EditTagsDialog(track: Track, model: AudioEditViewModel, notify: (String) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val busy by model.busy.collectAsStateWithLifecycle()
    val permission by model.permission.collectAsStateWithLifecycle()
    var title by remember(track.trackId) { mutableStateOf(track.title) }
    var artist by remember(track.trackId) { mutableStateOf(track.artist) }
    var album by remember(track.trackId) { mutableStateOf(track.album) }
    var cover by remember(track.trackId) { mutableStateOf<Uri?>(null) }
    var coverError by remember { mutableStateOf<String?>(null) }
    val withCover = AudioEditRules.acceptsCover(model.extension(track))

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { model.onPermission(it.resultCode == Activity.RESULT_OK) }
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), model::onPermission)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val type = context.contentResolver.getType(uri)
        if (type == "image/jpeg" || type == "image/png") { cover = uri; coverError = null } else coverError = "Choisissez une image JPEG ou PNG."
    }
    LaunchedEffect(permission) {
        when (val request = permission) {
            is EditPermission.Consent -> consent.launch(IntentSenderRequest.Builder(request.sender).build())
            EditPermission.Storage -> storage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            null -> Unit
        }
    }
    CloseOnResult(model, notify, close)

    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("Modifier le fichier") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Titre") }, singleLine = true, enabled = !busy)
                OutlinedTextField(artist, { artist = it }, label = { Text("Artiste") }, singleLine = true, enabled = !busy)
                OutlinedTextField(album, { album = it }, label = { Text("Album") }, singleLine = true, enabled = !busy)
                if (withCover) {
                    OutlinedButton(onClick = { picker.launch("image/*") }, enabled = !busy) { Text(if (cover == null) "Choisir une pochette" else "Pochette choisie ✓") }
                } else {
                    Text("La pochette ne peut pas être modifiée dans ce format (MP3, M4A et FLAC seulement).", style = MaterialTheme.typography.bodySmall)
                }
                coverError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Text(
                    "Les informations sont écrites dans le fichier, sans conversion audio (256 Mio maximum). Android peut demander votre accord. " +
                        "Favoris, playlists et écoutes sont conservés.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { model.saveTags(track, FileTags(title, artist, album), cover) }, enabled = !busy && title.isNotBlank() && artist.isNotBlank()) {
                Text("Enregistrer dans le fichier")
            }
        },
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Text("Annuler") } },
    )
}

/** Re-encodes the file into another format; the copy goes to Music/Impulsion and the original stays. */
@Composable
fun ConvertDialog(track: Track, model: AudioEditViewModel, notify: (String) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val busy by model.busy.collectAsStateWithLifecycle()
    var format by remember { mutableStateOf(AudioFormat.MP3) }
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) model.convert(track, format) else notify("Autorisez le stockage pour enregistrer la copie.")
    }
    CloseOnResult(model, notify, close)
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("Convertir « ${track.title} »") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AudioFormat.entries.forEach { option ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = format == option, onClick = { format = option }, enabled = !busy)
                        Text(option.label)
                    }
                }
                Text(
                    "Une copie est créée dans Musique/Impulsion ; le fichier d’origine n’est pas modifié. " +
                        "Convertir vers un format compressé ne restaure pas une qualité perdue.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = {
            if (android.os.Build.VERSION.SDK_INT < 29 &&
                context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) storage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else model.convert(track, format)
        }, enabled = !busy) { Text("Convertir") } },
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Text("Annuler") } },
    )
}
