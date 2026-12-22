import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    kotlin("multiplatform") version "2.4.10"
    `maven-publish`
}

group = "io.github.sealdice"
version = "0.1.0"

@OptIn(ExperimentalKotlinGradlePluginApi::class)
kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xklib-relative-path-base=$projectDir")
    }
    androidNativeArm64()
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
