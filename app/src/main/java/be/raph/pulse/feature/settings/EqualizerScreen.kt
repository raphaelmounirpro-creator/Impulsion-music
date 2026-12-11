package be.raph.pulse.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import be.raph.pulse.core.designsystem.GlassSurface
import be.raph.pulse.core.model.EqualizerBands
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen(model: SettingsViewModel) {
    val saved by model.equalizer.collectAsStateWithLifecycle()
    val capability by model.eqCapability.collectAsStateWithLifecycle()
    var bass by remember(saved.bass) { mutableFloatStateOf(saved.bass.toFloat()) }
    var mid by remember(saved.mid) { mutableFloatStateOf(saved.mid.toFloat()) }
    var treble by remember(saved.treble) { mutableFloatStateOf(saved.treble.toFloat()) }
    var showName by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    fun values() = saved.copy(bass = bass.roundToInt(), mid = mid.roundToInt(), treble = treble.roundToInt())
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { Text("Votre signature sonore", style = MaterialTheme.typography.headlineMedium) }
        item {
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(capability.message, color = if (capability.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Des gains élevés peuvent saturer le son. Commencez par de petits réglages.", style = MaterialTheme.typography.bodySmall)
        }
        item {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Activer l’égaliseur") },
                trailingContent = { Switch(saved.enabled, { model.setEq(values().copy(enabled = it)) }, modifier = Modifier.semantics { contentDescription = "Activer l’égaliseur" }) },
            )
        }
        // Moving a slider is a request to hear it: the equalizer is switched on at the same time.
        item { EqSlider("Basses", bass, { bass = it }) { model.setEq(values().copy(enabled = true)) } }
        item { EqSlider("Médiums", mid, { mid = it }) { model.setEq(values().copy(enabled = true)) } }
        item { EqSlider("Aigus", treble, { treble = it }) { model.setEq(values().copy(enabled = true)) } }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { model.setEq(saved.copy(bass = 0, mid = 0, treble = 0)) }) { Text("Réglage neutre") }
                Button(onClick = { name = ""; showName = true }, enabled = saved.profiles.size < 50) { Text("Sauvegarder ce profil") }
            }
        }
        if (capability.bands.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Réglages audio appliqués", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(
                    capability.bands.joinToString(" · ") { "${EqualizerBands.frequencyLabel(it.centerHz)} ${EqualizerBands.levelLabel(it.levelMillibels)}" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Basses, médiums et aigus : fréquences des filtres et gains demandés. Les fréquences sont adaptées aux fichiers à faible taux d’échantillonnage.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { Text("Vos profils", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() }) }
        if (saved.profiles.isEmpty()) item { Text("Aucun profil sauvegardé. Vos réglages courants sont conservés automatiquement.") }
        items(saved.profiles, key = { it.id }) { profile ->
            GlassSurface {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = "Appliquer le profil ${profile.name}") { model.setEq(saved.copy(enabled = true, bass = profile.bass, mid = profile.mid, treble = profile.treble)) },
                    headlineContent = { Text(profile.name) },
                    supportingContent = { Text("Basses ${profile.bass} · Médiums ${profile.mid} · Aigus ${profile.treble} dB") },
                    trailingContent = { IconButton(onClick = { model.deleteEqProfile(profile.id) }) { Icon(Icons.Default.Delete, "Supprimer le profil ${profile.name}") } },
                )
            }
        }
    }
    if (showName) {
        AlertDialog(
            onDismissRequest = { showName = false },
            title = { Text("Nom du profil") },
            text = { OutlinedTextField(name, { name = it.take(80) }, label = { Text("Nom") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { model.saveEqProfile(name, values()); showName = false }, enabled = name.isNotBlank()) { Text("Enregistrer") } },
            dismissButton = { TextButton(onClick = { showName = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun EqSlider(label: String, value: Float, change: (Float) -> Unit, finished: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text("${value.roundToInt()} dB")
        }
        Slider(value, change, valueRange = -12f..12f, steps = 23, onValueChangeFinished = finished,
            modifier = Modifier.semantics { contentDescription = label; stateDescription = "${value.roundToInt()} décibels" })
    }
}
