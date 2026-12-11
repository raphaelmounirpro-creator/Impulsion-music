package be.raph.pulse.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private fun icon(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply { path(fill = SolidColor(Color.Black), pathBuilder = block) }.build()

private fun playbackOutline(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }.build()

val ShuffleIcon = playbackOutline("Shuffle") {
    moveTo(3f, 6f)
    curveTo(10f, 6f, 14f, 18f, 19f, 18f)
    lineTo(21f, 18f)
    moveTo(18f, 15f)
    lineTo(21f, 18f)
    lineTo(18f, 21f)
    moveTo(3f, 18f)
    curveTo(5.5f, 18f, 7.5f, 16.5f, 9.5f, 14f)
    moveTo(14f, 9f)
    curveTo(16f, 7f, 17.5f, 6f, 19f, 6f)
    lineTo(21f, 6f)
    moveTo(18f, 3f)
    lineTo(21f, 6f)
    lineTo(18f, 9f)
}

val RepeatIcon = repeatIcon(singleTrack = false)
val RepeatOneIcon = repeatIcon(singleTrack = true)

private fun repeatIcon(singleTrack: Boolean) =
    playbackOutline(if (singleTrack) "RepeatOne" else "Repeat") {
        moveTo(3f, 11f)
        curveTo(3f, 8f, 5.5f, 6f, 8f, 6f)
        lineTo(20f, 6f)
        moveTo(17f, 3f)
        lineTo(20f, 6f)
        lineTo(17f, 9f)
        moveTo(21f, 13f)
        curveTo(21f, 16f, 18.5f, 18f, 16f, 18f)
        lineTo(4f, 18f)
        moveTo(7f, 15f)
        lineTo(4f, 18f)
        lineTo(7f, 21f)
        if (singleTrack) {
            moveTo(10.5f, 11f)
            lineTo(12.5f, 9.5f)
            lineTo(12.5f, 14.5f)
        }
    }

val EqualizerIcon = icon("Equalizer") {
    moveTo(4f, 10f); lineTo(8f, 10f); lineTo(8f, 20f); lineTo(4f, 20f); close()
    moveTo(10f, 4f); lineTo(14f, 4f); lineTo(14f, 20f); lineTo(10f, 20f); close()
    moveTo(16f, 7f); lineTo(20f, 7f); lineTo(20f, 20f); lineTo(16f, 20f); close()
}

val PauseIcon = icon("Pause") {
    moveTo(6f, 4f); lineTo(10f, 4f); lineTo(10f, 20f); lineTo(6f, 20f); close()
    moveTo(14f, 4f); lineTo(18f, 4f); lineTo(18f, 20f); lineTo(14f, 20f); close()
}

val NextIcon = icon("Next") {
    moveTo(5f, 4f); lineTo(16f, 12f); lineTo(5f, 20f); close()
    moveTo(17f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(17f, 20f); close()
}

val PreviousIcon = icon("Previous") {
    moveTo(19f, 4f); lineTo(8f, 12f); lineTo(19f, 20f); close()
    moveTo(4f, 4f); lineTo(7f, 4f); lineTo(7f, 20f); lineTo(4f, 20f); close()
}

val NoteIcon = icon("Music") {
    moveTo(6f, 6f)
    lineTo(21f, 3f)
    lineTo(21f, 15f)
    curveTo(21f, 17.4f, 18.6f, 19f, 16.3f, 19f)
    curveTo(14.7f, 19f, 14f, 18.2f, 14f, 17.2f)
    curveTo(14f, 15.4f, 16.5f, 14f, 18.5f, 14.6f)
    lineTo(18.5f, 7f)
    lineTo(8.5f, 9f)
    lineTo(8.5f, 17.5f)
    curveTo(8.5f, 19.6f, 6.8f, 21f, 5.2f, 21f)
    curveTo(3.7f, 21f, 3f, 20.2f, 3f, 19.2f)
    curveTo(3f, 17.5f, 4.6f, 16.3f, 6f, 16.8f)
    close()
}

/** Three lines and a note: a music list, distinct from the favorite heart. */
val PlaylistIcon = icon("Playlist") {
    moveTo(3f, 5f); lineTo(14f, 5f); lineTo(14f, 7f); lineTo(3f, 7f); close()
    moveTo(3f, 9f); lineTo(14f, 9f); lineTo(14f, 11f); lineTo(3f, 11f); close()
    moveTo(3f, 13f); lineTo(10f, 13f); lineTo(10f, 15f); lineTo(3f, 15f); close()
    moveTo(17f, 5f); lineTo(22f, 5f); lineTo(22f, 7f); lineTo(19f, 7f); lineTo(19f, 17f)
    curveTo(19f, 19.2f, 17.2f, 21f, 15f, 21f); curveTo(12.8f, 21f, 11f, 19.2f, 11f, 17f)
    curveTo(11f, 14.8f, 12.8f, 13f, 15f, 13f); curveTo(15.7f, 13f, 16.4f, 13.2f, 17f, 13.5f); close()
}

/** Arrow into a tray: download/import. */
val DownloadIcon = icon("Download") {
    moveTo(11f, 3f); lineTo(13f, 3f); lineTo(13f, 12.2f); lineTo(16.6f, 8.6f); lineTo(18f, 10f)
    lineTo(12f, 16f); lineTo(6f, 10f); lineTo(7.4f, 8.6f); lineTo(11f, 12.2f); close()
    moveTo(4f, 18f); lineTo(20f, 18f); lineTo(20f, 21f); lineTo(4f, 21f); close()
}
