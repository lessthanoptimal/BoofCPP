// Modules are configured by the convention plugins in buildSrc. The version and the dependency versions are in
// gradle/libs.versions.toml, and the group is in gradle.properties
plugins {
    alias(libs.plugins.nexus.publish)
}

// BoofCPP's version is BoofCV's while BoofCV is a SNAPSHOT, otherwise BoofCV's followed by -<n>, e.g. 1.30.0-1, or by
// -<n>-SNAPSHOT before -<n> is released
val boofcvVersion: String = libs.versions.boofcv.get()
val boofcppVersion: String = libs.versions.boofcpp.get()
val versionMatches = if (boofcvVersion.endsWith("-SNAPSHOT")) boofcppVersion == boofcvVersion
    else Regex(Regex.escape(boofcvVersion) + "-[1-9][0-9]*(-SNAPSHOT)?").matches(boofcppVersion)
if (!versionMatches)
    throw GradleException("boofcpp = \"$boofcppVersion\" in gradle/libs.versions.toml doesn't match boofcv = " +
            "\"$boofcvVersion\". It must be " + if (boofcvVersion.endsWith("-SNAPSHOT")) boofcvVersion
            else "$boofcvVersion-1, -2, ..., or $boofcvVersion-1-SNAPSHOT, ...")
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

// Fails if a native library wasn't built from git HEAD, the commit of the Java code: this platform's in the native
// build directory, or with -Pnative_release=<directory>, every platform's in the native jars there. Everything that's
// published depends on it, so nothing is uploaded when it fails. build_release.py runs it before uploading native jars
val checkNativeCommit by tasks.registering {
    description = "Fails if a native library wasn't built from git HEAD"
    val nativeBuild = file(providers.gradleProperty("native_build_location").getOrElse("build"))
    val releaseNatives = providers.gradleProperty("native_release").orNull?.let { file(it) }
    val sha = providers.exec { commandLine("git", "rev-parse", "HEAD") }.standardOutput.asText.map { it.trim() }
    doLast {
        val modules = subprojects.mapNotNull { p ->
            p.extensions.findByType(NativeLibraryExtension::class.java)?.let {
                NativeModule(p.name, p.version.toString(), it.name.get(), it.directory.get())
            }
        }
        checkNativeCommit(sha.get(), modules, nativeBuild, releaseNatives)
    }
}
subprojects { tasks.withType<AbstractPublishToMaven>().configureEach { dependsOn(checkNativeCommit) } }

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