package be.raph.pulse.feature.metadata

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import be.raph.pulse.core.designsystem.GlassSurface
import be.raph.pulse.core.model.UNKNOWN_ALBUM
import be.raph.pulse.core.model.UNKNOWN_ARTIST
import be.raph.pulse.core.model.countLabel
import be.raph.pulse.data.database.MetadataLookup
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.metadata.MetadataEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Passes the view model's one-shot messages to [notify] (the app's snackbar). */
@Composable
private fun ForwardMessages(model: MetadataViewModel, notify: (String) -> Unit) {
    val error by model.error.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    LaunchedEffect(error, notice) {
        error?.let { notify(it); model.error.value = null }
        notice?.let { notify(it); model.notice.value = null }
    }
}

/** « Métadonnées musicales » in the settings: options, analysis with its progress, proposals and cover cache. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetadataSettings(model: MetadataViewModel, notify: (String) -> Unit) {
    val autoLookup by model.autoLookup.collectAsStateWithLifecycle()
    val autoCovers by model.autoCovers.collectAsStateWithLifecycle()
    val wifiOnly by model.wifiOnly.collectAsStateWithLifecycle()
    val analysis by model.analysis.collectAsStateWithLifecycle()
    val counts by model.counts.collectAsStateWithLifecycle()
    val pending by model.pending.collectAsStateWithLifecycle()
    val cacheBytes by model.coverCacheBytes.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    ForwardMessages(model, notify)
    LaunchedEffect(Unit) { model.refreshCacheSize() }

    Text(
        "Facultatif : complète titres, albums, années et pochettes avec MusicBrainz et Cover Art Archive, gratuits et sans compte. " +
            "Seuls le titre, l’artiste et l’album sont envoyés, jamais vos fichiers. La lecture reste entièrement hors ligne.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    GlassSurface {
        Column {
            Option("Recherche automatique", "Les nouveaux titres incomplets sont recherchés après chaque actualisation.", autoLookup, model::setAutoLookup)
            Option("Pochettes automatiques", "Une pochette manquante est téléchargée pour les titres identifiés.", autoCovers, model::setAutoCovers)
            Option("Wi-Fi uniquement", "Aucune recherche sur les données mobiles.", wifiOnly, model::setWifiOnly)
        }
    }
    val running = analysis?.running == true
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = model::completeMissing, enabled = !running) { Text("Compléter les infos manquantes") }
        OutlinedButton(onClick = model::analyzeLibrary, enabled = !running) { Text("Analyser toute la bibliothèque") }
        if (running) TextButton(onClick = model::cancelAnalysis) { Text("Arrêter") }
    }
    analysis?.let { state ->
        if (state.running && state.waitingForNetwork && state.total == 0) {
            Text(if (wifiOnly) "En attente d’un réseau Wi-Fi…" else "En attente d’une connexion Internet…")
        } else {
            if (state.running) {
                val fraction = if (state.total > 0) state.done.toFloat() / state.total else 0f
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Analyse des métadonnées : ${state.done} sur ${state.total}" })
            }
            Text(
                "${state.done} / ${state.total} · ${countLabel(state.identified, "identifié", "identifiés")} · " +
                    "${countLabel(state.pending, "à valider", "à valider")} · ${countLabel(state.failed, "sans résultat", "sans résultat")}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    val identified = counts[MetadataLookup.IDENTIFIED] ?: 0
    val notFound = (counts[MetadataLookup.NOT_FOUND] ?: 0) + (counts[MetadataLookup.FAILED] ?: 0)
    if (identified + notFound > 0) {
        Text("Au total : ${countLabel(identified, "titre identifié", "titres identifiés")} · ${countLabel(notFound, "sans résultat", "sans résultat")}.")
    }
    if (pending.isNotEmpty()) {
        Text("Propositions à valider (${pending.size})", style = MaterialTheme.typography.titleMedium)
        pending.take(MAX_SHOWN_PROPOSALS).forEach { item ->
            GlassSurface(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Actuel : ${item.track.title} · ${item.track.artist}", style = MaterialTheme.typography.bodySmall)
                    val proposal = item.proposal
                    Text(
                        listOf(proposal.title, proposal.artist, proposal.album, proposal.year.takeIf { it > 0 }?.toString().orEmpty())
                            .filter(String::isNotBlank).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { model.accept(item) }, enabled = !busy) { Text("Accepter") }
                        TextButton(onClick = { model.reject(item) }, enabled = !busy) { Text("Refuser") }
                    }
                }
            }
        }
        if (pending.size > MAX_SHOWN_PROPOSALS) Text("Les ${pending.size - MAX_SHOWN_PROPOSALS} suivantes apparaîtront ensuite.", style = MaterialTheme.typography.bodySmall)
    }
    Text("Cache des pochettes : ${megabytes(cacheBytes)}", style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { confirmClear = true }, enabled = cacheBytes > 0 && !busy) { Text("Vider le cache des pochettes") }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Vider le cache des pochettes ?") },
            text = { Text("Les pochettes des fichiers et des dossiers reviennent à la prochaine actualisation. Les pochettes en ligne ou choisies à la main devront être recherchées de nouveau.") },
            confirmButton = { TextButton(onClick = { model.clearCovers(); confirmClear = false }) { Text("Vider") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun Option(title: String, detail: String, checked: Boolean, change: (Boolean) -> Unit) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        trailingContent = { Switch(checked, change, modifier = Modifier.semantics { contentDescription = title }) },
    )
}

/**
 * Corrects the information shown by Impulsion Music. The audio file is not modified; the correction survives
 * rescans and can be undone with « Rétablir ».
 */
@Composable
fun MetadataEditDialog(track: Track, model: MetadataViewModel, notify: (String) -> Unit, close: () -> Unit) {
    val busy by model.busy.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    var title by remember(track.trackId) { mutableStateOf(track.title) }
    var artist by remember(track.trackId) { mutableStateOf(track.artist.takeUnless { it == UNKNOWN_ARTIST }.orEmpty()) }
    var album by remember(track.trackId) { mutableStateOf(track.album.takeUnless { it == UNKNOWN_ALBUM }.orEmpty()) }
    var albumArtist by remember(track.trackId) { mutableStateOf(track.albumArtist) }
    var genre by remember(track.trackId) { mutableStateOf(track.genre) }
    var year by remember(track.trackId) { mutableStateOf(track.year.takeIf { it > 0 }?.toString().orEmpty()) }
    // A saved change or a reset closes the dialog; an error stays visible in it.
    LaunchedEffect(notice) { notice?.let { notify(it); model.notice.value = null; close() } }

    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("Modifier les informations") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Titre") }, singleLine = true, enabled = !busy)
                OutlinedTextField(artist, { artist = it }, label = { Text("Artiste") }, singleLine = true, enabled = !busy)
                OutlinedTextField(album, { album = it }, label = { Text("Album") }, singleLine = true, enabled = !busy)
                OutlinedTextField(albumArtist, { albumArtist = it }, label = { Text("Artiste de l’album") }, singleLine = true, enabled = !busy)
                OutlinedTextField(genre, { genre = it }, label = { Text("Genre") }, singleLine = true, enabled = !busy)
                OutlinedTextField(
                    year, { value -> year = value.filter(Char::isDigit).take(4) }, label = { Text("Année") }, singleLine = true, enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Text(
                    "Seul l’affichage dans Impulsion Music change : le fichier audio n’est pas modifié et la correction est gardée après chaque actualisation.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = { model.error.value = null; model.reset(track) }, enabled = !busy) { Text("Rétablir les informations du fichier") }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                model.error.value = null
                model.edit(track, MetadataEdit(title, artist, album, albumArtist, genre, year.toIntOrNull() ?: 0))
            }, enabled = !busy && title.isNotBlank()) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Text("Annuler") } },
    )
}

/** Chooses the cover shown for [track]: an image from the phone or one found on Cover Art Archive. */
@Composable
fun CoverDialog(track: Track, model: MetadataViewModel, notify: (String) -> Unit, close: () -> Unit) {
    val busy by model.busy.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val choices by model.coverChoices.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { saving = true; model.chooseLocalCover(track, it) }
    }
    DisposableEffect(track.trackId) {
        model.coverChoices.value = null
        onDispose { model.coverChoices.value = null }
    }
    // A saved cover closes the dialog; search results and errors stay visible in it.
    LaunchedEffect(notice) {
        val message = notice ?: return@LaunchedEffect
        model.notice.value = null
        if (saving) { notify(message); close() } else info = message
    }
    LaunchedEffect(error) { if (error != null) saving = false }

    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("Changer la pochette") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${track.title} · ${track.album}", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { picker.launch("image/*") }, enabled = !busy) { Text("Image du téléphone") }
                    OutlinedButton(onClick = { info = null; model.error.value = null; model.searchCovers(track) }, enabled = !busy) { Text("Chercher en ligne") }
                }
                Text(
                    "La recherche envoie seulement l’album et l’artiste à MusicBrainz. Le fichier audio n’est pas modifié.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                info?.let { Text(it) }
                choices?.takeIf { it.isNotEmpty() }?.chunked(3)?.forEachIndexed { row, images ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        images.forEachIndexed { column, bytes ->
                            CoverChoice(bytes, "Pochette ${row * 3 + column + 1}", enabled = !busy) { saving = true; model.pickCover(track, bytes) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close, enabled = !busy) { Text("Fermer") } },
    )
}

@Composable
private fun CoverChoice(bytes: ByteArray, label: String, enabled: Boolean, choose: () -> Unit) {
    val image by produceState<Bitmap?>(null, bytes) { value = withContext(Dispatchers.Default) { thumbnail(bytes) } }
    Box(
        Modifier.size(80.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, onClickLabel = "Choisir", onClick = choose)
            .semantics { contentDescription = label },
    ) {
        image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** Small preview of a downloaded cover, decoded at reduced size to spare memory. */
private fun thumbnail(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= THUMBNAIL_PX && bounds.outHeight / (sample * 2) >= THUMBNAIL_PX) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

private fun megabytes(bytes: Long) = if (bytes < 1024 * 1024) "${bytes / 1024} Ko" else "%.1f Mo".format(bytes / (1024.0 * 1024))

private const val MAX_SHOWN_PROPOSALS = 20
private const val THUMBNAIL_PX = 200
