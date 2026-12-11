package be.raph.pulse.core.designsystem

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.core.net.toUri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import be.raph.pulse.data.database.Track
import be.raph.pulse.playback.PlayerController
import be.raph.pulse.playback.PlayerState
import kotlinx.coroutines.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun PulseBackdrop(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0D2346), Color(0xFF19162F), Color(0xFF211535))))) {
        Canvas(Modifier.fillMaxSize()) {
            val purpleCenter = Offset(size.width * .9f, size.height * .45f)
            val blueCenter = Offset(0f, 0f)
            val radius = size.width * .8f
            drawCircle(Brush.radialGradient(listOf(Color(0xFF743D99).copy(alpha = .55f), Color.Transparent), center = purpleCenter, radius = radius), radius = radius, center = purpleCenter)
            drawCircle(Brush.radialGradient(listOf(Color(0xFF33679C).copy(alpha = .4f), Color.Transparent), center = blueCenter, radius = radius), radius = radius, center = blueCenter)
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { content() }
    }
}

@Composable
fun GlassSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier,
        shape = RoundedCornerShape(20.dp),
        color = Color.White.copy(alpha = .075f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(.7.dp, Color.White.copy(alpha = .16f)),
        content = content,
    )
}

/**
 * Bounded memory caches with parallel loading (no global lock).
 */
private object ArtworkLoader {
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing = LruCache<String, Boolean>(256)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val loading = Dispatchers.IO.limitedParallelism(4)

    suspend fun load(context: Context, artworkUri: String?, audioUri: String?, version: String, coverPath: String?, reloadKey: Any?): Bitmap? = withContext(loading) {
        val key = "$coverPath|$artworkUri|$audioUri|$version"
        val missingKey = "$key|$reloadKey"
        cache.get(key)?.let { return@withContext it }
        if (missing.get(missingKey) == true) return@withContext null
        var denied = false
        fun attempt(block: () -> Bitmap?): Bitmap? = try {
            block()
        } catch (_: SecurityException) {
            denied = true
            null
        } catch (_: Exception) {
            null
        }
        val bitmap = coverPath?.let { path -> attempt { decodeStream(context, Uri.fromFile(java.io.File(path))) } }
            ?: (if (Build.VERSION.SDK_INT >= 29 && audioUri != null) attempt { context.contentResolver.loadThumbnail(audioUri.toUri(), Size(MAX_SIDE, MAX_SIDE), null) } else null)
            ?: artworkUri?.let { uri -> attempt { decodeStream(context, uri.toUri()) } }
            ?: audioUri?.let { uri -> attempt { decodeEmbedded(context, uri.toUri()) } }
        if (bitmap != null) cache.put(key, bitmap) else if (!denied) missing.put(missingKey, true)
        bitmap
    }

    private fun sampled(bounds: BitmapFactory.Options) = BitmapFactory.Options().apply {
        var sample = 1
        while (bounds.outWidth / sample > MAX_SIDE || bounds.outHeight / sample > MAX_SIDE) sample *= 2
        inSampleSize = sample
    }

    private fun decodeStream(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sampled(bounds)) }
    }

    private fun decodeEmbedded(context: Context, uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val data = retriever.embeddedPicture?.takeIf { it.size <= 16 * 1024 * 1024 } ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            return BitmapFactory.decodeByteArray(data, 0, data.size, sampled(bounds))
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    private const val MAX_SIDE = 512
}

/** [reloadKey] retries a load (for example after permission is granted) without invalidating cached images. */
@Composable
fun Artwork(
    uri: String?,
    modifier: Modifier = Modifier,
    audioUri: String? = null,
    version: String = "",
    reloadKey: Any? = null,
    noteSize: Dp = 32.dp,
    coverPath: String? = null,
) {
    val context = LocalContext.current
    val image by androidx.compose.runtime.key(uri, audioUri, version, coverPath) {
        produceState<Bitmap?>(null, reloadKey) {
            value = ArtworkLoader.load(context, uri, audioUri, version, coverPath, reloadKey)
        }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF3D4B7A), Color(0xFF6D3786)))), contentAlignment = Alignment.Center) {
        image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Icon(NoteIcon, null, Modifier.size(noteSize), tint = Color.White.copy(alpha = .8f))
    }
}

@Composable
fun VinylDisc(track: Track?, modifier: Modifier = Modifier, noteSize: Dp = 32.dp, polished: Boolean = false) {
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val radius = size.minDimension / 2
            val finish = if (polished) Brush.sweepGradient(
                0f to Color(0xFF11121A), .14f to Color(0xFF353647), .23f to Color(0xFF11121A),
                .54f to Color(0xFF12131A), .63f to Color(0xFF3D3D4A), .73f to Color(0xFF181923),
                1f to Color(0xFF11121A),
            ) else Brush.sweepGradient(listOf(Color(0xFF302547), Color(0xFF111520), Color(0xFF554065), Color(0xFF111520), Color(0xFF302547)))
            val grooveCount = if (polished) 44 else 13
            val grooveStroke = Stroke(if (polished) .65.dp.toPx() else 1.dp.toPx())
            onDrawBehind {
                drawCircle(finish, radius)
                if (polished) drawCircle(Color(0xFF101017), radius * .51f)
                for (ring in 1..grooveCount) {
                    val grooveRadius = if (polished) .51f + ring * .0105f else .42f + ring * .037f
                    val alpha = if (polished && ring % 5 == 0) .14f else .055f
                    drawCircle(Color.White.copy(alpha = alpha), radius * grooveRadius, style = grooveStroke)
                }
            }
        })
        Box(Modifier.fillMaxSize(.48f).clip(CircleShape), contentAlignment = Alignment.Center) {
            Artwork(
                track?.artworkUri,
                Modifier.matchParentSize(),
                track?.contentUri?.takeIf { it.isNotBlank() },
                track?.scanStamp.orEmpty(),
                noteSize = noteSize,
                coverPath = track?.coverPath,
            )
            Box(Modifier.size(9.dp).background(Color(0xFF141327), CircleShape))
        }
    }
}

@Composable
fun AlbumRecord(cover: Track, title: String, subtitle: String, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.width(152.dp).clickable(onClickLabel = "Ouvrir l’album $title", onClick = onOpen).padding(8.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VinylDisc(cover, Modifier.fillMaxWidth())
        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun TrackRow(track: Track, favorite: Boolean, playing: Boolean, enabled: Boolean, onPlay: () -> Unit, onFavorite: () -> Unit, onMore: () -> Unit) {
    GlassSurface(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = track.available && enabled, onClickLabel = "Lire ${track.title}", onClick = onPlay)
                .padding(start = 10.dp, top = 8.dp, bottom = 8.dp)
                .semantics { stateDescription = if (!track.available) "Fichier indisponible" else if (playing) "Titre sélectionné dans le lecteur" else "Disponible" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(track.artworkUri, Modifier.size(52.dp), track.contentUri.takeIf { it.isNotBlank() }, track.scanStamp, reloadKey = enabled, coverPath = track.coverPath)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                Text(if (track.available) track.artist else "Indisponible · ${track.artist}", maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    if (favorite) "Retirer ${track.title} des favoris" else "Ajouter ${track.title} aux favoris",
                    tint = if (favorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onMore) { Icon(Icons.Default.MoreVert, "Actions du morceau ${track.title}") }
        }
    }
}

@Composable
fun EmptyState(title: String, detail: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun MiniPlayer(state: PlayerState, controller: PlayerController, open: () -> Unit) {
    val position by controller.position.collectAsStateWithLifecycle()
    Surface(color = Color(0xFF342B50), modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Ouvrir le lecteur", onClick = open)) {
        Column {
            LinearProgressIndicator(
                progress = { if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp).clearAndSetSemantics {},
            )
            Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(state.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = controller::previous, enabled = state.connected) { Icon(PreviousIcon, "Précédent") }
                IconButton(onClick = controller::toggle, enabled = state.connected) { Icon(if (state.playing) PauseIcon else Icons.Default.PlayArrow, if (state.playing) "Pause" else "Lire") }
                IconButton(onClick = controller::next, enabled = state.connected && state.queue.size > 1) { Icon(NextIcon, "Suivant") }
            }
        }
    }
}

/** Card shown when playback fails, offering to retry or to skip the title. */
@Composable
fun PlaybackErrorBanner(message: String, retry: () -> Unit, skip: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer, shape = RoundedCornerShape(16.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = retry) { Text("Réessayer") }
                OutlinedButton(onClick = skip) { Text("Passer le titre") }
            }
        }
    }
}

fun duration(ms: Long): String {
    val seconds = ms / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)
}
