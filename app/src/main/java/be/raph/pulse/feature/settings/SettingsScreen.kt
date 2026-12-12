package be.raph.pulse.feature.settings

import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import be.raph.pulse.BuildConfig
import be.raph.pulse.core.designsystem.GlassSurface
import be.raph.pulse.core.model.countLabel
import be.raph.pulse.feature.MusicViewModel
import be.raph.pulse.feature.common.LibraryAccess
import be.raph.pulse.feature.common.PermissionPanel
import be.raph.pulse.feature.common.ScanProgressIndicator
import be.raph.pulse.feature.metadata.MetadataSettings
import be.raph.pulse.feature.metadata.MetadataViewModel
import androidx.lifecycle.viewmodel.compose.viewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(music: MusicViewModel, model: SettingsViewModel, access: LibraryAccess, metadata: MetadataViewModel = viewModel(), openEqualizer: () -> Unit) {
    val restore by model.restoreQueue.collectAsStateWithLifecycle()
    val busy by model.backupBusy.collectAsStateWithLifecycle()
    val diagnosticLines by model.diagnosticLines.collectAsStateWithLifecycle()
    val scanning by music.scanning.collectAsStateWithLifecycle()
    val progress by music.scanProgress.collectAsStateWithLifecycle()
    val scan by music.scanReport.collectAsStateWithLifecycle()
    val index by music.library.collectAsStateWithLifecycle()
    var playlistsOnly by rememberSaveable { mutableStateOf(false) }
    var pendingImport by rememberSaveable { mutableStateOf<String?>(null) }
    var showFolders by rememberSaveable { mutableStateOf(false) }
    var confirmCleanup by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { model.exportBackup(it, playlistsOnly) } }
    val restoreFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> pendingImport = uri?.toString() }
    val exportLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> uri?.let(model::exportDiagnostics) }
    if (showFolders) ExcludedFoldersDialog(music) { showFolders = false }
    LaunchedEffect(Unit) { model.refreshDiagnostics() }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { Text("À votre mesure", style = MaterialTheme.typography.headlineMedium) }
        item {
            GlassSurface {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Retrouver la file au démarrage") },
                    supportingContent = { Text("La lecture reprend uniquement sur votre demande.") },
                    trailingContent = { Switch(restore, model::setRestore, modifier = Modifier.semantics { contentDescription = "Retrouver la file au démarrage" }) },
                )
            }
        }
        item { OutlinedButton(onClick = openEqualizer) { Text("Égaliseur et profils audio") } }
        item {
            Section("Sauvegardes locales") {
                Text("La sauvegarde comprend playlists, favoris, humeurs, écoutes, corrections de texte, tri, égaliseur et préférence de reprise. Audio, images, file, dossiers exclus et réglages réseau restent sur ce téléphone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { playlistsOnly = false; export.launch("Impulsion-${System.currentTimeMillis()}.json") }, enabled = !busy) { Text("Tout sauvegarder") }
                    OutlinedButton(onClick = { playlistsOnly = true; export.launch("Pulse-Music-playlists.json") }, enabled = !busy) { Text("Exporter les playlists") }
                    OutlinedButton(onClick = { restoreFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, enabled = !busy) { Text("Importer une sauvegarde") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Opération de sauvegarde en cours" })
            }
        }
        item {
            Section("Bibliothèque") {
                if (!access.allowed) PermissionPanel(access, scanning, progress) { music.refresh() }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { music.refresh() }, enabled = access.allowed && !scanning) { Text("Actualiser") }
                    OutlinedButton(onClick = { music.refresh(true) }, enabled = access.allowed && !scanning) { Text("Analyse complète") }
                }
                OutlinedButton(onClick = { showFolders = true }, enabled = access.allowed) { Text("Dossiers à exclure") }
                if (access.allowed && scanning) ScanProgressIndicator(progress)
                Text("L’analyse complète relit le contenu des fichiers. Elle est utile après un remplacement ou une modification non détectée par Android.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                scan?.let { report ->
                    Text("${countLabel(report.tracks.size, "titre lu", "titres lus")} · ${countLabel(report.reusedFingerprints, "empreinte réutilisée", "empreintes réutilisées")} · ${countLabel(report.issues.size, "fichier ignoré", "fichiers ignorés")}")
                    report.issues.take(30).forEach { Text("${it.name} : ${it.reason}", style = MaterialTheme.typography.bodySmall) }
                    if (report.issues.size > 30) Text("Seuls les 30 premiers problèmes sont affichés.")
                }
                if (index.duplicates.isNotEmpty()) {
                    Text(
                        "${countLabel(index.duplicates.size, "doublon retiré", "doublons retirés")} de la bibliothèque : fichiers identiques à un titre conservé. " +
                            "Leurs favoris, playlists, humeurs et écoutes sont regroupés sur ce titre. Les fichiers restent sur le téléphone.",
                    )
                }
                if (index.unavailable.isNotEmpty()) {
                    Text("${countLabel(index.unavailable.size, "titre indisponible conservé", "titres indisponibles conservés")}. Ils restent visibles dans Bibliothèque → Indisponibles.")
                    OutlinedButton(onClick = { confirmCleanup = true }, enabled = !scanning) { Text("Retirer les titres indisponibles") }
                }
            }
        }
        item { Section("Métadonnées musicales") { MetadataSettings(metadata) { music.notice.value = it } } }
        item {
            Section("Diagnostic") {
                Text(
                    "Le journal local note l’heure, la zone et le type des erreurs techniques, sans titre, nom de fichier ni chemin. Il reste sur ce téléphone, sauf si vous l’exportez.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(countLabel(diagnosticLines, "entrée", "entrées"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { exportLog.launch("Pulse-Music-diagnostic.txt") }, enabled = !busy) { Text("Exporter le journal") }
                    TextButton(onClick = model::clearDiagnostics, enabled = diagnosticLines > 0) { Text("Effacer le journal") }
                }
            }
        }
        item {
            Section("Confidentialité") {
                Text("Hors ligne, sans compte, publicité ni collecte. Les fichiers de sauvegarde peuvent contenir votre historique d’écoute : choisissez vous-même leur emplacement.")
            }
        }
        item { Text("Impulsion Music · ${BuildConfig.VERSION_NAME} · licence GPL-3.0 (code Pulse Music : MIT) · source : github.com/raphaelmounirpro-creator/Impulsion-music",color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    pendingImport?.let { value ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Fusionner cette sauvegarde ?") },
            text = { Text("Vos données actuelles sont conservées. Les favoris et playlists seront ajoutés sans doublons. Les fichiers audio devront être présents sur ce téléphone pour être relus.") },
            confirmButton = { TextButton(onClick = { model.importBackup(value.toUri()); pendingImport = null }) { Text("Importer") } },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Annuler") } },
        )
    }
    if (confirmCleanup) {
        AlertDialog(
            onDismissRequest = { confirmCleanup = false },
            title = { Text("Retirer ${countLabel(index.unavailable.size, "titre indisponible", "titres indisponibles")} ?") },
            text = {
                Text("Leurs favoris, entrées de playlist, humeurs et écoutes seront supprimés de Impulsion Music. Aucun fichier audio n’est effacé. Pensez à « Tout sauvegarder » avant si vous comptez retrouver ces fichiers plus tard.")
            },
            confirmButton = { TextButton(onClick = { music.removeAllUnavailable(); confirmCleanup = false }) { Text("Retirer") } },
            dismissButton = { TextButton(onClick = { confirmCleanup = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        content()
    }
}
