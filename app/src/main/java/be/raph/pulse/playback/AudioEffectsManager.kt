package be.raph.pulse.playback

import be.raph.pulse.core.model.EqualizerSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqualizerBand(val centerHz: Int, val levelMillibels: Int)
data class EqualizerCapability(
    val supported: Boolean = false,
    val active: Boolean = false,
    val bands: List<EqualizerBand> = emptyList(),
    val message: String = "Lancez un morceau pour utiliser l’égaliseur.",
)

/** Immutable settings cross to the audio thread; no platform audio effect is used. */
class AudioEffectsManager {
    @Volatile var settings = EqualizerSettings()
        private set
    private val mutableCapability = MutableStateFlow(EqualizerCapability())
    val capability = mutableCapability.asStateFlow()
    private var lastProcessed: Pair<EqualizerSettings, Int>? = null

    fun apply(value: EqualizerSettings) { settings = value }

    /** Report only settings that have actually processed a PCM buffer. */
    internal fun processed(value: EqualizerSettings, sampleRate: Int) {
        val processed = value to sampleRate
        if (lastProcessed == processed) return
        lastProcessed = processed
        mutableCapability.value = EqualizerCapability(
            supported = true, active = value.enabled,
            bands = listOf(EqualizerBand(minOf(250, sampleRate * 2 / 5), value.bass.coerceIn(-12, 12) * 100),
                EqualizerBand(minOf(1000, sampleRate * 2 / 5), value.mid.coerceIn(-12, 12) * 100),
                EqualizerBand(minOf(4000, sampleRate * 2 / 5), value.treble.coerceIn(-12, 12) * 100)),
            message = if (value.enabled) "Égaliseur logiciel actif sur la lecture en cours."
                else "Égaliseur désactivé : le son original est conservé.",
        )
    }

    fun release() {
        lastProcessed = null
        mutableCapability.value = EqualizerCapability()
    }
}
