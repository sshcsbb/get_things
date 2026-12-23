package io.github.sshcsbb.clipcrate

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Runs the real Python, yt-dlp and FFmpeg on a device, using a local file instead of a website. */
@RunWith(AndroidJUnit4::class)
class EngineTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun convertsAndSavesEveryAudioFormat() {
        val source = File(context.cacheDir, "tone.wav")
        source.writeBytes(toneWav())
        for (format in AudioFormat.values()) {
            val dir = File(context.cacheDir, "test-" + format.ext)
            val file = Engine.download(
                context, "file://" + source.absolutePath, Choice.Audio(format), dir, "test-" + format.ext,
                extraOptions = listOf("--enable-file-urls")
            ) { _, _ -> }
            assertEquals(format.ext, file.extension)
            assertTrue(file.length() > 0)

            val uri = MediaSaver.save(context, file, "ClipCrate test")
            val saved = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().size }
            assertEquals(file.length(), saved.toLong())
            context.contentResolver.delete(uri, null, null)
            dir.deleteRecursively()
        }
    }

    private fun toneWav(): ByteArray {
        val rate = 44100
        val samples = rate * 2
        val buffer = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
        buffer.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        buffer.put("data".toByteArray()).putInt(samples * 2)
        for (i in 0 until samples) buffer.putShort((Math.sin(i * 2 * Math.PI * 440 / rate) * 8000).toInt().toShort())
        return buffer.array()
    }
}
