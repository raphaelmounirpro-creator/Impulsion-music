package be.raph.pulse.playback

import android.media.session.MediaSessionManager.RemoteUserInfo
import androidx.annotation.RequiresApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession

/** Called from the API 28+ framework adapter by LegacyButtonGuard (Media3 issue 3214). */
@RequiresApi(28)
@androidx.annotation.OptIn(UnstableApi::class)
internal fun normalizeController(info: RemoteUserInfo): RemoteUserInfo =
    if (info.packageName.isNullOrEmpty()) {
        RemoteUserInfo(MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME, info.pid, info.uid)
    } else info
