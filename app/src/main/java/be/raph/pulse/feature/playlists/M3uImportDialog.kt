package be.raph.pulse.feature.playlists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import be.raph.pulse.data.repository.M3uMatch

@Composable
internal fun M3uImportDialog(
    matches: List<M3uMatch>,
    busy: Boolean,
    close: () -> Unit,
    confirm: (String, Map<Int, String>) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("Playlist importée") }
    val choices = remember(matches) { mutableStateMapOf<Int, String>() }
    var choosing by remember(matches) { mutableStateOf<Int?>(null) }
    val found = matches.count { it.automatic != null } + choices.size
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("Aperçu de la playlist") },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(name, { name = it.take(200) }, enabled = !busy, label = { Text("Nom de la playlist") }, singleLine = true)
                    Text("$found associée(s) · ${matches.size - found} conservée(s) comme indisponible(s)")
                }
                itemsIndexed(matches) { index, match ->
                    val selected = match.automatic ?: match.candidates.find { it.trackId == choices[index] }
                    val status = when {
                        selected != null -> "${selected.title} · ${selected.artist}"
                        match.candidates.isEmpty() -> "Titre manquant"
                        else -> "Correspondance à confirmer"
                    }
                    Column {
                        Text(match.entry.displayName, style = MaterialTheme.typography.titleSmall)
                        Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (match.entry.path != match.entry.displayName) {
                            Text(match.entry.path, style = MaterialTheme.typography.bodySmall)
                        }
                        if (match.automatic == null && match.candidates.isNotEmpty()) {
                            TextButton(onClick = { choosing = index }, enabled = !busy) { Text("Choisir le fichier") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { confirm(name, choices.toMap()) }, enabled = !busy && name.isNotBlank()) { Text("Importer") } },
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Text("Annuler") } },
    )
    choosing?.let { index ->
        val match = matches[index]
        AlertDialog(
            onDismissRequest = { choosing = null },
            title = { Text(match.entry.displayName) },
            text = {
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(match.candidates, key = { it.trackId }) { track ->
                        ListItem(
                            headlineContent = { Text("${track.title} · ${track.artist}") },
                            supportingContent = { Text(track.mediaPath.ifBlank { track.album }) },
                            modifier = Modifier.clickable { choices[index] = track.trackId; choosing = null },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choices.remove(index); choosing = null }) { Text("Garder indisponible") }
            },
            dismissButton = { TextButton(onClick = { choosing = null }) { Text("Retour") } },
        )
    }
}
