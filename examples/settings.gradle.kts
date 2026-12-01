// A project that uses BoofCPP the way an application would, from Maven artifacts. Its own build, not part of BoofCPP's
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "boofcpp-examples"

// BoofCPP's version catalog, which has the versions of BoofCPP and BoofCV
dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}
