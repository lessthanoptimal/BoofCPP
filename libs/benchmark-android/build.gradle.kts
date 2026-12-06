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

// Converts the results of connectedReleaseAndroidTest into the saved results of a profile, -Pprofile=<name>, which
// benchmarkReport reads
tasks.register<AndroidBenchmarkResultsTask>("androidBenchmarkResults") {
    description = "Saves the results of connectedReleaseAndroidTest in results/benchmark/<profile>"
    data = layout.buildDirectory.dir("outputs/connected_android_test_additional_output")
    providers.gradleProperty("profile").orNull?.let { results = rootProject.file("results/benchmark/$it") }
}
