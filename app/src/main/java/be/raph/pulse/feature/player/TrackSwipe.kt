package be.raph.pulse.feature.player

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

internal fun Modifier.trackSwipe(
    enabled: Boolean,
    previous: () -> Unit,
    next: () -> Unit,
): Modifier = if (!enabled) this else pointerInput(previous, next) {
    val threshold = 48.dp.toPx()
    var displacement = 0f
    detectHorizontalDragGestures(
        onDragStart = { displacement = 0f },
        onHorizontalDrag = { _, amount -> displacement += amount },
        onDragEnd = {
            when {
                displacement <= -threshold -> next()
                displacement >= threshold -> previous()
            }
        },
    )
}
