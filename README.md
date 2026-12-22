# codec-compat

为 Kotlin Multiplatform 提供图片、音频和视频接口。版本 `0.1.1` 在 Android Native ARM64 上加入音频解码、重采样和腾讯 SILK V3 编码。可以直接在独立的 Kotlin/Native 可执行程序里处理语音，无需 JVM、外部 FFmpeg 程序或随包分发的音频动态库。

使用 Kotlin 2.4.10 构建。发布目标包括 `androidNativeArm64`、`jvm`、`linuxX64`、`linuxArm64`、`macosArm64` 和 `mingwX64`。

## 接入

将以下仓库配置合并到消费方的 `settings.gradle.kts`。链接固定到 [0.1.1 的产物提交](https://github.com/sealdice/codec-compat/tree/6cc5cede91593b122ac98414f5f2ed61ae2a42c7)，仅匹配本库和平台变体。若原有配置把整个 `io.github.sealdice` 组独占分配给其他仓库，请相应缩小原过滤器的范围。

```kotlin
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        exclusiveContent {
            forRepository { maven("https://raw.githubusercontent.com/sealdice/codec-compat/6cc5cede91593b122ac98414f5f2ed61ae2a42c7/") }
            filter { includeModuleByRegex("io[.]github[.]sealdice", "codec-compat(-.*)?") }
        }
    }
}
```

在 KMP 模块的 `build.gradle.kts` 中声明依赖。Gradle 会为 Android Native 自动解析主 KLIB 和包含音频实现的 CInterop KLIB。镜像仓库需要完整保留 `.module` 文件及两份 KLIB。

```kotlin
kotlin {
    sourceSets.commonMain.dependencies {
        implementation("io.github.sealdice:codec-compat:0.1.1")
    }
}
```

## 处理语音

```kotlin
import io.github.sealdice.codec.*
import kotlin.time.Duration

fun toVoice(audio: ByteArray): Pair<ByteArray, Duration> {
    val pcm = audioToPcm(audio)
    return silkEncode(pcm) to calculatePcmDuration(pcm)
}
```

- `audioToPcm` 从内存识别容器，选择音轨并输出 24 kHz、单声道、有符号 16 位小端 PCM，字节流不含 WAV 文件头。Android 已测试 WAV、AIFF、MP3、AAC、M4A（AAC / ALAC）、FLAC、Ogg（Vorbis / Opus）和 WebM Opus。完整编译选项见 [build.sh](src/androidNativeArm64Main/c/build.sh)。
- 已经是该规格的裸 PCM 可直接调用 `silkEncode`。已是腾讯 SILK 的输入应直接交给发送端。这个接口不提供 SILK 解码。
- `silkEncode` 输出 `0x02` 加 ASCII `#!SILK_V3`，随后是小端双字节长度和对应的编码包。目标码率为 24 kbps，每包 480 个采样点，对应 20 毫秒。最后一帧不足 960 字节时补静音，不附加结束标记。用原 PCM 计算时长可以排除末帧补齐的时间。
- Android 上遇到空输入、无法识别或解码的音频、缺少音轨，或传入的 PCM 字节数为奇数时，函数抛出 `IllegalArgumentException`。不支持的文件不能直接当作 PCM 使用。两个函数都是同步操作，输入和输出都保存在内存中，长音频建议安排在后台线程处理。

## 平台差异

| API | Android Native ARM64 | JVM、Linux、macOS、Windows |
| --- | --- | --- |
| `getImageInfo` | 读取 GIF、PNG、JPEG、BMP、WebP 与 TIFF 文件头 | 调用 acidify-codec |
| `calculatePcmDuration` | 按字节数、位深、声道数和采样率计算 | 使用同一公式 |
| `audioToPcm` | 用精简的 FFmpeg 解码、混音和重采样 | 调用 acidify-codec |
| `silkEncode` | 使用定点 SILK SDK | 调用 acidify-codec |
| `getVideoInfo` | 宽、高、时长均为零 | 调用 acidify-codec |
| `getVideoFirstFrameJpg` | 返回空字节数组 | 调用 acidify-codec |

Android 视频仍沿用占位行为。其余平台继续使用 `org.ntqqrev:acidify-codec:0.1.0`。图片头检查不能保证完整文件可解码。PCM 位深、声道数或采样率小于等于零时，时长返回 `Duration.ZERO`。

## 构建与测试

使用 JDK 25 和 Gradle Wrapper。已在 Linux x86-64 验证。仅从源码编译 Android 目标时需要 Bash、GNU Make、主机 C 编译器、tar、xz、gzip 和 Android 交叉工具链。构建会下载 SHA-256 固定的 FFmpeg 7.1.6 和 SILK SDK 源码，使用 Kotlin/Native 工具链中的 `aarch64-linux-android21-clang` 及 `llvm-ar`。可设置 `KONAN_DATA_DIR` 或传入 `-PandroidNativeToolchainBin=/path/to/bin`。默认用 4 个任务编译 FFmpeg，可用 `-PaudioJobs=2` 调整。

```bash
./gradlew jvmTest publishAllPublicationsToStagingRepository
./gradlew :smoke:linkReleaseExecutableAndroidNativeArm64 -PsmokeRepo="$PWD/build/repository"
```

`-PstagingDir` 指定 Maven 发布目录。测试项目指定 `-PsmokeRepo` 时只从该 Maven 目录或 HTTPS 地址解析本库，省略时直接引用当前源码。

将生成的 `smoke.kexe` 复制到可执行的 Android ARM64 目录直接运行，或通过 QEMU 和 Android Bionic 用户空间运行。无参数时检查 WAV、PCM、SILK 分帧、末帧填充、错误输入、六种图片头和视频占位行为。

```bash
bin="$PWD/smoke/build/bin/androidNativeArm64/releaseExecutable/smoke.kexe"
/path/to/android-runner "$bin"
python3 smoke/test_audio.py "$bin" --runner /path/to/android-runner
```

包装脚本应接收程序绝对路径和后续参数，与测试机共享临时文件目录。Python 集成测试使用主机的 FFmpeg 生成输入并逐样本比较 PCM，需要启用 libmp3lame、libvorbis 和 libopus 编码器。Linux x64 上还可增加 `--desktop-jar /path/to/acidify-codec-jvm-0.1.0.jar`，对照桌面端编码结果并回读每个 SILK 文件。桌面参考库来自 [Maven Central](https://repo.maven.apache.org/maven2/org/ntqqrev/acidify-codec-jvm/0.1.0/acidify-codec-jvm-0.1.0.jar)。

## 维护与许可

代码源于 [sealdice/acidify](https://github.com/sealdice/acidify/tree/074d8d8491ff8276883165b336749004911eae4e)，采用 [GPLv3](LICENSE)。音频格式和参数与 [LagrangeCodec](https://github.com/LagrangeDev/LagrangeCodec) 对齐。Android 版链接 FFmpeg 与 SILK SDK，详见 [第三方许可与源码](licenses/README.md)。发布流程见 [RELEASING.md](RELEASING.md)。
