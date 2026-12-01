// Modules are configured by the convention plugins in buildSrc, and dependency versions are in
// gradle/libs.versions.toml. The group and version are in gradle.properties
plugins {
    alias(libs.plugins.nexus.publish)
}

// Closes and releases Maven Central's staging repository after publishToSonatype. Only configured when the
// ossrhUsername and ossrhPassword Gradle properties are set, e.g. in ~/.gradle/gradle.properties
if (project.hasProperty("ossrhUsername")) {
    nexusPublishing {
        repositories {
            sonatype {
                nexusUrl.set(uri("https://ossrh-staging-api.central.sonatype.com/service/local/"))
                snapshotRepositoryUrl.set(uri("https://central.sonatype.com/repository/maven-snapshots/"))
                username.set(project.property("ossrhUsername") as String)
                password.set(project.property("ossrhPassword") as String)
            }
        }
    }
}

tasks.wrapper {
    distributionType = Wrapper.DistributionType.BIN
    gradleVersion = "9.2.0"
}
