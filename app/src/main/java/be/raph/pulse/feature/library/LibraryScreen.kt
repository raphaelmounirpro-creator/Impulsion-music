package be.raph.pulse.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import be.raph.pulse.core.designsystem.*
import be.raph.pulse.core.model.TrackSort
import be.raph.pulse.core.model.countLabel
import be.raph.pulse.data.database.Track
import be.raph.pulse.feature.MusicViewModel
import be.raph.pulse.feature.common.*
import be.raph.pulse.playback.PlayerState

private enum class LibraryFilter(val label: String) { Tracks("Titres"), Albums("Albums"), Artists("Artistes"), Favorites("Favoris"), Unavailable("Indisponibles") }

@Composable
fun LibraryScreen(model: MusicViewModel, access: LibraryAccess, player: PlayerState, more: (Track) -> Unit) {
    val index by model.library.collectAsStateWithLifecycle()
    val sorted by model.sortedTracks.collectAsStateWithLifecycle()
    val sort by model.trackSort.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val scanning by model.scanning.collectAsStateWithLifecycle()
    val progress by model.scanProgress.collectAsStateWithLifecycle()
    val requestedAlbum by model.openAlbum.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.Tracks) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(requestedAlbum) {
        requestedAlbum?.let {
            filter = LibraryFilter.Albums
            group = it
            model.openAlbum.value = null
        }
    }
    LaunchedEffect(index.unavailable.isEmpty()) { if (filter == LibraryFilter.Unavailable && index.unavailable.isEmpty()) filter = LibraryFilter.Tracks }
    BackHandler(enabled = group != null) { group = null }
    val enabled = access.allowed && player.connected
    val filters: @Composable () -> Unit = {
        LibraryFilters(filter, index.unavailable.size) {
            filter = it
            group = null
        }
    }
    val permission: @Composable () -> Unit = { PermissionPanel(access, scanning, progress) { model.refresh() } }

    if (filter == LibraryFilter.Albums && group == null) {
        AlbumCollection(index.albums, { group = it }) { filters(); permission() }
        return
    }
    if (filter == LibraryFilter.Artists && group == null) {
        ArtistList(index.artists, { group = it }) { filters(); permission() }
        return
    }
    val album = index.album(group).takeIf { filter == LibraryFilter.Albums }
    val artist = index.artist(group).takeIf { filter == LibraryFilter.Artists }
    if (group != null && album == null && artist == null) {
        // The album or artist no longer exists after a scan (ignored while the library is still loading).
        if (index.available.isNotEmpty()) LaunchedEffect(group) { group = null }
        return
    }
    // Hidden identical copies are already left out of the index; unavailable favorites follow the present ones.
    val favoriteTracks = remember(sorted, index.unavailable, favorites) { (sorted + index.unavailable).filter { it.trackId in favorites } }
    val shown = album?.tracks ?: artist?.tracks ?: when (filter) {
        LibraryFilter.Favorites -> favoriteTracks
        LibraryFilter.Unavailable -> index.unavailable
        else -> sorted
    }
    MusicList(shown, favorites, player.trackId, enabled, !scanning, { model.player.play(shown, it.trackId) }, model::favorite, more, header = {
        when {
            album != null -> {
                Text(album.title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Text(listOfNotNull(album.artist, album.year.takeIf { it > 0 }?.toString(), countLabel(album.tracks.size, "titre", "titres")).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { group = null }) { Text("Tous les albums") }
            }
            artist != null -> {
                Text(artist.name, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Text(countLabel(artist.tracks.size, "titre", "titres"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { group = null }) { Text("Tous les artistes") }
            }
            else -> {
                Text("Bibliothèque", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                filters()
                permission()
                if (filter != LibraryFilter.Unavailable) SortMenu(sort, model::sortTracks)
            }
        }
        if (filter == LibraryFilter.Unavailable) {
            Text(
                "Ces titres ne sont plus trouvés sur le téléphone. Leurs favoris et playlists sont conservés. Depuis le menu d’un titre, reliez-le à un fichier présent ou retirez-le.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            PlayAllRow(shown, enabled) { shuffle -> model.player.playAll(shown, shuffle) }
        }
    }, emptyTitle = if (filter == LibraryFilter.Favorites) "Aucun favori" else "Votre bibliothèque vous attend",
        emptyDetail = if (filter == LibraryFilter.Favorites) "Touchez le cœur d’un titre pour le retrouver ici." else "Ajoutez des fichiers musicaux au téléphone, puis actualisez.")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryFilters(selected: LibraryFilter, unavailable: Int, select: (LibraryFilter) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LibraryFilter.entries.filter { it != LibraryFilter.Unavailable || unavailable > 0 }.forEach { value ->
            FilterChip(selected == value, onClick = { select(value) }, label = { Text(if (value == LibraryFilter.Unavailable) "${value.label} ($unavailable)" else value.label) })
        }
    }
}

@Composable
private fun SortMenu(current: TrackSort, select: (TrackSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = "Trier les titres, actuellement par ${current.label}" }) {
            Text("Trier : ${current.label}")
            Icon(Icons.Default.KeyboardArrowDown, null)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            TrackSort.entries.forEach { sort ->
                val chosen = sort == current
                DropdownMenuItem(
                    text = { Text(sort.label) },
                    onClick = { open = false; if (!chosen) select(sort) },
                    leadingIcon = { if (chosen) Icon(Icons.Default.Check, null) },
                    modifier = Modifier.semantics { selected = chosen },
                )
            }
        }
    }
}

@Composable
private fun AlbumCollection(albums: List<AlbumGroup>, open: (String) -> Unit, header: @Composable () -> Unit) {
    LazyVerticalGrid(
        GridCells.Adaptive(156.dp),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                header()
                Text("Collection de vinyles", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            }
        }
        if (albums.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyState("Votre collection vous attend", "Les albums de votre téléphone apparaîtront ici après l’analyse.") }
        items(albums, key = { it.key }) { album ->
            GlassSurface { AlbumRecord(album.cover, album.title, "${album.artist} · ${countLabel(album.tracks.size, "titre", "titres")}", { open(album.key) }, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun ArtistList(artists: List<ArtistGroup>, open: (String) -> Unit, header: @Composable () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { header() } }
        if (artists.isEmpty()) item { EmptyState("Votre bibliothèque vous attend", "Ajoutez des fichiers musicaux au téléphone, puis actualisez.") }
        items(artists, key = { it.name }) { artist ->
            ListItem(
                headlineContent = { Text(artist.name) },
                supportingContent = { Text(countLabel(artist.tracks.size, "titre", "titres")) },
                leadingContent = { Artwork(artist.tracks.first().artworkUri, Modifier.size(56.dp), artist.tracks.first().contentUri, artist.tracks.first().scanStamp, coverPath = artist.tracks.first().coverPath) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClickLabel = "Ouvrir ${artist.name}") { open(artist.name) },
            )
        }
    }
}
