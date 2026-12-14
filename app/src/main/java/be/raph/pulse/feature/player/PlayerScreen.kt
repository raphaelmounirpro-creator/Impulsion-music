package be.raph.pulse.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import be.raph.pulse.core.designsystem.*
import be.raph.pulse.feature.MusicViewModel
import be.raph.pulse.playback.PlayerController
import be.raph.pulse.playback.PlayerState
import be.raph.pulse.playback.SleepTimer
import be.raph.pulse.playback.SleepTimerState
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(model: MusicViewModel, state: PlayerState, allowed: Boolean) {
    val tracks by model.tracks.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val track = remember(tracks, state.trackId) { tracks.firstOrNull { it.trackId == state.trackId } }
    var timerDialog by remember { mutableStateOf(false) }
    if (state.trackId == null) {
        Box(Modifier.padding(24.dp)) { EmptyState("Choisissez votre prochain morceau", "Lancez la lecture depuis la bibliothèque.") }
        return
    }
    var preview by remember(state.trackId, state.durationMs) { mutableStateOf<Float?>(null) }
    val player = model.player
    val record: @Composable (Modifier) -> Unit = { modifier ->
        PlayerRecord(
            track, state, player, allowed, { preview }, { preview = it },
            modifier.trackSwipe(allowed && state.connected, player::previousTrack, player::next),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp || maxWidth > maxHeight * 1.2f
        val compact = maxWidth > maxHeight
        val discSize = minOf(380.dp, maxHeight - 16.dp, (maxWidth - 72.dp) * .42f).coerceAtLeast(32.dp)
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            if (wide) Box(Modifier.weight(.42f).fillMaxHeight(), contentAlignment = Alignment.Center) { record(Modifier.size(discSize)) }
            LazyColumn(Modifier.weight(.58f), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (!wide) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { record(Modifier.widthIn(max = 280.dp).fillMaxWidth()) } }
                state.playbackError?.let { message -> item { PlaybackErrorBanner(message, model.player::retry, model.player::skipFailed) } }
                item {
                    Controls(state, player, allowed, compact, state.trackId in favorites, { state.trackId?.let(model::favorite) }, { preview }) {
                        SleepTimerChip(model.sleepTimer) { timerDialog = true }
                    }
                }
                item { Text("File d’attente · ${state.queue.size}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() }) }
                itemsIndexed(state.queue, key = { index, entry -> "$index:${entry.mediaId}" }) { index, entry ->
                    QueueRow(index, entry.title, entry.artist, index == state.index, index == state.queue.lastIndex, model.player)
                }
            }
        }
    }
    if (timerDialog) SleepTimerDialog(model.sleepTimer) { timerDialog = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(state: PlayerState, player: PlayerController, allowed: Boolean, compact: Boolean, favorite: Boolean, toggleFavorite: () -> Unit, preview: () -> Float?, extra: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp)) {
        Text(
            state.title,
            style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        Text(state.artist, style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PlaybackTimes(player, state.durationMs, preview)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = player::previous, modifier = Modifier.size(56.dp), enabled = allowed && state.connected) { Icon(PreviousIcon, "Précédent") }
            Box(
                Modifier.size(if (compact) 72.dp else 100.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFFF078B0), Color(0xFFA646EC), Color(0xFF579EF0)))),
                contentAlignment = Alignment.Center,
            ) {
                FilledIconButton(
                    onClick = player::toggle,
                    modifier = Modifier.size(if (compact) 56.dp else 76.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFEBA0CC), Color(0xFF8050D5), Color(0xFF669DE3)))),
                    enabled = allowed && state.connected,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Transparent, contentColor = Color.White),
                ) { Icon(if (state.playing) PauseIcon else Icons.Default.PlayArrow, if (state.playing) "Pause" else "Lire", Modifier.size(36.dp)) }
            }
            IconButton(onClick = player::next, modifier = Modifier.size(56.dp), enabled = allowed && state.connected) { Icon(NextIcon, "Suivant") }
            IconButton(onClick = toggleFavorite, modifier = Modifier.size(48.dp)) {
                Icon(
                    if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    if (favorite) "Retirer des favoris" else "Ajouter aux favoris",
                    tint = if (favorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedIconToggleButton(
                checked = state.shuffle,
                onCheckedChange = { player.shuffle() },
                enabled = allowed && state.connected,
            ) { Icon(ShuffleIcon, "Lecture aléatoire") }
            OutlinedIconToggleButton(
                checked = state.repeat == Player.REPEAT_MODE_ALL,
                enabled = allowed && state.connected,
                onCheckedChange = { player.toggleRepeat(Player.REPEAT_MODE_ALL) },
            ) { Icon(RepeatIcon, "Boucler la file") }
            OutlinedIconToggleButton(
                checked = state.repeat == Player.REPEAT_MODE_ONE,
                enabled = allowed && state.connected,
                onCheckedChange = { player.toggleRepeat(Player.REPEAT_MODE_ONE) },
            ) { Icon(RepeatOneIcon, "Boucler le titre") }
            extra()
        }
    }
}

@Composable
private fun PlaybackTimes(player: PlayerController, durationMs: Long, preview: () -> Float?) {
    val position by player.position.collectAsStateWithLifecycle()
    val fraction = preview() ?: if (durationMs > 0) (position.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val elapsed = preview()?.let { (it * durationMs).toLong() } ?: position
    val railColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .22f)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(duration(elapsed))
        Canvas(Modifier.weight(1f).height(3.dp)) {
            val start = Offset(0f, center.y)
            val end = Offset(size.width, center.y)
            drawLine(railColor, start, end, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            if (fraction > 0f) {
                drawLine(
                    Brush.horizontalGradient(listOf(Color(0xFFD78AF6), Color(0xFF72BDF7))),
                    start,
                    Offset(size.width * fraction, center.y),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        Text(duration(durationMs))
    }
}

@Composable
private fun QueueRow(index: Int, title: String, artist: String, current: Boolean, last: Boolean, player: PlayerController) {
    GlassSurface {
        Column(Modifier.clickable(onClickLabel = "Lire $title") { player.jumpTo(index) }.padding(12.dp)) {
            Text(title, color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { if (current) stateDescription = "En cours de lecture" })
            if (artist.isNotBlank()) Text(artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = { player.move(index, -1) }, enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, "Monter $title dans la file") }
                IconButton(onClick = { player.move(index, 1) }, enabled = !last) { Icon(Icons.Default.KeyboardArrowDown, "Descendre $title dans la file") }
                IconButton(onClick = { player.remove(index) }) { Icon(Icons.Default.Close, "Retirer $title de la file") }
            }
        }
    }
}

@Composable
private fun SleepTimerChip(timer: SleepTimer, open: () -> Unit) {
    val state by timer.state.collectAsStateWithLifecycle()
    // Refreshes the remaining minutes while the timer runs; nothing ticks when it is off.
    val remaining by produceState(timer.remainingMinutes(), state) {
        while (state is SleepTimerState.At) {
            value = timer.remainingMinutes()
            delay(15_000)
        }
        value = null
    }
    val label = when (state) {
        SleepTimerState.Off -> "Minuterie"
        SleepTimerState.EndOfTrack -> "Arrêt en fin de titre"
        is SleepTimerState.At -> "Arrêt dans ${remaining ?: 0} min"
    }
    FilterChip(state != SleepTimerState.Off, onClick = open, label = { Text(label) }, modifier = Modifier.semantics { contentDescription = "Minuterie de sommeil : $label" })
}

@Composable
private fun SleepTimerDialog(timer: SleepTimer, close: () -> Unit) {
    val state by timer.state.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Minuterie de sommeil") },
        text = {
            Column {
                Text("La lecture se met en pause automatiquement, même écran verrouillé.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(15, 30, 45, 60).forEach { minutes -> TextButton(onClick = { timer.startMinutes(minutes); close() }) { Text("Dans $minutes minutes") } }
                TextButton(onClick = { timer.stopAtEndOfTrack(); close() }) { Text("À la fin du titre") }
            }
        },
        confirmButton = { if (state != SleepTimerState.Off) TextButton(onClick = { timer.cancel(); close() }) { Text("Désactiver la minuterie") } },
        dismissButton = { TextButton(onClick = close) { Text("Fermer") } },
    )
}
