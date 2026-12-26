package com.android.s22present

import com.android.s22present.mochi.QgifDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class QgifDecoderTest {

    @Test
    fun decodePopCatRealAsset() {
        val file = resolveGifFile("pop-cat.qgif")
        assertTrue("pop-cat.qgif should exist at ${file.absolutePath}", file.exists())
        val anim = QgifDecoder.decode(file.readBytes())
        assertNotNull(anim)
        assertEquals(2, anim!!.frameCount)
        assertEquals(128, anim.width)
        assertEquals(64, anim.height)
        assertEquals(160L, anim.getDelayMs(0))
        assertEquals(160L, anim.getDelayMs(1))
        assertEquals(1024, anim.frames[0].size)
        assertFalse(anim.invertPolarity)
    }

    @Test
    fun decodeHelloRealAsset() {
        val file = resolveGifFile("Hello.qgif")
        assertTrue("Hello.qgif should exist at ${file.absolutePath}", file.exists())
        val anim = QgifDecoder.decode(file.readBytes())
        assertNotNull(anim)
        assertEquals(145, anim!!.frameCount)
        assertEquals(128, anim.width)
        assertEquals(64, anim.height)
        assertEquals(40L, anim.getDelayMs(0))
    }

    @Test
    fun decodeAllBundledGifs() {
        val dir = resolveGifFile("pop-cat.qgif").parentFile!!
        val files = dir.listFiles { _, name -> name.endsWith(".qgif", ignoreCase = true) }
        assertNotNull(files)
        assertTrue("Expected bundled .qgif files", files!!.isNotEmpty())
        for (f in files) {
            val anim = QgifDecoder.decode(f.readBytes())
            assertNotNull("Failed to decode ${f.name}", anim)
            assertTrue("Expected frames in ${f.name}", anim!!.frameCount > 0)
            assertTrue("Expected valid dimensions in ${f.name}", anim.width > 0 && anim.height > 0)
        }
    }

    @Test
    fun rejectTruncatedOrInvalidData() {
        assertNull(QgifDecoder.decode(byteArrayOf()))
        assertNull(QgifDecoder.decode(byteArrayOf(1, 2, 3)))
        // Claiming 1 frame of 128x64 but no pixel payload
        assertNull(QgifDecoder.decode(byteArrayOf(1, 0x80.toByte(), 0, 0x40, 0, 0x28, 0)))
    }

    @Test
    fun displayNameFormatting() {
        assertEquals("Action Pingpong", QgifDecoder.displayNameFor("action_pingpong.qgif"))
        assertEquals("Pop Cat", QgifDecoder.displayNameFor("pop-cat.qgif"))
        assertEquals("Hello", QgifDecoder.displayNameFor("Hello.qgif"))
    }

    private fun resolveGifFile(name: String): File {
        val candidates = listOf(
            File("gifs/$name"),
            File("../gifs/$name")
        )
        return candidates.firstOrNull { it.exists() } ?: candidates.first()
    }
}
