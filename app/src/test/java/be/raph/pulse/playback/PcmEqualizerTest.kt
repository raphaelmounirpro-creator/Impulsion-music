package be.raph.pulse.playback

import be.raph.pulse.core.model.EqualizerSettings
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class PcmEqualizerTest {
    @Test fun disabledAndNeutralPreserveEverySample() {
        val filter = PcmEqualizer(48000, 2)
        for (settings in listOf(EqualizerSettings(bass = 12, mid = -12), EqualizerSettings(enabled = true))) {
            filter.configure(settings)
            for (sample in Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt()) {
                assertEquals(sample.toShort(), filter.process(sample.toShort(), 0))
            }
        }
    }

    @Test fun eachBandChangesTheSignalWithoutSilencingIt() {
        for ((frequency, boost, cut) in listOf(
            Triple(60, EqualizerSettings(true, bass = 6), EqualizerSettings(true, bass = -6)),
            Triple(1000, EqualizerSettings(true, mid = 6), EqualizerSettings(true, mid = -6)),
            Triple(12000, EqualizerSettings(true, treble = 6), EqualizerSettings(true, treble = -6)),
        )) {
            assertTrue(rms(48000, frequency, boost) > 1200)
            assertTrue(rms(48000, frequency, cut) in 300.0..600.0)
        }
    }

    @Test fun togglesAndExtremeSettingsKeepAudioAtDifferentSampleRates() {
        for (rate in listOf(8000, 44100, 48000, 96000)) {
            val filter = PcmEqualizer(rate, 2)
            repeat(6) { toggle ->
                filter.configure(EqualizerSettings(enabled = toggle % 2 == 0, bass = 12, mid = -12, treble = 12))
                var energy = 0.0
                repeat(rate / 5) { index ->
                    val input = (sin(2 * PI * 440 * index / rate) * 1000).toInt().toShort()
                    val output = filter.process(input, 0)
                    energy += output.toDouble() * output
                    assertEquals(0.toShort(), filter.process(0, 1))
                }
                assertTrue(energy > 1_000_000)
            }
        }
    }

    @Test fun saturationClampsInsteadOfWrapping() {
        val filter = PcmEqualizer(48000, 1)
        filter.configure(EqualizerSettings(enabled = true, bass = 12, mid = 12, treble = 12))
        var output: Short = 0
        repeat(48000) { output = filter.process(30000, 0) }
        assertEquals(Short.MAX_VALUE, output)
    }

    private fun rms(rate: Int, frequency: Int, settings: EqualizerSettings): Double {
        val filter = PcmEqualizer(rate, 1)
        filter.configure(settings)
        var energy = 0.0
        repeat(rate) { index ->
            val output = filter.process((sin(2 * PI * frequency * index / rate) * 1000).toInt().toShort(), 0)
            if (index >= rate / 2) energy += output.toDouble() * output
        }
        return sqrt(energy / (rate / 2))
    }
}
