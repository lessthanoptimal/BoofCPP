// Times the JMH benchmarks of libs/benchmark on an Android device with AndroidX Microbenchmark. It has only
// instrumented tests, see AndroidBenchmarks. Not published
plugins {
    alias(libs.plugins.android.library)
}

repositories {
    google()
    mavenLocal()
    mavenCentral()
    maven("https://central.sonatype.com/repository/maven-snapshots/")
}

android {
    namespace = "org.boofcpp.benchmark.android"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.benchmark.junit4.AndroidBenchmarkRunner"
        // No method trace of each benchmark, which takes time and isn't needed for timing
        testInstrumentationRunnerArguments["androidx.benchmark.profiling.mode"] = "None"
    }

    // AndroidX Microbenchmark refuses to time debuggable code
    testBuildType = "release"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    // The test image, which Images.testGray is decoded from
    sourceSets["androidTest"].resources.srcDir(rootProject.file("datasets"))
}

dependencies {
    // JUnit 5 comes with common's test fixtures, which the benchmarks only use to load images
    androidTestImplementation(project(":boofcpp-benchmark")) {
        exclude(group = "org.junit.jupiter")
        exclude(group = "org.junit.platform")
    }
    // The benchmarks' image types and JMH annotations, which it reads
    androidTestImplementation(libs.boofcv.ip)
    androidTestImplementation(libs.jmh.core)
    androidTestImplementation(project(":boofcpp-android"))
    // Only for ConvertBitmap, without its UI libraries
    androidTestImplementation(libs.boofcv.android) { isTransitive = false }
    androidTestImplementation(libs.androidx.benchmark.junit4)
}

// The saved results of the profile -Pprofile=<name>, which benchmarkReport reads. With -Presume the tests whose results
// are saved are skipped and the new results are added to them
val profile = providers.gradleProperty("profile").orNull?.let { rootProject.file("results/benchmark/$it") }
val resumeRun = providers.gradleProperty("resume").isPresent

// The local copy of the results on the device
val deviceResults = layout.buildDirectory.dir("androidBenchmark")
val saveResultsCommand = AndroidBenchmarkRun.command(":boofcpp-benchmark-android:androidBenchmarkResults",
    mapOf("profile" to (providers.gradleProperty("profile").orNull ?: "<name>")))
// This build's command with -Pdiscard
val discardRunCommand = AndroidBenchmarkRun.command(gradle.startParameter.taskNames.joinToString(" "),
    gradle.startParameter.projectProperties + ("discard" to ""))

val runTask = tasks.register<AndroidBenchmarkRunTask>("androidBenchmarkRun") {
    description = "Installs and runs the benchmarks, then copies their results into build/androidBenchmark"
    dependsOn("installReleaseAndroidTest")
    adb = androidComponents.sdkComponents.adb
    testClass = "org.boofcpp.benchmark.android.AndroidBenchmarks"
    data = deviceResults
    profile?.let { results = it }
    resume = resumeRun
    discard = providers.gradleProperty("discard").isPresent
    saveCommand = saveResultsCommand
    discardCommand = discardRunCommand
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val test = variant.androidTest ?: return@onVariants
        runTask.configure {
            applicationId = test.applicationId
            runner = test.instrumentationRunner
            arguments.putAll(test.instrumentationRunnerArguments)
            // -Pandroid.testInstrumentationRunnerArguments.<name>=<value>, as connectedAndroidTest takes them
            arguments.putAll(providers.gradlePropertiesPrefixedBy("android.testInstrumentationRunnerArguments.")
                .map { it.mapKeys { e -> e.key.removePrefix("android.testInstrumentationRunnerArguments.") } })
        }
    }
}

// Converts the results copied from the device into the saved results of the profile
tasks.register<AndroidBenchmarkResultsTask>("androidBenchmarkResults") {
    description = "Saves the results of androidBenchmarkRun in results/benchmark/<profile>"
    data = deviceResults
    resume = resumeRun
    profile?.let { results = it }
}
