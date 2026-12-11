package be.raph.pulse.core.model

import java.util.Locale

data class EqualizerProfile(val id: String, val name: String, val bass: Int, val mid: Int, val treble: Int)
data class EqualizerSettings(val enabled: Boolean = false, val bass: Int = 0, val mid: Int = 0, val treble: Int = 0, val profiles: List<EqualizerProfile> = emptyList())

object EqualizerBands {
    /** "60 Hz", "910 Hz", "3,6 kHz", "14 kHz". */
    fun frequencyLabel(hz: Int): String = when {
        hz < 1000 -> "$hz Hz"
        hz % 1000 == 0 || hz >= 10_000 -> "${(hz + 500) / 1000} kHz"
        else -> String.format(Locale.FRENCH, "%.1f kHz", hz / 1000.0)
    }

    /** Millibels to a signed decibel label: "+6 dB", "0 dB", "−3 dB". */
    fun levelLabel(millibels: Int): String {
        val db = Math.round(millibels / 100f)
        return when {
            db > 0 -> "+$db dB"
            db < 0 -> "−${-db} dB"
            else -> "0 dB"
        }
    }
}
