package uy.gero.marealocal

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class HiResTest {
    private fun bits(path: String): Int {
        // igual que ExoPlayer: "fLaC" + cabecera + STREAMINFO (42 bytes) como datos de inicio
        val head = File(path).inputStream().use { it.readNBytes(42) }
        return HiResAudioRenderer.flacBits(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_FLAC).setInitializationData(listOf(head)).build())
    }

    @Test fun detectaBits() {
        val dir = System.getenv("FLAC_DIR") ?: return
        assertEquals(24, bits("$dir/out.flac"))
        assertEquals(16, bits("$dir/t16.flac"))
    }
}
