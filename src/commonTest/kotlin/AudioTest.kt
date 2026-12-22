package io.github.sealdice.codec

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class AudioTest {
    @Test fun pcmWavPreservesCompleteSamples() {
        val pcm = ByteArray(960) { (it * 31).toByte() }
        val header = ("52494646e403000057415645666d74201000000001000100" +
            "c05d000080bb00000200100064617461c0030000").hexToByteArray()
        val decoded = audioToPcm(header + pcm)
        assertContentEquals(pcm, decoded)
        assertEquals(20.milliseconds, calculatePcmDuration(decoded))
    }

    @Test fun tencentSilkPadsOnlyTheLastPacket() {
        val pcm = ByteArray(962) { (it * 31).toByte() }
        val encoded = silkEncode(pcm)
        assertContentEquals(silkEncode(pcm.copyOf(1920)), encoded)
        val header = "\u0002#!SILK_V3".encodeToByteArray()
        assertContentEquals(header, encoded.copyOfRange(0, header.size))
        var offset = header.size
        repeat(2) {
            val size = (encoded[offset].toInt() and 255) or ((encoded[offset + 1].toInt() and 255) shl 8)
            assertTrue(size in 1..1250)
            offset += 2 + size
        }
        assertEquals(encoded.size, offset)
    }
}
