package io.github.sealdice.codec

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

enum class ImageFormat { PNG, JPEG, GIF, BMP, WEBP, TIFF }

data class ImageInfo(val format: ImageFormat, val width: Int, val height: Int)
data class VideoInfo(val width: Int, val height: Int, val duration: Duration)

expect fun getImageInfo(input: ByteArray): ImageInfo
expect fun audioToPcm(input: ByteArray): ByteArray
expect fun silkEncode(input: ByteArray): ByteArray
expect fun getVideoInfo(input: ByteArray): VideoInfo
expect fun getVideoFirstFrameJpg(input: ByteArray): ByteArray

fun calculatePcmDuration(
    input: ByteArray,
    bitDepth: Int = 16,
    channelCount: Int = 1,
    sampleRate: Int = 24000,
): Duration {
    if (bitDepth <= 0 || channelCount <= 0 || sampleRate <= 0) return Duration.ZERO
    return (input.size / (bitDepth / 8.0 * channelCount * sampleRate)).seconds
}
