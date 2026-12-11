package be.raph.pulse.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.*
import org.junit.Test

class PlaybackRulesTest {
    private var now = 1_000L
    private val timer = SleepTimer { now }

    @Test fun timerCountsDownOnTheMonotonicClock() {
        timer.startMinutes(15)
        assertEquals(SleepTimerState.At(1_000L + 15 * 60_000), timer.state.value)
        assertEquals(15, timer.remainingMinutes())
        now += 14 * 60_000 + 1
        assertEquals(1, timer.remainingMinutes())
        now += 120_000
        assertEquals(0, timer.remainingMinutes())
    }

    @Test fun endOfTrackAndCancel() {
        timer.stopAtEndOfTrack()
        assertEquals(SleepTimerState.EndOfTrack, timer.state.value)
        assertNull(timer.remainingMinutes())
        timer.cancel()
        assertEquals(SleepTimerState.Off, timer.state.value)
    }

    @Test(expected = IllegalArgumentException::class)
    fun timerRejectsInvalidDurations() { timer.startMinutes(0) }

    @Test fun errorCodesMapToActionableMessages() {
        assertTrue(PlaybackErrors.message(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND).contains("introuvable"))
        assertTrue(PlaybackErrors.message(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED).contains("endommagé"))
        assertTrue(PlaybackErrors.message(PlaybackException.ERROR_CODE_DECODING_FAILED).contains("décodé"))
        assertTrue(PlaybackErrors.message(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED).contains("sortie audio"))
        assertEquals("La lecture de ce titre a échoué.", PlaybackErrors.message(PlaybackException.ERROR_CODE_UNSPECIFIED))
    }
}
