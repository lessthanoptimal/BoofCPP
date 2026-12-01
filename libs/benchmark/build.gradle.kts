// JMH benchmarks of every variant and BoofCV's Java code, through BoofCV's API. Not published
plugins {
    java
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
        vendor = JvmVendorSpec.AZUL
    }
}

repositories {
    mavenLocal()
    mavenCentral()
    maven("https://central.sonatype.com/repository/maven-snapshots/")
}

dependencies {
    // Fast also brings strict
    implementation(project(":boofcpp-fast"))
    implementation(testFixtures(project(":boofcpp-common")))
    implementation(libs.jmh.core)
    annotationProcessor(libs.jmh.generator.annprocess)
    annotationProcessor(libs.jabel)
    testAnnotationProcessor(libs.jabel)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// Java 25 syntax and Java 11 byte code, like BoofCV. Jabel lets javac accept the newer syntax
tasks.withType<JavaCompile>().configureEach {
    sourceCompatibility = "25"
    options.release = 11
}

// Jabel's Byte Buddy must read Java 25 classes
configurations.configureEach {
    resolutionStrategy {
        force(libs.bytebuddy)
        force(libs.bytebuddy.agent)
    }
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

// Name of the saved results, -Pprofile=<name>, e.g. the machine's name. Defaults to the platform, e.g. linux-x86_64
val profile: String = providers.gradleProperty("profile").getOrElse(platformName())

// Runs the benchmarks with BenchmarkRunner, which picks the implementations of each op. -Phelp lists the options
tasks.register<JavaExec>("benchmarkRun") {
    description = "Runs the JMH benchmarks of every implementation"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "org.boofcpp.benchmark.BenchmarkRunner"
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // NativeLoader finds the native build directory from the repository root
    workingDir = rootDir

    val runnerArgs = mutableListOf("--out", layout.buildDirectory.dir("reports/benchmark").get().asFile.path)
    providers.gradleProperty("include").orNull?.let { runnerArgs += listOf("--include", it) }
    providers.gradleProperty("impl").orNull?.let { runnerArgs += listOf("--impl", it) }
    providers.gradleProperty("threads").orNull?.let { runnerArgs += listOf("--threads", it) }
    providers.gradleProperty("progress").orNull?.let { runnerArgs += listOf("--progress", it) }
    if (providers.gradleProperty("help").isPresent)
        runnerArgs += listOf("--help", "true")
    if (providers.gradleProperty("quick").isPresent)
        runnerArgs += listOf("--quick", "true")
    if (providers.gradleProperty("resume").isPresent)
        runnerArgs += listOf("--resume", "true")
    providers.gradleProperty("requireSameCommit").orNull?.let { runnerArgs += listOf("--requireSameCommit", it) }
    if (providers.gradleProperty("save").isPresent)
        runnerArgs += listOf("--save", rootProject.file("results/benchmark/$profile").path)
    args(runnerArgs)
}

// Writes the reports and hook times of a profile's saved results. -Phelp lists the options
tasks.register<BenchmarkReportTask>("benchmarkReport") {
    description = "Writes the markdown and HTML reports of a profile's saved benchmark results"
    help = providers.gradleProperty("help").isPresent
    if (!help.get()) {
        val dir = rootProject.file(providers.gradleProperty("results").getOrElse("results/benchmark/$profile"))
        results = dir
        report = dir.resolveSibling("${dir.name}.md")
        html = dir.resolveSibling("${dir.name}.html")
        hookTimes = dir.resolveSibling("${dir.name}.hooks.csv")
    }
}
