@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import io.github.sealdice.codec.audioToPcm
import io.github.sealdice.codec.silkEncode
import kotlinx.cinterop.*
import platform.posix.*

private val header = "\u0002#!SILK_V3".encodeToByteArray()

private fun checkPackets(silk: ByteArray, expected: Int) {
    check(silk.copyOfRange(0, header.size).contentEquals(header))
    var offset = header.size
    repeat(expected) {
        val size = (silk[offset].toInt() and 255) or ((silk[offset + 1].toInt() and 255) shl 8)
        check(size in 1..1250)
        offset += 2 + size
    }
    check(offset == silk.size)
}

internal fun checkAudio() {
    val pcm = ByteArray(960) { (it * 31).toByte() }
    val wav = ("52494646e403000057415645666d74201000000001000100" +
        "c05d000080bb00000200100064617461c0030000").hexToByteArray() + pcm
    check(audioToPcm(wav).contentEquals(pcm))
    checkPackets(silkEncode(pcm), 1)
    checkPackets(silkEncode(ByteArray(2)), 1)
    val partial = pcm + byteArrayOf(1, 2)
    val encoded = silkEncode(partial)
    checkPackets(encoded, 2)
    check(encoded.contentEquals(silkEncode(partial.copyOf(1920))))
    checkPackets(silkEncode(ByteArray(48000)), 50)
    for (input in listOf(byteArrayOf(), byteArrayOf(1, 2, 3), wav.copyOf(40))) {
        check(runCatching { audioToPcm(input) }.exceptionOrNull() is IllegalArgumentException)
    }
    for (input in listOf(byteArrayOf(), byteArrayOf(1))) {
        check(runCatching { silkEncode(input) }.exceptionOrNull() is IllegalArgumentException)
    }
    println("Exact WAV PCM, SILK framing, silence, final packet padding and invalid inputs OK")
}

// Command line mode for smoke/test_audio.py. Production code never opens files.
internal fun convertAudio(args: Array<String>) {
    require(args.size == 3) { "Expected input audio, output PCM and output SILK paths" }
    val file = checkNotNull(fopen(args[0], "rb"))
    val input = try {
        check(fseek(file, 0, SEEK_END) == 0)
        val length = ftell(file)
        require(length in 1..Int.MAX_VALUE.toLong())
        rewind(file)
        ByteArray(length.toInt()).also { bytes ->
            bytes.usePinned { check(fread(it.addressOf(0), 1uL, length.toULong(), file) == length.toULong()) }
        }
    } finally {
        fclose(file)
    }
    val pcm = audioToPcm(input)
    val silk = silkEncode(pcm)
    checkPackets(silk, (pcm.size - 1) / 960 + 1)
    writeFile(args[1], pcm)
    writeFile(args[2], silk)
}

private fun writeFile(path: String, data: ByteArray) {
    val file = checkNotNull(fopen(path, "wb"))
    try {
        data.usePinned {
            check(fwrite(it.addressOf(0), 1uL, data.size.toULong(), file) == data.size.toULong())
        }
    } finally {
        check(fclose(file) == 0)
    }
}
