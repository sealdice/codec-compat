rootProject.name = "codec-compat"

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        providers.gradleProperty("smokeRepo").orNull?.let { repo ->
            exclusiveContent {
                forRepository { maven(repo) }
                filter { includeModuleByRegex("io[.]github[.]sealdice", "codec-compat(-.*)?") }
            }
        }
    }
}

include("smoke")
