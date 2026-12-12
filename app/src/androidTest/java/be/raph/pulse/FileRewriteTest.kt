package be.raph.pulse

import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.data.download.MediaEngine
import be.raph.pulse.data.edit.LocalAudioTools
import be.raph.pulse.data.edit.WriteResult
import be.raph.pulse.data.source.FileFingerprint
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * The only code that rewrites the user's audio files: the new content must land in place, and an original saved
 * before an interrupted rewrite must come back at the next launch, even when the file cannot be reached any more.
 */
@RunWith(AndroidJUnit4::class)
class FileRewriteTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver get() = context.contentResolver
    private val guards get() = File(context.filesDir, "edit-pending")
    private val created = mutableListOf<Uri>()
    private lateinit var tools: LocalAudioTools

    @Before fun setUp() {
        check(context.packageName.endsWith(".qa"))
        guards.deleteRecursively()
        tools = LocalAudioTools(context, MediaEngine(context))
    }

    @After fun tearDown() {
        check(context.packageName.endsWith(".qa"))
        created.forEach { runCatching { resolver.delete(it, null, null) } }
        guards.deleteRecursively()
    }

    @Test fun rewriteReplacesTheContentAndLeavesNoSavedOriginal() = runBlocking {
        val uri = audioFile("original-content")
        val original = temp("original-content")
        val edited = temp("edited-content-longer")

        val result = tools.writeBack(uri, "", edited, original, consentGiven = false)

        assertTrue("Impulsion's own file is writable without consent: $result", result is WriteResult.Written)
        assertEquals(FileFingerprint.quick(edited), (result as WriteResult.Written).fingerprint)
        assertEquals("edited-content-longer", read(uri))
        assertTrue("No original may stay pending after a successful rewrite", guards.listFiles().orEmpty().isEmpty())
    }

    @Test fun interruptedRewriteGetsItsOriginalBackAtNextLaunch() = runBlocking {
        val uri = audioFile("")
        interruptedRewrite(uri, "original-content", "")

        assertEquals(1, tools.recoverInterrupted())

        assertEquals("original-content", read(uri))
        assertTrue(guards.listFiles().orEmpty().isEmpty())
        assertEquals("Nothing left to recover", 0, tools.recoverInterrupted())
    }

    @Test fun changedWhileWaitingForConsentIsNotOverwritten() = runBlocking {
        val uri = audioFile("newer-edit")
        val result = runCatching { tools.writeBack(uri, "", temp("our-edit"), temp("old"), consentGiven = true) }
        assertTrue(result.isFailure)
        assertEquals("newer-edit", read(uri))
        assertTrue(guards.listFiles().orEmpty().isEmpty())
    }

    @Test fun interruptedAfterCompleteWriteRecoversDatabaseWithoutReplacingAudio() = runBlocking {
        val uri = audioFile("before")
        val after = temp("after")
        val failed = runCatching {
            tools.writeBack(uri, "", after, temp("before"), true, "stable", "old", true) { error("simulate stop") }
        }
        assertTrue(failed.isFailure)
        var restored = false
        assertEquals(1, tools.recoverInterrupted { id, old, updated, cover ->
            restored = id == "stable" && old == "old" && updated == FileFingerprint.quick(after) && cover
        })
        assertTrue(restored)
        assertEquals("after", read(uri))
    }

    @Test fun unreachableFileHasItsOriginalPublishedInsteadOfLost() = runBlocking {
        val missing = Uri.parse("content://media/external/audio/media/987654321")
        val name = "Perdu ${UUID.randomUUID().toString().take(8)}"
        interruptedRewrite(missing, "precious-original", "Music/Ailleurs/$name.mp3")

        assertEquals(1, tools.recoverInterrupted())

        val published = resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.DISPLAY_NAME} = ?", arrayOf("$name (original).mp3"), null,
        )?.use { cursor -> if (cursor.moveToFirst()) Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cursor.getLong(0).toString()) else null }
        assertNotNull("The original must be published in Music/Impulsion", published)
        created += published!!
        assertEquals("precious-original", read(published))
        assertTrue(guards.listFiles().orEmpty().isEmpty())
    }

    /** What writeBack leaves on disk when the app is killed between saving the original and finishing the copy. */
    private fun interruptedRewrite(target: Uri, original: String, mediaPath: String) {
        File(guards, UUID.randomUUID().toString()).apply {
            mkdirs()
            File(this, "original").writeText(original)
            File(this, "target.txt").writeText("$target\n$mediaPath")
        }
    }

    private fun audioFile(content: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "rewrite-${UUID.randomUUID()}.mp3")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Impulsion-tests")
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values))
        created += uri
        resolver.openOutputStream(uri, "wt")!!.use { it.write(content.toByteArray()) }
        return uri
    }

    private fun temp(content: String) = File.createTempFile("rewrite", ".mp3", context.cacheDir).apply { writeText(content); deleteOnExit() }
    private fun read(uri: Uri) = resolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
}
