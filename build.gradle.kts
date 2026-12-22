import java.net.URI
import java.security.DigestInputStream
import java.security.MessageDigest
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    kotlin("multiplatform") version "2.4.10"
    `maven-publish`
}

group = "io.github.sealdice"
version = "0.1.1"

val ffmpegVersion = "7.1.6"
val silkRevision = "507be6bca8ce1fb977a061481f1d79e8c610e309"

// Fetch only when building the Android target. Consuming the published KLIB needs no downloads here.
abstract class AudioSource : DefaultTask() {
    @get:Input abstract val url: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:OutputFile abstract val archive: RegularFileProperty

    @TaskAction fun fetch() {
        val file = temporaryDir.resolve("download")
        val digest = MessageDigest.getInstance("SHA-256")
        URI(url.get()).toURL().openConnection().apply {
            connectTimeout = 30_000
            readTimeout = 120_000
        }.getInputStream().use { input ->
            file.outputStream().use { DigestInputStream(input, digest).copyTo(it) }
        }
        check(digest.digest().joinToString("") { "%02x".format(it) } == sha256.get()) {
            "Audio source checksum mismatch: ${url.get()}"
        }
        file.copyTo(archive.get().asFile, overwrite = true)
    }
}

val downloadFfmpeg = tasks.register<AudioSource>("downloadFfmpeg") {
    url.set("https://ffmpeg.org/releases/ffmpeg-$ffmpegVersion.tar.xz")
    sha256.set("d1406dea139dba8b99409d78222272fe25fe30cc5dad7e11c70874f45e4ed17f")
    archive.set(layout.buildDirectory.file("downloads/ffmpeg-$ffmpegVersion.tar.xz"))
}
val downloadSilk = tasks.register<AudioSource>("downloadSilk") {
    url.set("https://codeload.github.com/kn007/silk-v3-decoder/tar.gz/$silkRevision")
    sha256.set("d9ee6a2c5ee411f29f3ef31b4a43c238d8aaf942640792012db1ee348b147a38")
    archive.set(layout.buildDirectory.file("downloads/silk-$silkRevision.tar.gz"))
}

val audioSource = layout.projectDirectory.dir("src/androidNativeArm64Main/c")
val audioLibs = layout.buildDirectory.dir("audio")
val konanHome = providers.environmentVariable("KONAN_DATA_DIR")
    .orElse(providers.systemProperty("user.home").map { "$it/.konan" })
val host = if (System.getProperty("os.name").startsWith("Mac")) "osx" else "linux"
val ndkBin = providers.gradleProperty("androidNativeToolchainBin")
    .orElse("${konanHome.get()}/dependencies/target-toolchain-2-$host-android_ndk/bin").get()

val buildAudio = tasks.register<Exec>("buildAudio") {
    dependsOn(tasks.matching { it.name == "downloadKotlinNativeDistribution" })
    val ffmpeg = downloadFfmpeg.flatMap { it.archive }
    val silk = downloadSilk.flatMap { it.archive }
    inputs.files(ffmpeg, silk)
    inputs.dir(audioSource)
    inputs.files(file("$ndkBin/aarch64-linux-android21-clang"), file("$ndkBin/llvm-ar"))
    outputs.file(audioLibs.map { it.file("libsealdice_audio.a") })
    commandLine("bash", audioSource.file("build.sh").asFile, file(ndkBin),
        audioLibs.get().asFile, providers.gradleProperty("audioJobs").orElse("4").get(),
        ffmpeg.get().asFile, silk.get().asFile, "silk-v3-decoder-$silkRevision")
}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xklib-relative-path-base=$projectDir")
    }
    androidNativeArm64 {
        compilations.getByName("main").cinterops.create("audio") {
            includeDirs(audioSource.asFile)
            extraOpts("-libraryPath", audioLibs.get().asFile.absolutePath)
            tasks.named(interopProcessingTaskName) {
                dependsOn(buildAudio)
                inputs.dir(audioLibs)
            }
        }
    }
    jvm()
    linuxX64()
    linuxArm64()
    macosArm64()
    mingwX64()

    sourceSets.commonTest.dependencies { implementation(kotlin("test")) }
    applyDefaultHierarchyTemplate {
        common {
            group("nonAndroid") {
                withJvm()
                withLinux()
                withMacos()
                withMingw()
            }
        }
    }
    sourceSets.named("nonAndroidMain") {
        dependencies { implementation("org.ntqqrev:acidify-codec:0.1.0") }
    }
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("codec-compat")
            licenses {
                license {
                    name.set("GNU General Public License v3.0")
                    url.set("https://www.gnu.org/licenses/gpl-3.0.html")
                }
            }
        }
    }
    repositories.maven {
        name = "staging"
        url = uri(providers.gradleProperty("stagingDir").orElse("build/repository").get())
        if (url.scheme == "https" && providers.gradleProperty("stagingUsername").isPresent) {
            credentials(PasswordCredentials::class)
        }
    }
}

// Supply the native code, build recipe and matching third-party sources with the Android sources.
tasks.named<org.gradle.jvm.tasks.Jar>("androidNativeArm64SourcesJar") {
    from(audioSource) { into("androidNativeArm64Main/c") }
    from("src/nativeInterop") { into("nativeInterop") }
    from("licenses") { into("licenses") }
    from("LICENSE", "build.gradle.kts")
    from(downloadFfmpeg.flatMap { it.archive }) { into("third-party") }
    dependsOn(downloadSilk)
    from(tarTree(resources.gzip(downloadSilk.flatMap { it.archive }))) {
        include("*/silk/interface/**", "*/silk/src/**", "*/LICENSE")
        into("third-party")
    }
}
