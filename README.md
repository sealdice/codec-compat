# codec-compat

为 Kotlin Multiplatform 提供统一的图片、音频与视频接口。Android Native ARM64 可以读取六种图片的尺寸并计算 PCM 时长。其他目标的媒体处理通过 `org.ntqqrev:acidify-codec:0.1.0` 提供。

本版本使用 Kotlin 2.4.10。发布的目标为 `androidNativeArm64`、`jvm`、`linuxX64`、`linuxArm64`、`macosArm64` 和 `mingwX64`。

## 接入

将下列仓库合并到 `settings.gradle.kts`。这里使用 [Maven 分支的固定提交](https://github.com/sealdice/codec-compat/tree/4598e27579b532606086001cf1e039e630ae5177)，只让这个仓库解析本库及其平台变体。使用公开地址无需 GitHub 令牌。

```kotlin
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        exclusiveContent {
            forRepository { maven("https://raw.githubusercontent.com/sealdice/codec-compat/4598e27579b532606086001cf1e039e630ae5177/") }
            filter { includeModuleByRegex("io[.]github[.]sealdice", "codec-compat(-.*)?") }
        }
    }
}
```

在使用该 API 的 KMP 模块的 `build.gradle.kts` 中声明依赖。Gradle 根据项目已经配置的目标选择变体。

```kotlin
kotlin {
    sourceSets.commonMain.dependencies {
        implementation("io.github.sealdice:codec-compat:0.1.0")
    }
}
```

API 位于 `io.github.sealdice.codec`。下例读取图片尺寸并按默认的 16 位、单声道、24 kHz 参数计算 PCM 时长。

```kotlin
import io.github.sealdice.codec.*
import kotlin.time.Duration.Companion.seconds

fun inspect(image: ByteArray) {
    val info = getImageInfo(image)
    println("${info.format} ${info.width} × ${info.height}")
    check(calculatePcmDuration(ByteArray(48_000)) == 1.seconds)
}
```

## 平台差异

| API | Android Native ARM64 | JVM、Linux、macOS、Windows |
| --- | --- | --- |
| `getImageInfo` | 读取 GIF、PNG、JPEG、BMP、WebP 和 TIFF 文件头 | 调用 acidify-codec |
| `calculatePcmDuration` | 按字节数、位深、声道数和采样率计算 | 使用同一个公式 |
| `audioToPcm`、`silkEncode` | 返回空字节数组 | 调用 acidify-codec |
| `getVideoInfo` | 宽、高、时长均为零 | 调用 acidify-codec |
| `getVideoFirstFrameJpg` | 返回空字节数组 | 调用 acidify-codec |

**Android 上的音视频占位返回值表示功能暂不可用。** 使用方应检查返回值，必要时自行接入外部媒体工具。本库不启动 FFmpeg。

读取图片只检查文件头，不能据此判断完整图片能否解码。Android 无法识别文件头时会抛出 `IllegalArgumentException`。PCM 任意参数小于等于零时返回 `Duration.ZERO`。

## 构建与测试

从仓库根目录执行。已验证 Linux x86-64、JDK 25 和仓库内的 Gradle Wrapper。第一次构建会下载 Kotlin/Native 工具链和依赖。

```bash
./gradlew jvmTest publishAllPublicationsToStagingRepository
./gradlew :smoke:linkDebugExecutableAndroidNativeArm64 -PsmokeRepo="$PWD/build/repository"
```

默认发布到 `build/repository`，可以用 `-PstagingDir=/absolute/path` 更改目录。`smokeRepo` 接受 Maven 根目录或 HTTPS 地址。指定该参数时，测试程序只通过 Maven 坐标引用库。省略该参数时，测试程序直接依赖本仓库源码。

将生成的 `smoke.kexe` 复制到可执行的 Android ARM64 目录直接运行，或在 Linux 上通过包装脚本运行。

```bash
/path/to/android-runner "$PWD/smoke/build/bin/androidNativeArm64/debugExecutable/smoke.kexe"
```

通过时输出 `Image headers ... OK`。测试包含六种图片头、两种 TIFF 字节序、异常输入、单声道与双声道 PCM，以及当前的音视频占位返回值。

包装脚本的第一个参数为程序绝对路径，后续参数原样传递。使用 QEMU 用户模式时需要 Android ARM64 的 Bionic 运行环境。普通 Linux ARM64 的动态链接器不能运行这个程序。

## 维护与许可

发布与升级步骤见 [RELEASING.md](RELEASING.md)。代码源于 [sealdice/acidify](https://github.com/sealdice/acidify/tree/074d8d8491ff8276883165b336749004911eae4e)，沿用 [GPLv3](LICENSE)。
