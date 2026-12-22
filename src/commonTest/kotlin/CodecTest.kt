package io.github.sealdice.codec

import kotlin.test.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class CodecTest {
    @Test fun duration() {
        assertEquals(1.seconds, calculatePcmDuration(ByteArray(48000)))
        assertEquals(Duration.ZERO, calculatePcmDuration(ByteArray(100), channelCount = 0))
    }

    @Test fun imageInfo() {
        val header = "GIF89a".encodeToByteArray() + byteArrayOf(1, 1, 24, 0, 0, 0, 0)
        assertEquals(ImageInfo(ImageFormat.GIF, 257, 24), getImageInfo(header))
        assertFailsWith<IllegalArgumentException> { getImageInfo(byteArrayOf()) }
    }
}
