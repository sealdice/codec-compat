import io.github.sealdice.codec.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// Minimal headers with width 257 and height 24, including both TIFF byte orders.
fun main() {
    fun verify(format: ImageFormat, data: String) {
        check(getImageInfo(data.hexToByteArray()) == ImageInfo(format, 257, 24)) { "Failed to read $format" }
    }
    verify(ImageFormat.GIF, "47494638396101011800000000")
    verify(ImageFormat.PNG, "89504e470d0a1a0a0000000d494844520000010100000018")
    verify(ImageFormat.BMP, "424d0000000000000000000000002800000001010000e8ffffff")
    verify(ImageFormat.JPEG, "ffd8ffc0000b080018010101011100ffd9")
    verify(ImageFormat.WEBP, "524946461600000057454250565038580a00000000000000000100170000")
    verify(ImageFormat.TIFF, "49492a0008000000020000010400010000000101000001010300010000001800000000000000")
    verify(ImageFormat.TIFF, "4d4d002a00000008000201000004000000010000010101010003000000010018000000000000")
    for (data in listOf("52494646160000005745425041424344f8ffffff", "49492a000800000001000001040002000000ffffff7f")) {
        check(runCatching { getImageInfo(data.hexToByteArray()) }.exceptionOrNull() is IllegalArgumentException)
    }
    check(calculatePcmDuration(ByteArray(48000)) == 1.seconds)
    check(calculatePcmDuration(ByteArray(192000), channelCount = 2, sampleRate = 48000) == 1.seconds)
    check(calculatePcmDuration(ByteArray(100), sampleRate = 0) == Duration.ZERO)
    // These operations are placeholders on Android Native in 0.1.0.
    val sample = byteArrayOf(1, 2, 3)
    check(audioToPcm(sample).isEmpty())
    check(silkEncode(sample).isEmpty())
    check(getVideoInfo(sample) == VideoInfo(0, 0, Duration.ZERO))
    check(getVideoFirstFrameJpg(sample).isEmpty())
    println("Image headers (6 formats), invalid inputs, PCM duration and Android media fallbacks OK")
}
