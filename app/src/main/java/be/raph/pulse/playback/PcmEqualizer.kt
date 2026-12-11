package be.raph.pulse.playback

import be.raph.pulse.core.model.EqualizerSettings
import kotlin.math.*

/** Low shelf, broad mid peak and high shelf, with independent state for each channel. */
internal class PcmEqualizer(private val sampleRate: Int, channels: Int) {
    private val filters = Array(channels) { Array(3) { Biquad() } }
    private var enabled = false

    init { require(sampleRate > 0 && channels > 0) }

    fun configure(settings: EqualizerSettings) {
        enabled = settings.enabled
        val gains = intArrayOf(settings.bass, settings.mid, settings.treble)
        val frequencies = doubleArrayOf(250.0, 1000.0, 4000.0)
        filters.forEach { channel ->
            channel.forEachIndexed { band, filter ->
                filter.configure(sampleRate, min(frequencies[band], sampleRate * 0.4), gains[band].coerceIn(-12, 12), band)
            }
        }
    }

    fun process(sample: Short, channel: Int): Short {
        if (!enabled) return sample
        var value = sample.toDouble()
        filters[channel].forEach { value = it.process(value) }
        return value.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    private class Biquad {
        private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
        private var a1 = 0.0; private var a2 = 0.0
        private var z1 = 0.0; private var z2 = 0.0

        fun configure(rate: Int, frequency: Double, gainDb: Int, band: Int) {
            z1 = 0.0; z2 = 0.0
            if (gainDb == 0) {
                b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
                return
            }
            val amplitude = 10.0.pow(gainDb / 40.0)
            val omega = 2 * PI * frequency / rate
            val cosine = cos(omega)
            val alpha = sin(omega) / sqrt(2.0)
            val shelf = 2 * sqrt(amplitude) * alpha
            val c = when (band) {
                0 -> doubleArrayOf(
                    amplitude * ((amplitude + 1) - (amplitude - 1) * cosine + shelf),
                    2 * amplitude * ((amplitude - 1) - (amplitude + 1) * cosine),
                    amplitude * ((amplitude + 1) - (amplitude - 1) * cosine - shelf),
                    (amplitude + 1) + (amplitude - 1) * cosine + shelf,
                    -2 * ((amplitude - 1) + (amplitude + 1) * cosine),
                    (amplitude + 1) + (amplitude - 1) * cosine - shelf,
                )
                1 -> doubleArrayOf(1 + alpha * amplitude, -2 * cosine, 1 - alpha * amplitude,
                    1 + alpha / amplitude, -2 * cosine, 1 - alpha / amplitude)
                else -> doubleArrayOf(
                    amplitude * ((amplitude + 1) + (amplitude - 1) * cosine + shelf),
                    -2 * amplitude * ((amplitude - 1) + (amplitude + 1) * cosine),
                    amplitude * ((amplitude + 1) + (amplitude - 1) * cosine - shelf),
                    (amplitude + 1) - (amplitude - 1) * cosine + shelf,
                    2 * ((amplitude - 1) - (amplitude + 1) * cosine),
                    (amplitude + 1) - (amplitude - 1) * cosine - shelf,
                )
            }
            b0 = c[0] / c[3]; b1 = c[1] / c[3]; b2 = c[2] / c[3]
            a1 = c[4] / c[3]; a2 = c[5] / c[3]
        }

        fun process(input: Double): Double {
            val output = b0 * input + z1
            z1 = b1 * input - a1 * output + z2
            z2 = b2 * input - a2 * output
            return output
        }
    }
}
