package be.raph.pulse.feature.search

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import be.raph.pulse.data.database.Track
import be.raph.pulse.feature.MusicViewModel
import be.raph.pulse.feature.common.LibraryAccess
import be.raph.pulse.feature.common.MusicList
import be.raph.pulse.feature.common.PermissionPanel
import be.raph.pulse.playback.PlayerState

@Composable
fun SearchScreen(model: MusicViewModel, access: LibraryAccess, player: PlayerState, more: (Track) -> Unit) {
    val query by model.query.collectAsStateWithLifecycle()
    val results by model.results.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val scanning by model.scanning.collectAsStateWithLifecycle()
    val progress by model.scanProgress.collectAsStateWithLifecycle()
    MusicList(results, favorites, player.trackId, access.allowed && player.connected, !scanning, { model.player.play(results, it.trackId) }, model::favorite, more, header = {
        Text("Retrouvez un morceau", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(query, { model.query.value = it }, Modifier.fillMaxWidth(), label = { Text("Titre, artiste ou album") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
        if (!access.allowed) PermissionPanel(access, scanning, progress) { model.refresh() }
        if (results.size == 500) Text("500 résultats affichés. Précisez votre recherche.")
    }, emptyTitle = if (query.isBlank()) "Toute votre musique" else "Aucun résultat", emptyDetail = "La recherche porte sur les titres, artistes et albums présents dans votre bibliothèque.")
}
