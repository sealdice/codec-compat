package io.github.sealdice.codec

actual fun getImageInfo(input: ByteArray): ImageInfo =
    org.ntqqrev.acidify.codec.getImageInfo(input).let {
        ImageInfo(ImageFormat.valueOf(it.format.name), it.width, it.height)
    }

actual fun audioToPcm(input: ByteArray): ByteArray = org.ntqqrev.acidify.codec.audioToPcm(input)
actual fun silkEncode(input: ByteArray): ByteArray = org.ntqqrev.acidify.codec.silkEncode(input)
actual fun getVideoInfo(input: ByteArray): VideoInfo =
    org.ntqqrev.acidify.codec.getVideoInfo(input).let { VideoInfo(it.width, it.height, it.duration) }

actual fun getVideoFirstFrameJpg(input: ByteArray): ByteArray =
    org.ntqqrev.acidify.codec.getVideoFirstFrameJpg(input)
