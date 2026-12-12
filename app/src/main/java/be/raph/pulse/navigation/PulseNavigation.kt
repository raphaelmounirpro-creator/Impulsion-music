package be.raph.pulse.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import be.raph.pulse.core.designsystem.*
import be.raph.pulse.core.model.Mood
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.repository.M3U_SOURCE
import be.raph.pulse.feature.MusicViewModel
import be.raph.pulse.feature.common.LibraryAccess
import be.raph.pulse.feature.edit.AudioEditViewModel
import be.raph.pulse.feature.edit.ConvertDialog
import be.raph.pulse.feature.edit.EditTagsDialog
import be.raph.pulse.feature.metadata.CoverDialog
import be.raph.pulse.feature.metadata.MetadataEditDialog
import be.raph.pulse.feature.home.HomeScreen
import be.raph.pulse.feature.importer.ImportScreen
import be.raph.pulse.feature.importer.ImportViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import be.raph.pulse.feature.library.LibraryScreen
import be.raph.pulse.feature.player.PlayerScreen
import be.raph.pulse.feature.playlists.PlaylistsScreen
import be.raph.pulse.feature.search.SearchScreen
import be.raph.pulse.feature.settings.EqualizerScreen
import be.raph.pulse.feature.settings.SettingsScreen
import be.raph.pulse.feature.settings.SettingsViewModel
import be.raph.pulse.feature.statistics.StatisticsScreen

private object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val SEARCH = "search"
    const val PLAYLISTS = "playlists"
    const val PLAYER = "player"
    const val STATISTICS = "statistics"
    const val SETTINGS = "settings"
    const val EQUALIZER = "equalizer"
    const val IMPORT = "import"
    val secondary = setOf(PLAYER, STATISTICS, SETTINGS, EQUALIZER)
}

private data class Destination(val route: String, val label: String, val icon: ImageVector)

private val destinations = listOf(
    Destination(Routes.HOME, "Accueil", Icons.Default.Home),
    Destination(Routes.LIBRARY, "Musique", NoteIcon),
    Destination(Routes.SEARCH, "Recherche", Icons.Default.Search),
    Destination(Routes.PLAYLISTS, "Playlists", PlaylistIcon),
    Destination(Routes.IMPORT, "Importer", DownloadIcon),
)

@Composable
fun PulseNavigation(model: MusicViewModel, settings: SettingsViewModel, access: LibraryAccess) {
    PulseBackdrop { BoxWithConstraints { PulseScaffold(model, settings, access, maxWidth >= 600.dp) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PulseScaffold(model: MusicViewModel, settings: SettingsViewModel, access: LibraryAccess, wide: Boolean) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: Routes.HOME
    val player by model.player.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var actions by remember { mutableStateOf<Track?>(null) }
    UserMessages(model, settings, snackbar)
    val importer: ImportViewModel = viewModel()
    val shared by importer.sharedLink.collectAsStateWithLifecycle()
    LaunchedEffect(shared) { if (shared != null && route != Routes.IMPORT) nav.navigate(Routes.IMPORT) { launchSingleTop = true } }
    fun navigate(target: String) = nav.navigate(target) {
        launchSingleTop = true
        popUpTo(Routes.HOME) { saveState = true }
        restoreState = true
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { Text(title(route), modifier = Modifier.semantics { heading() }) },
                navigationIcon = { if (route in Routes.secondary) IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
                actions = { if (route != Routes.PLAYER && route != Routes.SETTINGS) IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) { Icon(Icons.Default.Settings, "Paramètres") } },
            )
        },
        bottomBar = {
            if (route != Routes.PLAYER) Column {
                player.playbackError?.let { PlaybackErrorBanner(it, model.player::retry, model.player::skipFailed, Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
                if (player.trackId != null) MiniPlayer(player, model.player) { nav.navigate(Routes.PLAYER) }
                if (!wide) NavigationBar(containerColor = Color(0xFF211D36)) {
                    destinations.forEach { item ->
                        NavigationBarItem(
                            selected = route == item.route,
                            onClick = { navigate(item.route) },
                            icon = { Icon(item.icon, null) },
                            label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Row(Modifier.padding(padding)) {
            if (wide && route != Routes.PLAYER) NavigationRail(containerColor = Color.Transparent) {
                destinations.forEach { item -> NavigationRailItem(selected = route == item.route, onClick = { navigate(item.route) }, icon = { Icon(item.icon, null) }, label = { Text(item.label) }) }
            }
            PulseNavHost(nav, model, settings, importer, snackbar, access, player, Modifier.weight(1f), { navigate(it) }) { actions = it }
        }
    }
    actions?.let { track -> TrackActions(track, model, access, player.connected, player.trackId) { actions = null } }
}

@Composable
private fun PulseNavHost(
    nav: NavHostController, model: MusicViewModel, settings: SettingsViewModel, importer: ImportViewModel, snackbar: SnackbarHostState, access: LibraryAccess, player: be.raph.pulse.playback.PlayerState,
    modifier: Modifier, navigate: (String) -> Unit, more: (Track) -> Unit,
) {
    NavHost(nav, startDestination = Routes.HOME, modifier = modifier) {
        composable(Routes.HOME) {
            HomeScreen(model, access, player, { nav.navigate(Routes.STATISTICS) }, { navigate(Routes.LIBRARY) }, { key -> model.openAlbum.value = key; navigate(Routes.LIBRARY) }, more)
        }
        composable(Routes.LIBRARY) { LibraryScreen(model, access, player, more) }
        composable(Routes.SEARCH) { SearchScreen(model, access, player, more) }
        composable(Routes.PLAYLISTS) { PlaylistsScreen(model, access, player, more) }
        composable(Routes.PLAYER) { PlayerScreen(model, player, access.allowed) }
        composable(Routes.STATISTICS) { StatisticsScreen(model) }
        composable(Routes.EQUALIZER) { EqualizerScreen(settings) }
        composable(Routes.IMPORT) {
            val library by model.library.collectAsStateWithLifecycle()
            ImportScreen(importer, library.available, snackbar)
        }
        composable(Routes.SETTINGS) { SettingsScreen(model, settings, access) { nav.navigate(Routes.EQUALIZER) } }
    }
}

private fun title(route: String) = when (route) {
    Routes.PLAYER -> "En écoute"
    Routes.STATISTICS -> "Vos écoutes"
    Routes.SETTINGS -> "Paramètres"
    Routes.EQUALIZER -> "Égaliseur"
    Routes.IMPORT -> "Importer"
    else -> "Impulsion Music"
}

@Composable
private fun UserMessages(model: MusicViewModel, settings: SettingsViewModel, snackbar: SnackbarHostState) {
    val error by model.error.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val settingsError by settings.error.collectAsStateWithLifecycle()
    val settingsNotice by settings.notice.collectAsStateWithLifecycle()
    val player by model.player.state.collectAsStateWithLifecycle()
    LaunchedEffect(error, settingsError, player.message) {
        (error ?: settingsError ?: player.message)?.let {
            snackbar.showSnackbar(it)
            model.error.value = null
            settings.error.value = null
            model.player.clearMessage()
        }
    }
    LaunchedEffect(notice, settingsNotice) {
        (notice ?: settingsNotice)?.let {
            snackbar.showSnackbar(it)
            model.notice.value = null
            settings.notice.value = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackActions(track: Track, model: MusicViewModel, access: LibraryAccess, connected: Boolean, playingId: String?, close: () -> Unit) {
    var step by remember(track.trackId) { mutableStateOf("menu") }
    val editor: AudioEditViewModel = viewModel()
    val notify: (String) -> Unit = { model.notice.value = it }
    val deletingTrack by model.deletingTrack.collectAsStateWithLifecycle()
    when (step) {
        "menu" -> ModalBottomSheet(onDismissRequest = close) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(track.title, style = MaterialTheme.typography.titleLarge)
                if (track.available) {
                    TextButton(onClick = { model.player.add(track); close() }, enabled = access.allowed && connected) { Text("Ajouter à la file d’attente") }
                } else {
                    Text("Ce fichier n’est plus trouvé sur le téléphone. Ses favoris et playlists sont conservés.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { step = "relink" }) { Text("Relier à un fichier présent") }
                    TextButton(onClick = { step = "remove" }) { Text("Retirer de la bibliothèque") }
                }
                TextButton(onClick = { step = "playlist" }) { Text("Ajouter à une playlist") }
                TextButton(onClick = { step = "mood" }) { Text("Classer dans un mix d’humeur") }
                TextButton(onClick = { step = "info" }) { Text("Modifier les informations affichées") }
                TextButton(onClick = { step = "cover" }) { Text("Changer la pochette") }
                if (editor.canEdit(track)) {
                    val playing = track.trackId == playingId
                    TextButton(onClick = { step = "edit" }, enabled = access.allowed && !playing) {
                        Text(if (playing) "Modifier le fichier (arrêtez d’abord ce titre)" else "Modifier titre, artiste et pochette du fichier")
                    }
                }
                if (editor.canConvert(track)) TextButton(onClick = { step = "convert" }, enabled = access.allowed) { Text("Convertir dans un autre format") }
                if (model.canDelete(track)) {
                    TextButton(onClick = { step = "delete" }, enabled = access.allowed && !deletingTrack,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Supprimer du téléphone") }
                }
            }
        }
        "edit" -> EditTagsDialog(track, editor, notify, close)
        "info" -> MetadataEditDialog(track, viewModel(), notify, close)
        "cover" -> CoverDialog(track, viewModel(), notify, close)
        "convert" -> ConvertDialog(track, editor, notify, close)
        "playlist" -> PlaylistPicker(track, model, close)
        "mood" -> MoodPicker(track, model, close)
        "relink" -> RelinkDialog(track, model, close)
        "delete" -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Supprimer le fichier audio ?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${track.title} · ${track.artist}", style = MaterialTheme.typography.titleSmall)
                    if (track.mediaPath.isNotBlank()) Text(track.mediaPath, style = MaterialTheme.typography.bodySmall)
                    Text("Ce fichier sera définitivement effacé du téléphone. Impulsion Music conserve ses favoris, playlists et écoutes.")
                }
            },
            confirmButton = {
                TextButton(onClick = { model.deleteTrack(track); close() }, enabled = access.allowed && !deletingTrack,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = close) { Text("Annuler") } },
        )
        "remove" -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Retirer « ${track.title} » ?") },
            text = { Text("Ses favoris, entrées de playlist, humeurs et écoutes seront supprimés de Impulsion Music. Aucun fichier audio n’est effacé.") },
            confirmButton = { TextButton(onClick = { model.removeUnavailable(track); close() }) { Text("Retirer") } },
            dismissButton = { TextButton(onClick = close) { Text("Annuler") } },
        )
    }
}

@Composable
private fun PlaylistPicker(track: Track, model: MusicViewModel, close: () -> Unit) {
    val playlists by model.playlists.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Choisir une playlist") },
        text = {
            LazyColumn {
                if (playlists.isEmpty()) item { Text("Créez d’abord une playlist dans l’onglet Playlists.") }
                items(playlists, key = { it.playlistId }) { playlist -> TextButton(onClick = { model.add(playlist.playlistId, track.trackId); close() }) { Text(playlist.name) } }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Fermer") } },
    )
}

@Composable
private fun MoodPicker(track: Track, model: MusicViewModel, close: () -> Unit) {
    val moods by model.moods.collectAsStateWithLifecycle()
    val selected = remember(moods, track.trackId) { moods.filter { it.trackId == track.trackId }.mapNotNull { Mood.fromLabel(it.mood) }.toSet() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Humeurs de ce titre") },
        text = {
            Column {
                Text(track.title)
                Mood.entries.forEach { mood -> FilterChip(mood in selected, onClick = { model.mood(track.trackId, mood) }, label = { Text(mood.label) }) }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Fermer") } },
    )
}

/** The user confirms the transfer after reviewing the candidate file. */
@Composable
private fun RelinkDialog(ghost: Track, model: MusicViewModel, close: () -> Unit) {
    val library by model.library.collectAsStateWithLifecycle()
    val imported = ghost.sourceId == M3U_SOURCE
    val candidates = remember(ghost, library.available) { model.relinkCandidates(ghost) }
    var chosen by remember { mutableStateOf<Track?>(null) }
    val target = chosen
    if (target == null) {
        AlertDialog(
            onDismissRequest = close,
            title = { Text("Relier « ${ghost.title} »") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(
                            when {
                                candidates.isNotEmpty() -> "Choisissez le fichier qui remplace ce titre. Ses favoris, playlists, humeurs et écoutes lui seront transférés."
                                imported -> "Aucun fichier présent ne correspond au chemin ou au nom de fichier de cette entrée M3U8."
                                else -> "Aucun fichier présent ne correspond : même titre, même artiste et durée proche (±2 s) sont nécessaires."
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(candidates, key = { it.trackId }) { candidate ->
                        OutlinedButton(onClick = { chosen = candidate }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(candidate.title)
                                Text("${candidate.artist} · ${candidate.album} · ${duration(candidate.durationMs)}", style = MaterialTheme.typography.bodySmall)
                                if (imported && candidate.mediaPath.isNotBlank()) Text(candidate.mediaPath, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text("Fermer") } },
        )
    } else {
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text("Confirmer la liaison ?") },
            text = { Text("« ${ghost.title} » (${ghost.album}, ${duration(ghost.durationMs)}) sera remplacé par le fichier présent « ${target.title} » (${target.album}, ${duration(target.durationMs)}). L’entrée indisponible sera retirée.") },
            confirmButton = { TextButton(onClick = { model.relink(ghost, target); close() }) { Text("Relier") } },
            dismissButton = { TextButton(onClick = { chosen = null }) { Text("Retour au choix") } },
        )
    }
}
