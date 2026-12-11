package be.raph.pulse.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import be.raph.pulse.core.model.EqualizerSettings
import java.nio.ByteBuffer

/** Always in the PCM chain: toggling EQ does not flush or recreate the AudioTrack. */
@UnstableApi
class EqualizerAudioProcessor(private val effects: AudioEffectsManager) : BaseAudioProcessor() {
    private var filter: PcmEqualizer? = null
    private var applied: EqualizerSettings? = null

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush() {
        filter = if (inputAudioFormat == AudioFormat.NOT_SET) null
            else PcmEqualizer(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        applied = null
        effects.release()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val settings = effects.settings
        val pcm = checkNotNull(filter)
        if (applied != settings) {
            pcm.configure(settings)
            applied = settings
        }
        var channel = 0
        while (inputBuffer.remaining() >= 2) {
            output.putShort(pcm.process(inputBuffer.short, channel))
            channel = (channel + 1) % inputAudioFormat.channelCount
        }
        output.flip()
        effects.processed(settings, inputAudioFormat.sampleRate)
    }

    override fun onReset() {
        filter = null
        applied = null
        effects.release()
    }
}
