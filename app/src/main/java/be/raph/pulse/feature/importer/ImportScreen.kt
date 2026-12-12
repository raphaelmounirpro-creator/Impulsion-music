package be.raph.pulse.feature.importer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import be.raph.pulse.core.designsystem.GlassSurface
import be.raph.pulse.core.designsystem.duration
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.download.AudioFormat
import be.raph.pulse.data.download.DownloadJob
import be.raph.pulse.data.download.MusicFolder
import be.raph.pulse.data.download.JobState
import be.raph.pulse.data.download.Presence

@Composable
fun ImportScreen(model: ImportViewModel, library: List<Track>, snackbar: SnackbarHostState) {
    val link by model.link.collectAsStateWithLifecycle()
    val analyzing by model.analyzing.collectAsStateWithLifecycle()
    val analysis by model.analysis.collectAsStateWithLifecycle()
    val selected by model.selected.collectAsStateWithLifecycle()
    val format by model.format.collectAsStateWithLifecycle()
    val jobs by model.jobs.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val version by model.engineVersion.collectAsStateWithLifecycle()
    val updating by model.updating.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    var estimate by remember { mutableStateOf<SpaceEstimate?>(null) }
    var showPlaylistHelp by rememberSaveable { mutableStateOf(false) }
    if (showPlaylistHelp) PlaylistHelp { showPlaylistHelp = false }
    val listPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { model.importList(it, library) } }
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    val shared by model.sharedLink.collectAsStateWithLifecycle()
    // A shared link only fills the field: nothing goes out until the user presses "Analyser".
    LaunchedEffect(shared) { model.takeSharedLink() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); model.message.value = null } }

    // Android 8–9 needs the storage permission to write in Music; Android 13+ asks before showing notifications.
    val storage = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (!storage || result[Manifest.permission.WRITE_EXTERNAL_STORAGE] == true) model.download()
        else model.message.value = "Autorisez le stockage pour enregistrer la musique."
    }
    fun startDownload() {
        val needed = buildList {
            if (storage) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isEmpty()) model.download() else permissions.launch(needed.toTypedArray())
    }
    fun requestDownload() {
        estimate = model.estimate()
        if (estimate == null) startDownload()
    }
    estimate?.let { current ->
        AlertDialog(
            onDismissRequest = { estimate = null },
            title = { Text("Télécharger ${current.files} titres ?") },
            text = {
                Text(
                    "Taille estimée des fichiers : ${bytes(current.bytes)}.\n" +
                        (if (current.freeBytes > 0) "Espace libre sur le téléphone : ${bytes(current.freeBytes)}.\n" else "") +
                        (if (!current.enough) "L’espace libre risque de ne pas suffire.\n" else "") +
                        "L’estimation dépend de la durée annoncée et du format ; la taille réelle varie selon les sources.",
                )
            },
            confirmButton = { TextButton(onClick = { estimate = null; startDownload() }) { Text("Télécharger") } },
            dismissButton = { TextButton(onClick = { estimate = null }) { Text("Annuler") } },
        )
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GlassSurface(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Ajouter de la musique", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Collez ou partagez un lien YouTube, YouTube Music, SoundCloud ou Bandcamp. Pour Spotify et Deezer, choisissez un artiste, un titre, un album ou une playlist.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { showPlaylistHelp = true }) { Text("Partager une playlist Spotify ou Deezer") }
                    OutlinedTextField(
                        value = link, onValueChange = { model.link.value = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Lien") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { model.analyze(library) }),
                        trailingIcon = { if (link.isNotEmpty()) IconButton(onClick = { model.link.value = "" }) { Icon(Icons.Default.Close, "Effacer le lien") } },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
                                    ?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let { model.link.value = it }
                            }
                        }) { Text("Coller") }
                        if (analyzing) OutlinedButton(onClick = model::cancelAnalysis) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("Arrêter")
                        } else Button(onClick = { model.analyze(library) }, enabled = link.isNotBlank()) { Text("Analyser") }
                    }
                    OutlinedButton(
                        onClick = { listPicker.launch(arrayOf("text/*", "audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "application/x-mpegurl", "application/octet-stream")) },
                        enabled = !analyzing,
                    ) { Text("Importer une liste TXT ou M3U") }
                    if (analyzing) Text(progress ?: "Analyse en cours… (le premier lancement prépare le moteur, quelques secondes)", style = MaterialTheme.typography.bodySmall)
                    Text("Format", style = MaterialTheme.typography.labelLarge)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioFormat.entries.forEach { FilterChip(format == it, onClick = { model.chooseFormat(it) }, label = { Text(it.label) }) }
                    }
                }
            }
        }

        analysis?.let { current ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(current.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val known = current.candidates.count { it.inLibrary }
                    Text(
                        "${current.candidates.size} titre(s)" + (if (known > 0) " · $known déjà dans la bibliothèque (décoché)" else ""),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    current.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = ::requestDownload, enabled = selected.isNotEmpty()) { Text("Télécharger (${selected.size})") }
                        TextButton(onClick = { model.selectAll(selected.size < current.candidates.size) }) {
                            Text(if (selected.size < current.candidates.size) "Tout cocher" else "Tout décocher")
                        }
                    }
                }
            }
            items(current.candidates, key = { "c:" + it.item.key }) { candidate ->
                Row(
                    Modifier.fillMaxWidth().clickable { model.toggle(candidate.item.key) }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(candidate.item.key in selected, onCheckedChange = { model.toggle(candidate.item.key) })
                    Column(Modifier.weight(1f)) {
                        Text(candidate.item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val details = listOfNotNull(
                            candidate.item.artist.takeIf { it.isNotBlank() },
                            candidate.item.durationMs.takeIf { it > 0 }?.let(::duration),
                            when (candidate.presence) {
                                Presence.SAME_ISRC -> "déjà présent (même ISRC)"
                                Presence.SAME_SONG -> "déjà présent"
                                Presence.NONE -> null
                            },
                        ).joinToString(" · ")
                        Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (jobs.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val done = jobs.count { it.state is JobState.Done }
                    Text("Téléchargements · $done/${jobs.size}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (jobs.any { it.state == JobState.Interrupted }) TextButton(onClick = model::resumeInterrupted) { Text("Tout reprendre") }
                    if (jobs.any { it.unfinishedWork }) TextButton(onClick = model::cancelAll) { Text("Tout annuler") }
                    if (jobs.any { it.finished }) TextButton(onClick = model::clearFinished) { Text("Effacer terminés") }
                }
            }
            items(jobs.asReversed(), key = { it.id }) { job -> JobRow(job, model) }
        }

        item {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Les fichiers sont enregistrés dans Musique/${MusicFolder.NAME} et apparaissent dans la bibliothèque. " +
                        "Spotify et Deezer servent seulement à identifier les titres : le son provient de la source trouvée (titre, artiste et durée vérifiés). " +
                        "Téléchargez uniquement des contenus que vous avez le droit d’enregistrer.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Moteur yt-dlp ${version ?: "—"}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = model::updateEngine, enabled = !updating) {
                        if (updating) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Refresh, null)
                        Spacer(Modifier.width(6.dp)); Text("Mettre à jour")
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistHelp(close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Partager une playlist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Depuis Deezer", style = MaterialTheme.typography.titleSmall)
                Text("Ouvrez la playlist. Touchez l’icône de partage ou les trois points à côté du nom de la playlist, puis Partager.")
                Text("Depuis Spotify", style = MaterialTheme.typography.titleSmall)
                Text("Ouvrez la playlist et touchez les trois points en haut de la liste, puis Partager.")
                Text("Partage direct", style = MaterialTheme.typography.titleSmall)
                Text("Dans le menu de partage, ouvrez Plus si nécessaire. Choisissez Impulsion Music, puis touchez Analyser.")
                Text("Copier et coller", style = MaterialTheme.typography.titleSmall)
                Text("Si Impulsion Music n’apparaît pas, choisissez Copier le lien. Revenez dans Importer et touchez Coller, puis Analyser.")
                Text("Avec Chrome", style = MaterialTheme.typography.titleSmall)
                Text("Saisissez deezer.com ou open.spotify.com. Si nécessaire, activez ⋮ → Version ordinateur. Ouvrez la playlist et copiez son adresse.")
                Text("Gardez votre application installée. Utilisez une playlist publique. Le lien complet contient /playlist/. Un lien /track/ ne partage qu’un titre.")
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Fermer") } },
    )
}

private fun bytes(value: Long): String =
    if (value >= 1L shl 30) "%.1f Go".format(value / (1L shl 30).toDouble()) else "${value / (1L shl 20)} Mo"

@Composable
private fun JobRow(job: DownloadJob, model: ImportViewModel) {
    GlassSurface(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(job.item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val state = job.state
                val status = when (state) {
                    JobState.Waiting -> "En attente · ${job.format.label}"
                    JobState.Searching -> "Recherche de la meilleure source…"
                    is JobState.Downloading -> "${state.source} · ${(state.progress * 100).toInt()} %" + if (state.progress >= 1f) " · conversion ${job.format.label}" else ""
                    is JobState.Done -> "Ajouté · ${state.path}"
                    is JobState.Failed -> state.reason
                    JobState.Cancelled -> "Annulé"
                    JobState.Interrupted -> "Interrompu à l'arrêt de l'app · appuyez sur Reprendre"
                }
                Text(
                    status, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (state is JobState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when (state) {
                    JobState.Searching -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    is JobState.Downloading -> LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                    else -> Unit
                }
            }
            when (job.state) {
                is JobState.Failed, JobState.Cancelled, JobState.Interrupted -> IconButton(onClick = { model.retry(job.id) }) {
                    Icon(Icons.Default.Refresh, if (job.state == JobState.Interrupted) "Reprendre" else "Réessayer")
                }
                is JobState.Done -> Unit
                else -> IconButton(onClick = { model.cancel(job.id) }) { Icon(Icons.Default.Close, "Annuler") }
            }
        }
    }
}
