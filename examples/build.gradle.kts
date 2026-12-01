plugins {
    java
}

repositories {
    // BoofCPP isn't on Maven Central yet. ./gradlew publishToMavenLocal in BoofCPP puts it here
    mavenLocal()
    mavenCentral()
    // BoofCV SNAPSHOT versions
    maven("https://central.sonatype.com/repository/maven-snapshots/")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

// The native jar's classifier, e.g. linux-x86_64 or macosx-arm64
val platform: String = run {
    val os = System.getProperty("os.name").lowercase()
    val name = when {
        os.contains("linux") -> "linux"
        os.contains("mac") -> "macosx"
        os.contains("windows") -> "windows"
        else -> os
    }
    val arch = when (val a = System.getProperty("os.arch").lowercase()) {
        "amd64", "x86_64" -> "x86_64"
        "aarch64", "arm64" -> "arm64"
        else -> a
    }
    "$name-$arch"
}

val boofcppVersion: String by project
val boofcvVersion: String by project

dependencies {
    // The Java code of each library, and its native libraries for this platform
    implementation("org.boofcpp:boofcpp-strict:$boofcppVersion")
    implementation("org.boofcpp:boofcpp-strict:$boofcppVersion:$platform")
    implementation("org.boofcpp:boofcpp-fast:$boofcppVersion")
    implementation("org.boofcpp:boofcpp-fast:$boofcppVersion:$platform")
    implementation("org.boofcv:boofcv-ip:$boofcvVersion")
}

fun example( task: String, main: String, text: String ) = tasks.register<JavaExec>(task) {
    description = text
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = main
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // Outside the BoofCPP repository, so the native libraries come from the jars and not BoofCPP's build directory
    workingDir = temporaryDir
}

example("runLoadNative", "org.boofcpp.examples.ExampleLoadNative",
    "Times a threshold and a Gaussian blur with BoofCV's Java code, then with BoofCPP's native code")
example("runProfile", "org.boofcpp.examples.ExampleHookProfile",
    "Uses each hook only where a profile shows it is faster. --args=\"<path to .hooks.csv>\"")
