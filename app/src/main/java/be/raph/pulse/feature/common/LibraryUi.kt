package be.raph.pulse.feature.common

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import be.raph.pulse.core.designsystem.EmptyState
import be.raph.pulse.core.designsystem.TrackRow
import be.raph.pulse.core.model.ScanProgress
import be.raph.pulse.data.database.Track

/** Audio permission state and the actions available to obtain it. */
data class LibraryAccess(
    val allowed: Boolean,
    val deniedPermanently: Boolean = false,
    val request: () -> Unit = {},
    val openSettings: () -> Unit = {},
)

@Composable
fun PermissionPanel(access: LibraryAccess, scanning: Boolean, progress: ScanProgress?, refresh: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!access.allowed) {
            Text(
                if (access.deniedPermanently) "L’accès à l’audio est refusé. Autorisez « Musique et audio » dans les réglages Android de Impulsion Music."
                else "Autorisez l’accès à l’audio pour retrouver les morceaux du téléphone. Vous pouvez modifier ce choix dans les réglages Android.",
            )
            Button(onClick = if (access.deniedPermanently) access.openSettings else access.request) {
                Text(if (access.deniedPermanently) "Ouvrir les réglages Android" else "Autoriser la musique")
            }
            if (!access.deniedPermanently) TextButton(onClick = access.openSettings) { Text("Réglages Android") }
        } else {
            Button(onClick = refresh, enabled = !scanning) { Text(if (scanning) "Analyse en cours…" else "Actualiser la musique") }
        }
        if (scanning) ScanProgressIndicator(progress)
    }
}

@Composable
fun ScanProgressIndicator(progress: ScanProgress?) {
    val total = progress?.total ?: 0
    if (total > 0) {
        val done = progress?.done ?: 0
        LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
        Text("$done / $total titres analysés", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Analyse de la bibliothèque en cours" })
    }
}

/** "Tout lire" and "Aléatoire" for a whole selection. */
@Composable
fun PlayAllRow(tracks: List<Track>, enabled: Boolean, playAll: (shuffle: Boolean) -> Unit) {
    val playable = enabled && tracks.any { it.available }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { playAll(false) }, enabled = playable) {
            Icon(Icons.Default.PlayArrow, null)
            Spacer(Modifier.width(4.dp))
            Text("Tout lire")
        }
        OutlinedButton(onClick = { playAll(true) }, enabled = playable) { Text("Aléatoire") }
    }
}

@Composable
fun MusicList(
    tracks: List<Track>,
    favorites: Set<String>,
    currentTrackId: String?,
    enabled: Boolean,
    showEmpty: Boolean,
    play: (Track) -> Unit,
    favorite: (String) -> Unit,
    more: (Track) -> Unit,
    header: @Composable () -> Unit,
    emptyTitle: String = "Aucun morceau pour le moment",
    emptyDetail: String = "Ajoutez de la musique sur ce téléphone, puis actualisez la bibliothèque.",
) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { header() } }
        if (tracks.isEmpty() && showEmpty) item { EmptyState(emptyTitle, emptyDetail) }
        items(tracks, key = { it.trackId }) { track ->
            TrackRow(track, track.trackId in favorites, currentTrackId == track.trackId, enabled, { play(track) }, { favorite(track.trackId) }, { more(track) })
        }
    }
}
