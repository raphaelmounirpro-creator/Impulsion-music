package be.raph.pulse.playback

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionError
import be.raph.pulse.PulseApplication
import be.raph.pulse.data.database.Track
import be.raph.pulse.feature.library.LibraryIndex
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Resolve catalogue selections from the phone's index, never from controller-supplied URIs. */
@androidx.annotation.OptIn(UnstableApi::class)
internal open class MusicLibraryCallback(private val app: PulseApplication, scope: CoroutineScope) :
    PlaybackSessionCallback(app.diagnostics, Process.myUid()), MediaLibrarySession.Callback {
    private val worker = scope.coroutineContext + Dispatchers.Default
    private val repository = app.repository

    protected val queueFolder = folder(PlaybackLibraryCallback.QUEUE_ID, "File d’attente")

    private fun folder(id: String, title: String, subtitle: String? = null) =
        MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder()
            .setTitle(title).setSubtitle(subtitle).setIsBrowsable(true).setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build()

    protected val root = folder("impulsion", "Impulsion Music")
    private val sections = listOf(folder("tracks", "Titres"), folder("favorites", "Favoris"),
        folder("playlists", "Playlists"), folder("albums", "Albums"))

    private suspend fun index(): LibraryIndex {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        if (app.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return LibraryIndex()
        return LibraryIndex.build(repository.tracks.first(), app.settings.excludedFolders.first())
    }

    private suspend fun tracks(parent: String, index: LibraryIndex): List<Track> = when {
        parent == "tracks" -> index.available
        parent == "favorites" -> {
            val ids = repository.favorites.first().toSet()
            index.available.filter { it.trackId in ids || index.canonicalIds[it.trackId] in ids }
        }
        parent.startsWith("albums/") -> index.albums.firstOrNull {
            it.cover.trackId == parent.substringAfter('/')
        }?.tracks.orEmpty()
        parent.startsWith("playlists/") -> {
            val byId = index.available.associateBy { it.trackId }
            repository.playlistTracks(parent.substringAfter('/')).first().mapNotNull { byId[it.trackId] }
        }
        parent.startsWith("search/") -> index.search(repository, android.net.Uri.decode(parent.substringAfter('/')))
        else -> emptyList()
    }

    // Only the browse ID includes the collection. The player and saved queue always use stable track IDs.
    private fun song(parent: String, track: Track) = MediaItem.Builder().setMediaId("$parent/${track.trackId}")
        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
            .setSubtitle(track.artist).setAlbumTitle(track.album).setIsBrowsable(false).setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()).build()

    private suspend fun children(parent: String, page: Int, size: Int): List<MediaItem> {
        val start = page.toLong() * size
        if (page < 0 || size <= 0 || start > Int.MAX_VALUE) return emptyList()
        fun <T> List<T>.slicePage() = asSequence().drop(start.toInt()).take(size)
        return when (parent) {
            root.mediaId -> sections.slicePage().toList()
            "playlists" -> (listOf(queueFolder) + repository.playlists.first().map {
                folder("playlists/${it.playlistId}", it.name)
            }).slicePage().toList()
            "albums" -> index().albums.slicePage().map { folder("albums/${it.cover.trackId}", it.title, it.artist) }.toList()
            else -> tracks(parent, index()).slicePage().map { song(parent, it) }.toList()
        }
    }

    override fun onGetChildren(session: MediaLibrarySession, browser: ControllerInfo, parentId: String,
        page: Int, pageSize: Int, params: LibraryParams?) = SuspendToFutureAdapter.launchFuture(worker) {
        LibraryResult.ofItemList(children(parentId, page, pageSize), params)
    }

    override fun onGetItem(session: MediaLibrarySession, browser: ControllerInfo, mediaId: String) =
        SuspendToFutureAdapter.launchFuture(worker) {
            val parent = mediaId.substringBeforeLast('/', root.mediaId)
            val item = when {
                mediaId == root.mediaId -> root
                parent == root.mediaId || parent == "albums" || parent == "playlists" ->
                    children(parent, 0, Int.MAX_VALUE).firstOrNull { it.mediaId == mediaId }
                else -> tracks(parent, index()).firstOrNull { it.trackId == mediaId.substringAfterLast('/') }
                    ?.let { song(parent, it) }
            }
            if (item != null) LibraryResult.ofItem(item, null) else LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

    private fun searchId(query: String) = "search/" + android.net.Uri.encode(query)

    override fun onSearch(session: MediaLibrarySession, browser: ControllerInfo, query: String, params: LibraryParams?) =
        SuspendToFutureAdapter.launchFuture(worker) {
            val count = tracks(searchId(query), index()).size
            withContext(Dispatchers.Main) { session.notifySearchResultChanged(browser, query, count, params) }
            LibraryResult.ofVoid()
        }

    override fun onGetSearchResult(session: MediaLibrarySession, browser: ControllerInfo, query: String,
        page: Int, pageSize: Int, params: LibraryParams?) =
        onGetChildren(session, browser, searchId(query), page, pageSize, params)

    private suspend fun playable(track: Track) =
        mediaItem(track.copy(contentUri = repository.resolveTrack(track).uri))

    private suspend fun resolve(items: List<MediaItem>, index: LibraryIndex): List<MediaItem> {
        val byId = index.available.associateBy { it.trackId }
        return items.map { playable(requireNotNull(byId[it.mediaId.substringAfterLast('/')]) { "Titre indisponible" }) }
    }

    override fun onAddMediaItems(session: MediaSession, controller: ControllerInfo, mediaItems: List<MediaItem>) =
        if (controller.uid == Process.myUid() && mediaItems.all { it.localConfiguration != null })
            Futures.immediateFuture(mediaItems)
        else SuspendToFutureAdapter.launchFuture(worker) { resolve(mediaItems, index()) }

    override fun onSetMediaItems(session: MediaSession, controller: ControllerInfo, mediaItems: List<MediaItem>,
        startIndex: Int, startPositionMs: Long): ListenableFuture<MediaItemsWithStartPosition> {
        if (controller.uid == Process.myUid() && mediaItems.all { it.localConfiguration != null })
            return Futures.immediateFuture(MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
        return SuspendToFutureAdapter.launchFuture(worker) {
            val index = index()
            val item = mediaItems.singleOrNull()
            if (item == null) return@launchFuture MediaItemsWithStartPosition(resolve(mediaItems, index), startIndex, startPositionMs)
            val query = item.requestMetadata.searchQuery
            val parent = if (query != null) searchId(query) else item.mediaId.substringBeforeLast('/', "tracks")
            val queue = tracks(parent, index)
            val selected = if (query != null) 0 else queue.indexOfFirst { it.trackId == item.mediaId.substringAfterLast('/') }
            require(selected in queue.indices) { "Titre indisponible" }
            MediaItemsWithStartPosition(queue.map { playable(it) }, selected, startPositionMs)
        }
    }
}
