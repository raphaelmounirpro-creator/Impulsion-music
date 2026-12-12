package be.raph.pulse

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.data.download.AudioFormat
import be.raph.pulse.data.edit.AudioEditRules
import be.raph.pulse.data.edit.FileTags
import be.raph.pulse.data.source.FileFingerprint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Generated silence and a private cache directory only. No library access or network. */
@RunWith(AndroidJUnit4::class)
class NativeAudioTest {
    @Test fun allEncodersAndRetagWorkOffline() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PulseApplication
        val tools = app.audioTools
        val folder = File(app.cacheDir, "native-test-${System.nanoTime()}").apply { mkdirs() }
        try {
            val wav = File(folder, "silence.wav")
            val bytes = 44_100 * 2 * 4
            val data = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt(bytes + 36); put("WAVEfmt ".toByteArray())
                putInt(16); putShort(1); putShort(1); putInt(44_100); putInt(88_200)
                putShort(2); putShort(16); put("data".toByteArray()); putInt(bytes)
            }
            wav.writeBytes(data.array())
            val original = FileFingerprint.full(wav)
            for (format in AudioFormat.entries) {
                val encoded = File(folder, "test.${format.extension}")
                tools.ffmpeg(AudioEditRules.convertArguments(wav.path, encoded.path, format))
                assertTrue("Durée $format", tools.durationMs(encoded) in 3600..4400)
                val tagged = tools.retag(encoded, FileTags("Essai", "Impulsion", "Test"), null)
                assertTrue("Réécriture $format", tools.durationMs(tagged) in 3600..4400)
            }
            assertEquals(original, FileFingerprint.full(wav))
        } finally {
            folder.deleteRecursively()
        }
    }
}
