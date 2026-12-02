package uy.gero.marealocal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.File

class FlacReaderTest {
    @Test fun leeCalidadLetraYTapa() {
        val f = File(System.getProperty("flac.test") ?: return)
        if (!f.exists()) return
        val r = FlacReader.parse(DataInputStream(f.inputStream().buffered()), wantPicture = true)!!
        assertEquals(96000, r.info.sampleRate)
        assertEquals(24, r.info.bits)
        assertEquals(2, r.info.channels)
        assertEquals("24-bit · 96 kHz", r.info.quality)
        assertTrue(r.info.hiRes)
        val lines = parseLrc(r.info.lyrics!!)
        assertEquals(2, lines.size); assertEquals(2500L, lines[1].timeMs); assertEquals("Segunda", lines[1].text)
        assertNotNull(r.picture)
        assertEquals(0xFF.toByte(), r.picture!![0]); assertEquals(0xD8.toByte(), r.picture!![1]) // JPEG
    }

    @Test fun ordenNatural() {
        val l = listOf("10. b.flac", "2. a.flac", "01. c.flac").sortedWith(NaturalOrder)
        assertEquals(listOf("01. c.flac", "2. a.flac", "10. b.flac"), l)
    }
}
