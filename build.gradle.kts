// Modules are configured by the convention plugins in buildSrc. The version and the dependency versions are in
// gradle/libs.versions.toml, and the group is in gradle.properties
plugins {
    alias(libs.plugins.nexus.publish)
}

// BoofCPP's version is BoofCV's while BoofCV is a SNAPSHOT, otherwise BoofCV's followed by -<n>, e.g. 1.30.0-1
val boofcvVersion: String = libs.versions.boofcv.get()
val boofcppVersion: String = libs.versions.boofcpp.get()
val versionMatches = if (boofcvVersion.endsWith("-SNAPSHOT")) boofcppVersion == boofcvVersion
    else Regex(Regex.escape(boofcvVersion) + "-[1-9][0-9]*").matches(boofcppVersion)
if (!versionMatches)
    throw GradleException("boofcpp = \"$boofcppVersion\" in gradle/libs.versions.toml doesn't match boofcv = " +
            "\"$boofcvVersion\". It must be ${if (boofcvVersion.endsWith("-SNAPSHOT")) boofcvVersion else "$boofcvVersion-1, -2, ..."}")
allprojects { version = boofcppVersion }

// readme.md's dependency examples set the version with this line
val readmeVersion = Regex("""val boofcppVersion = "[^"]*"""")

tasks.register("updateReadmeVersion") {
    description = "Sets the version in readme.md's dependency examples to BoofCPP's version"
    doLast {
        val readme = file("readme.md")
        readme.writeText(readme.readText().replace(readmeVersion, "val boofcppVersion = \"$boofcppVersion\""))
    }
}

tasks.register("checkReadmeVersion") {
    description = "Fails if readme.md's dependency examples don't use BoofCPP's version"
    doLast {
        val found = readmeVersion.findAll(file("readme.md").readText()).map { it.value }.toList()
        if (found.isEmpty() || found.any { it != "val boofcppVersion = \"$boofcppVersion\"" })
            throw GradleException("readme.md's version isn't $boofcppVersion. Run ./gradlew updateReadmeVersion")
    }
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
