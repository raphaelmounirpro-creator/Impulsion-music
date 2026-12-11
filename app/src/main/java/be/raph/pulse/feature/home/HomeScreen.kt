package be.raph.pulse.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import be.raph.pulse.core.designsystem.*
import be.raph.pulse.core.model.Mood
import be.raph.pulse.core.model.countLabel
import be.raph.pulse.data.database.Track
import be.raph.pulse.feature.MusicViewModel
import be.raph.pulse.feature.common.LibraryAccess
import be.raph.pulse.feature.common.MusicList
import be.raph.pulse.feature.common.PermissionPanel
import be.raph.pulse.playback.PlayerState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(model: MusicViewModel, access: LibraryAccess, player: PlayerState, openStatistics: () -> Unit, openLibrary: () -> Unit, openAlbum: (String) -> Unit, more: (Track) -> Unit) {
    val index by model.library.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val recent by model.recent.collectAsStateWithLifecycle()
    val mood by model.homeMood.collectAsStateWithLifecycle()
    val moodTracks by model.moodTracks.collectAsStateWithLifecycle()
    val scanning by model.scanning.collectAsStateWithLifecycle()
    val progress by model.scanProgress.collectAsStateWithLifecycle()
    val (heading, shown) = when {
        mood != null -> mood!!.label to moodTracks
        recent.isNotEmpty() -> "Dernières écoutes" to recent
        index.recentlyAdded.isNotEmpty() -> "Ajouts récents" to index.recentlyAdded
        else -> "À écouter" to index.available.take(20)
    }
    val enabled = access.allowed && player.connected
    MusicList(shown, favorites, player.trackId, enabled, !scanning, { model.player.play(shown, it.trackId) }, model::favorite, more, header = {
        Text("Votre musique.\nVotre univers.", style = MaterialTheme.typography.headlineLarge)
        Text("Sur ce téléphone · ${countLabel(index.available.size, "titre", "titres")}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        PermissionPanel(access, scanning, progress) { model.refresh() }
        if (player.trackId != null) {
            FeatureCard("Reprendre l’écoute", player.title, player.artist, if (player.playing) "Mettre en pause" else "Reprendre ${player.title}", player.playing, player.connected, model.player::toggle)
        } else if (index.available.isNotEmpty()) {
            FeatureCard("Lecture aléatoire", "Toute votre bibliothèque", countLabel(index.available.size, "titre", "titres"), "Lire toute la bibliothèque au hasard", false, enabled) {
                model.player.playAll(index.available, shuffle = true)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = openStatistics) { Text("Vos écoutes") }
            OutlinedButton(onClick = openLibrary) { Text("Bibliothèque") }
        }
        if (index.albums.isNotEmpty()) {
            Text("Votre collection", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // No item keys: the row stays at its start when albums are added during a scan.
                items(index.albums.take(12)) { album -> AlbumRecord(album.cover, album.title, countLabel(album.tracks.size, "titre", "titres"), { openAlbum(album.key) }) }
            }
        }
        Text("Mix selon l’humeur", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Mood.entries.forEach { value -> FilterChip(mood == value, onClick = { model.homeMood.value = if (mood == value) null else value }, label = { Text(value.label) }) }
        }
        if (mood != null && moodTracks.isEmpty()) Text("Classez vos titres depuis leur menu d’actions pour composer ce mix.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(heading, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    })
}

@Composable
private fun FeatureCard(label: String, title: String, detail: String, actionDescription: String, playing: Boolean, enabled: Boolean, action: () -> Unit) {
    GlassSurface(Modifier.fillMaxWidth()) {
        Row(
            Modifier.background(Brush.linearGradient(listOf(Color(0xFF7136A7).copy(alpha = .6f), Color(0xFF325E91).copy(alpha = .45f)))).padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, style = MaterialTheme.typography.titleLarge)
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            FilledIconButton(onClick = action, enabled = enabled, modifier = Modifier.size(56.dp)) {
                Icon(if (playing) PauseIcon else Icons.Default.PlayArrow, actionDescription)
            }
        }
    }
}
