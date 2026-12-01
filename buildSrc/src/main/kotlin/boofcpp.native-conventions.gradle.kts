// A Java module with a JNI library built by CMake: the native jar for this platform and the accuracy tool
plugins {
    id("boofcpp.java-conventions")
}

val nativeLibrary = extensions.create<NativeLibraryExtension>("nativeLibrary")

// The CMake build directory, relative to the repository root. Change it with -Pnative_build_location=<directory>
val nativeBuild: File = rootProject.file(providers.gradleProperty("native_build_location").getOrElse("build"))
// Native jars of every platform, which a release publishes instead of this platform's own, e.g.
// -Pnative_release=release/natives. build_release.py collects them there
val releaseNatives: File? = providers.gradleProperty("native_release").orNull?.let { rootProject.file(it) }
if (releaseNatives == null && !nativeBuild.exists())
    throw GradleException("Native build directory $nativeBuild does not exist!")

// Classifier of the native jar, e.g. linux-x86_64
val platform = platformName()

println("  Platform:        ${System.getProperty("os.name")} ${System.getProperty("os.version")} ${System.getProperty("os.arch")}")
println("  Classifier name: $platform")
println("  Native location: $nativeBuild")

// The JNI library and the common library it links, which every variant's native jar has
val nativeJar by tasks.registering(Jar::class) {
    archiveClassifier = platform
    from(nativeLibrary.directory.map { nativeBuild.resolve(it) })
    from(nativeBuild.resolve("boofcpp-common"))
    // Evaluated when the jar is built, after the module has set nativeLibrary
    include { it.name.startsWith("lib${nativeLibrary.name.get()}.") || it.name.startsWith("libBoofCPPCommon.") }
}

publishing.publications.named<MavenPublication>("mavenJava") {
    if (releaseNatives == null) {
        artifact(nativeJar)
    } else {
        // <module>-<version>-<platform>.jar, the names nativeJar gives them
        val prefix = "${project.name}-${project.version}-"
        val jars = releaseNatives.listFiles { f -> f.name.startsWith(prefix) && f.name.endsWith(".jar") }.orEmpty()
        if (jars.isEmpty())
            throw GradleException("No native jars of ${project.name} ${project.version} in $releaseNatives")
        jars.sortedBy { it.name }.forEach { jar ->
            artifact(jar) { classifier = jar.name.removePrefix(prefix).removeSuffix(".jar") }
        }
    }
}

// Copies this platform's native jar into release/natives, where a release collects every platform's
tasks.register<Copy>("collectNativeJar") {
    description = "Copies this platform's native jar into release/natives for a release"
    from(nativeJar)
    into(rootProject.layout.projectDirectory.dir("release/natives"))
}

// Loads the JNI library from the native jar, the way users get it. It runs in an empty directory, so the native build
// directory isn't found. CI also renames the native build directory, so the JNI library must find the common library
// that NativeLoader loaded from the jar, not the one in the native build directory
tasks.register<JavaExec>("nativeJarCheck") {
    description = "Loads the JNI library from the native jar alone"
    classpath = files(nativeJar) + sourceSets.main.get().runtimeClasspath
    mainClass = "org.boofcpp.NativeLoader"
    workingDir = temporaryDir
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    argumentProviders.add(CommandLineArgumentProvider { listOf(nativeLibrary.name.get(), nativeLibrary.directory.get()) })
}

// Measures how far the native results are from BoofCV's Java code. See CodeStandards.md, Accuracy
val accuracy by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
}

dependencies {
    "accuracyImplementation"(testFixtures(project(":boofcpp-common")))
}

// Runs the module's accuracy tool, the main class set by the module, and saves its record in results/accuracy
tasks.register<JavaExec>("accuracyRun") {
    description = "Measures the accuracy of the native code against BoofCV's Java code"
    classpath = accuracy.runtimeClasspath
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
