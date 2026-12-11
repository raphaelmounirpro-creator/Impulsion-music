package be.raph.pulse.feature.statistics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import be.raph.pulse.core.designsystem.EmptyState
import be.raph.pulse.core.designsystem.duration
import be.raph.pulse.core.model.UNKNOWN_ARTIST
import be.raph.pulse.core.model.countLabel
import be.raph.pulse.feature.MusicViewModel
import java.text.DateFormat
import java.util.Date

private enum class StatisticsPeriod(val label: String) {
    Week("7 derniers jours"), Month("Ce mois"), Year("Cette année"), All("Tout l’historique");

    fun bounds(today: LocalDate, zone: ZoneId): Pair<Long, Long> {
        val first = when (this) {
            Week -> today.minusDays(6)
            Month -> today.withDayOfMonth(1)
            Year -> today.withDayOfYear(1)
            All -> return 0L to Long.MAX_VALUE
        }
        val next = when (this) {
            Week -> today.plusDays(1)
            Month -> first.plusMonths(1)
            Year -> first.plusYears(1)
            All -> error("Historique complet")
        }
        fun epoch(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
        return epoch(first) to epoch(next)
    }
}

@Composable
fun StatisticsScreen(model: MusicViewModel) {
    var period by rememberSaveable { mutableStateOf(StatisticsPeriod.All) }
    var choosingPeriod by remember { mutableStateOf(false) }
    fun currentBounds(): Pair<Long, Long> {
        val zone = ZoneId.systemDefault()
        return period.bounds(LocalDate.now(zone), zone)
    }
    var bounds by remember(period) { mutableStateOf(currentBounds()) }
    if (period != StatisticsPeriod.All) {
        LaunchedEffect(period) {
            while (true) {
                bounds = currentBounds()
                delay(30_000)
            }
        }
    }
    val flow = remember(bounds) { model.statisticsBetween(bounds.first, bounds.second) }
    val stats by key(bounds) { flow.collectAsStateWithLifecycle(initialValue = emptyList()) }
    val tracks by model.tracks.collectAsStateWithLifecycle()
    val byId = remember(tracks) { tracks.associateBy { it.trackId } }
    val dates = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val artists = remember(stats, byId) {
        stats.groupBy { stat -> byId[stat.trackId]?.artist ?: UNKNOWN_ARTIST }.entries
            .map { (name, values) -> Triple(name, values.sumOf { it.plays }, values.sumOf { it.listenedMs }) }
            .sortedByDescending { it.second }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("Votre histoire en musique", style = MaterialTheme.typography.headlineMedium) }
        item {
            Box {
                OutlinedButton(onClick = { choosingPeriod = true }) { Text("Période · ${period.label}") }
                DropdownMenu(expanded = choosingPeriod, onDismissRequest = { choosingPeriod = false }) {
                    StatisticsPeriod.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(if (option == period) "${option.label} (sélectionnée)" else option.label) },
                            onClick = { period = option; choosingPeriod = false },
                        )
                    }
                }
            }
        }
        item { Text("${countLabel(stats.sumOf { it.plays }, "écoute", "écoutes")} · ${duration(stats.sumOf { it.listenedMs })} écoutées", style = MaterialTheme.typography.titleLarge) }
        item {
            Text(
                "Une écoute est comptée après 30 secondes réellement jouées, ou la moitié du titre s’il dure moins d’une minute. Les pauses et déplacements dans le morceau ne comptent pas.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (stats.isEmpty()) item { EmptyState("Aucune écoute sur cette période", "Votre historique reste enregistré uniquement sur ce téléphone.") }
        item { Text("Titres les plus écoutés", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() }) }
        items(stats, key = { it.trackId }) { stat ->
            val track = byId[stat.trackId]
            ListItem(
                headlineContent = { Text(track?.title ?: "Morceau indisponible") },
                supportingContent = { Text("${countLabel(stat.plays, "écoute", "écoutes")} · ${duration(stat.listenedMs)} · ${dates.format(Date(stat.lastPlayed))}") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        item { Text("Artistes les plus écoutés", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() }) }
        items(artists, key = { it.first }) { (name, plays, listened) ->
            ListItem(
                headlineContent = { Text(name) },
                supportingContent = { Text("${countLabel(plays, "écoute", "écoutes")} · ${duration(listened)}") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
    }
}
