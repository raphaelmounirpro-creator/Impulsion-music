package be.raph.pulse.playback

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import be.raph.pulse.data.diagnostics.DiagnosticLog
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

@OptIn(UnstableApi::class)
internal open class PlaybackSessionCallback(
    private val diagnostics: DiagnosticLog,
    protected val appUid: Int,
) : MediaSession.Callback {
    override fun onConnectAsync(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.ConnectionResult> {
        if (controller.uid != appUid && session.isMediaNotificationController(controller)) {
            diagnostics.record("Session multimédia · connexion", code = "notification UID refusé")
            return Futures.immediateFuture(MediaSession.ConnectionResult.reject())
        }
        val result = connectionResult(session, controller).build()
        diagnostics.record(
            "Session multimédia · connexion",
            code = "${PlaybackCommands.controllerType(controller)} ${PlaybackCommands.navigation(result.availablePlayerCommands)}",
        )
        return Futures.immediateFuture(result)
    }

    protected open fun connectionResult(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult.AcceptedResultBuilder =
        MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            .setAvailablePlayerCommands(playerCommands(session, controller))

    protected open fun playerCommands(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): Player.Commands {
        if (controller.uid == appUid) {
            return MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
        }
        // Grant a stable set. Media3 intersects it with the live ExoPlayer commands after each change.
        return PlaybackCommands.external(controller.isTrusted)
    }

    override fun onPlayerInteractionFinished(
        session: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        playerCommands: Player.Commands,
    ) {
        if (!PlaybackCommands.hasNavigation(playerCommands)) return
        diagnostics.record(
            "Session multimédia · saut",
            code = "${PlaybackCommands.controllerType(controllerInfo)} ${PlaybackCommands.navigation(playerCommands)} " +
                "index=${session.player.currentMediaItemIndex}",
        )
    }
}

@OptIn(UnstableApi::class)
internal object PlaybackCommands {
    private val navigationCommands = intArrayOf(
        Player.COMMAND_SEEK_TO_PREVIOUS,
        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_NEXT,
        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
    )

    private val basicTransport = Player.Commands.Builder()
        .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
        .add(Player.COMMAND_GET_METADATA)
        .add(Player.COMMAND_PLAY_PAUSE)
        .addAll(*navigationCommands)
        .build()

    private val trustedTransport = basicTransport.buildUpon()
        .addAllReadOnlyCommands()
        .add(Player.COMMAND_PREPARE)
        .add(Player.COMMAND_STOP)
        .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        .add(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
        .add(Player.COMMAND_SEEK_BACK)
        .add(Player.COMMAND_SEEK_FORWARD)
        .add(Player.COMMAND_SET_REPEAT_MODE)
        .add(Player.COMMAND_SET_SHUFFLE_MODE)
        .build()

    fun external(trusted: Boolean): Player.Commands = if (trusted) trustedTransport else basicTransport

    fun hasNavigation(commands: Player.Commands): Boolean = commands.containsAny(*navigationCommands)

    fun navigation(commands: Player.Commands): String = with(commands) {
        "previous=${contains(Player.COMMAND_SEEK_TO_PREVIOUS)} " +
            "previousItem=${contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)} " +
            "next=${contains(Player.COMMAND_SEEK_TO_NEXT)} " +
            "nextItem=${contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)}"
    }

    fun controllerType(controller: MediaSession.ControllerInfo): String {
        val protocol = if (controller.controllerVersion == MediaSession.ControllerInfo.LEGACY_CONTROLLER_VERSION) "legacy" else "media3"
        return "$protocol trusted=${controller.isTrusted}"
    }

    fun logConnectionRequest(diagnostics: DiagnosticLog, controller: MediaSession.ControllerInfo, accepted: Boolean) {
        diagnostics.record("Session multimédia · service", code = "${controllerType(controller)} accepted=$accepted")
    }

    fun logAvailability(diagnostics: DiagnosticLog, player: Player, commands: Player.Commands) {
        diagnostics.record(
            "Lecteur · commandes disponibles",
            code = "${navigation(commands)} taille=${player.mediaItemCount} index=${player.currentMediaItemIndex} " +
                "shuffle=${player.shuffleModeEnabled} repeat=${player.repeatMode}",
        )
    }
}
