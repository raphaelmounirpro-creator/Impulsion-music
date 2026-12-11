package be.raph.pulse.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.ceil

sealed interface SleepTimerState {
    data object Off : SleepTimerState
    data object EndOfTrack : SleepTimerState
    /** Deadline on the monotonic clock, so changing the device time does not move it. */
    data class At(val deadlineElapsedMs: Long) : SleepTimerState
}

/** Shared by the screens (which set it) and the playback service (which enforces it, even when locked). */
class SleepTimer(private val clock: () -> Long) {
    private val mutableState = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state = mutableState.asStateFlow()

    fun startMinutes(minutes: Int) {
        require(minutes in 1..600)
        startIn(minutes * 60_000L)
    }

    fun startIn(durationMs: Long) {
        require(durationMs > 0)
        mutableState.value = SleepTimerState.At(clock() + durationMs)
    }

    fun stopAtEndOfTrack() { mutableState.value = SleepTimerState.EndOfTrack }

    fun cancel() { mutableState.value = SleepTimerState.Off }

    fun remainingMs(): Long? = (state.value as? SleepTimerState.At)?.let { (it.deadlineElapsedMs - clock()).coerceAtLeast(0) }

    /** Rounded up so that "1 min" is shown until the very end. */
    fun remainingMinutes(): Int? = remainingMs()?.let { ceil(it / 60_000.0).toInt() }
}
