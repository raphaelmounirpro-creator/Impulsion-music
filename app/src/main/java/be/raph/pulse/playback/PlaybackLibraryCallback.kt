package be.raph.pulse.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult.AcceptedResultBuilder
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import be.raph.pulse.PulseApplication
import kotlinx.coroutines.CoroutineScope
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures.immediateFailedFuture
import com.google.common.util.concurrent.Futures.immediateFuture
import com.google.common.util.concurrent.ListenableFuture

/** Projects the active playlist for car browsers. ExoPlayer still owns all queue state. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PlaybackLibraryCallback(
    app: PulseApplication,
    scope: CoroutineScope,
) : MusicLibraryCallback(app, scope) {
    override fun connectionResult(session: MediaSession, controller: ControllerInfo): AcceptedResultBuilder =
        super.connectionResult(session, controller)
            .setAvailableSessionCommands(when {
                canSelectQueueItem(session, controller) -> browseCommands
                canBrowse(session, controller) -> queueCommands
                else -> SessionCommands.EMPTY
            })

    override fun playerCommands(session: MediaSession, controller: ControllerInfo): Player.Commands {
        val commands = super.playerCommands(session, controller)
        if (!canSelectInCar(session, controller)) return commands
        return commands.buildUpon().add(Player.COMMAND_SET_MEDIA_ITEM).build()
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> = immediateFuture(
        if (canBrowse(session, browser)) LibraryResult.ofItem(root, params)
        else LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED),
    )

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (!canBrowse(session, browser)) return immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        val player = session.player
        if (parentId != QUEUE_ID && canSelectQueueItem(session, browser))
            return super.onGetChildren(session, browser, parentId, page, pageSize, params)
        val children = when (parentId) {
            root.mediaId -> if (page == 0) listOf(queueFolder) else emptyList()
            QUEUE_ID -> {
                val count = player.mediaItemCount.toLong()
                val start = page.toLong() * pageSize
                val end = (start + pageSize).coerceAtMost(count)
                val playable = canSelectQueueItem(session, browser)
                (start.coerceAtMost(count).toInt() until end.toInt()).map { index ->
                    browseItem(player.getMediaItemAt(index), index, playable)
                }
            }
            else -> return immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        }
        return immediateFuture(LibraryResult.ofItemList(children, params))
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        if (!canBrowse(session, browser)) return immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        val player = session.player
        if (mediaId != QUEUE_ID && !mediaId.startsWith("$QUEUE_ID/") && canSelectQueueItem(session, browser))
            return super.onGetItem(session, browser, mediaId)
        val item = when (mediaId) {
            root.mediaId -> root
            QUEUE_ID -> queueFolder
            else -> queueIndex(player, mediaId)?.let { index ->
                browseItem(player.getMediaItemAt(index), index, canSelectQueueItem(session, browser))
            }
        }
        return immediateFuture(
            item?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE),
        )
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> {
        if (controller.uid == appUid && mediaItems.all { it.localConfiguration != null }) {
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }
        if (!canSelectQueueItem(mediaSession, controller)) {
            return immediateFailedFuture(SecurityException("Queue selection denied"))
        }
        if (mediaItems.singleOrNull()?.mediaId?.startsWith("$QUEUE_ID/") != true) {
            if (controller.uid != appUid && mediaItems.size != 1)
                return immediateFailedFuture(IllegalArgumentException("Expected a single selection"))
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }
        val player = mediaSession.player
        val index = mediaItems.singleOrNull()?.let { queueIndex(player, it.mediaId) }
            ?: return immediateFailedFuture(IllegalArgumentException("Unknown queue item"))
        // Use the existing items, including their resolved local URIs. Ignore the caller's URI and metadata.
        val queue = List(player.mediaItemCount, player::getMediaItemAt)
        return immediateFuture(MediaItemsWithStartPosition(queue, index, C.TIME_UNSET))
    }

    private fun canBrowse(session: MediaSession, controller: ControllerInfo) =
        controller.packageName != ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME &&
            (controller.isTrusted || canSelectQueueItem(session, controller))

    private fun canSelectInCar(session: MediaSession, controller: ControllerInfo) =
        session.isAutoCompanionController(controller) && (controller.isTrusted || controller.isPackageNameVerified)

    private fun canSelectQueueItem(session: MediaSession, controller: ControllerInfo) =
        controller.uid == appUid || canSelectInCar(session, controller)

    private fun queueIndex(player: Player, mediaId: String): Int? {
        val index = mediaId.substringAfter("$QUEUE_ID/", "").substringBefore('/').toIntOrNull() ?: return null
        return index.takeIf { it in 0 until player.mediaItemCount && itemId(player.getMediaItemAt(it), it) == mediaId }
    }

    private fun browseItem(item: MediaItem, index: Int, playable: Boolean): MediaItem = MediaItem.Builder()
        .setMediaId(itemId(item, index))
        .setMediaMetadata(MediaMetadata.Builder()
            .setTitle(item.mediaMetadata.title)
            .setArtist(item.mediaMetadata.artist)
            .setAlbumTitle(item.mediaMetadata.albumTitle)
            .setIsBrowsable(false)
            .setIsPlayable(playable)
            .build())
        .build()

    private fun itemId(item: MediaItem, index: Int) = "$QUEUE_ID/$index/${item.mediaId}"

    companion object {
        const val QUEUE_ID = "queue"
        private val queueCommands = SessionCommands.Builder()
            .add(SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT)
            .add(SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN)
            .add(SessionCommand.COMMAND_CODE_LIBRARY_GET_ITEM)
            .add(SessionCommand.COMMAND_CODE_LIBRARY_SUBSCRIBE)
            .add(SessionCommand.COMMAND_CODE_LIBRARY_UNSUBSCRIBE)
            .build()
        private val browseCommands = queueCommands.buildUpon()
            .add(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH)
            .add(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT)
            .build()
    }
}
