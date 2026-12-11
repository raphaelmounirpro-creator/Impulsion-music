package be.raph.pulse.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import be.raph.pulse.feature.MusicViewModel

@Composable
internal fun ExcludedFoldersDialog(model: MusicViewModel, close: () -> Unit) {
    val folders by model.folders.collectAsStateWithLifecycle()
    val excluded by model.excludedFolders.collectAsStateWithLifecycle()
    val choices = remember(folders, excluded) { (folders + excluded).distinct().sorted() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Dossiers à exclure") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Masque les titres des dossiers cochés et de leurs sous-dossiers dans la collection et la recherche. Les playlists, l’historique et les fichiers sont conservés.")
                if (choices.isEmpty()) Text("Aucun dossier musical indexé.")
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(choices, key = { it }) { folder ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(folder in excluded, role = Role.Checkbox) { model.excludeFolder(folder, it) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Checkbox(checked = folder in excluded, onCheckedChange = null)
                            Text(folder)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Terminer") } },
    )
}
