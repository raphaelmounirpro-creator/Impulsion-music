package be.raph.pulse

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import be.raph.pulse.core.model.EqualizerSettings
import be.raph.pulse.playback.AudioEffectsManager
import be.raph.pulse.playback.EqualizerAudioProcessor
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class EqualizerProcessorTest {
    @Test fun togglingProducesNonSilentBuffersWithoutReconfiguration() {
        val effects = AudioEffectsManager()
        val processor = EqualizerAudioProcessor(effects)
        processor.reset() // Media3 may reset a processor before it has ever been configured.
        val format = AudioFormat(48000, 2, C.ENCODING_PCM_16BIT)
        assertEquals(format, processor.configure(format))
        processor.flush()
        repeat(12) { toggle ->
            val enabled = toggle % 2 == 0
            effects.apply(EqualizerSettings(enabled, bass = 6, mid = -3, treble = 4))
            val input = ByteBuffer.allocateDirect(19200).order(ByteOrder.nativeOrder())
            repeat(4800) { sample ->
                input.putShort((sin(2 * PI * 440 * sample / 48000) * 1000).toInt().toShort())
                input.putShort(0)
            }
            input.flip()
            processor.queueInput(input)
            assertFalse(input.hasRemaining())
            val output = processor.output.order(ByteOrder.nativeOrder())
            assertEquals(19200, output.remaining())
            var energy = 0.0
            repeat(4800) {
                val left = output.short.toDouble()
                energy += left * left
                assertEquals(0.toShort(), output.short)
            }
            assertTrue("Audio must not become silent after toggle $toggle", energy > 1_000_000)
            assertEquals(enabled, effects.capability.value.active)
        }
        processor.queueEndOfStream()
        assertTrue(processor.isEnded)
        processor.reset()
        assertFalse(effects.capability.value.supported)
    }
}
