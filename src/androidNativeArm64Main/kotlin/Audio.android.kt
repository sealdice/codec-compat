@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.sealdice.codec

import io.github.sealdice.codec.internal.audio.*
import kotlinx.cinterop.*

actual fun audioToPcm(input: ByteArray): ByteArray =
    process(input, "Audio decode") { data, size, out -> sd_audio_decode(data, size, out) }

actual fun silkEncode(input: ByteArray): ByteArray {
    require(input.size % 2 == 0) { "SILK requires complete 16-bit PCM samples" }
    return process(input, "SILK encode") { data, size, out -> sd_audio_silk(data, size, out) }
}

private inline fun process(
    input: ByteArray,
    operation: String,
    convert: (CPointer<ByteVar>, Int, CPointer<SD_Audio>) -> Int,
): ByteArray = memScoped {
    require(input.isNotEmpty()) { "$operation requires non-empty input" }
    val output = alloc<SD_Audio>()
    val code = input.usePinned { convert(it.addressOf(0), input.size, output.ptr) }
    require(code == 0) {
        val reason = allocArray<ByteVar>(128)
        sd_audio_error(code, reason, 128)
        "$operation failed: ${reason.toKString()} ($code)"
    }
    try {
        checkNotNull(output.data).readBytes(output.size)
    } finally {
        sd_audio_free(output.ptr)
    }
}
