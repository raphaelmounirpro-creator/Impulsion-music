package be.raph.pulse

import android.Manifest
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
class CorruptMediaTest {
    @Test fun corruptReplacementIsReportedWithoutDeletingFavorite() = runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,if(Build.VERSION.SDK_INT>=33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
        val values=ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME,"Pulse-corrompu-QA.wav")
            put(MediaStore.Audio.Media.MIME_TYPE,"audio/wav")
            put(MediaStore.Audio.Media.IS_MUSIC,1)
            put(MediaStore.Audio.Media.RELATIVE_PATH,"Music/PulseQA")
            put(MediaStore.Audio.Media.IS_PENDING,1)
        }
        val uri=context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,values)!!
        val app=context.applicationContext as PulseApplication
        var id: String?=null
        try {
            val wave=ByteBuffer.allocate(16044).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt(16036); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(8000); putInt(16000); putShort(2); putShort(16); put("data".toByteArray()); putInt(16000)
            }
            context.contentResolver.openOutputStream(uri)!!.use { it.write(wave.array()) }
            context.contentResolver.update(uri,ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING,0) },null,null)
            app.repository.refresh(true)
            id=app.repository.tracks.first().single { it.contentUri==uri.toString() }.trackId
            app.repository.toggleFavorite(id!!)
            context.contentResolver.openOutputStream(uri,"wt")!!.use { it.write(byteArrayOf(1,2,3)) }
            val report=app.repository.refresh(true)
            assertTrue(report.issues.any { it.name=="Pulse-corrompu-QA.wav" })
            assertFalse(app.repository.tracks.first().single { it.trackId==id }.available)
            assertTrue(id in app.repository.favorites.first())
        } finally {
            id?.let { if(it in app.repository.favorites.first()) app.repository.toggleFavorite(it) }
            context.contentResolver.delete(uri,null,null)
        }
    }
}
