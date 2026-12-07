# Android

BoofCPP's Android tooling: the AAR with the native libraries, and the unit tests and benchmarks on a device. How to
add BoofCPP to an app is in the [readme](readme.md#adding-boofcpp-to-your-project).

The Android modules are only included when an Android SDK is found (`ANDROID_HOME`, `ANDROID_SDK_ROOT` or `sdk.dir`
in `local.properties`). Without it everything else still builds.

# Building

`boofcpp-android` packages the native libraries of every variant for arm64-v8a, armeabi-v7a, x86 and x86_64. It
requires NDK 27.0.12077973 and CMake 3.22.1 from the SDK manager:

```bash
sdkmanager "ndk;27.0.12077973" "cmake;3.22.1"
./gradlew :boofcpp-android:publishToMavenLocal
```

# Unit Tests

`libs/test-android` runs the JUnit 5 tests of common, strict and fast on a device with the
[android-junit](https://github.com/mannodermaus/android-junit5) plugin, so the results are checked against BoofCV's
Java code as Android runs it. It builds the native libraries itself, as `boofcpp-android` does, with the test-only
`JNIBoofCPPCommonTest`. The device needs Android 8 (API 26) or newer.

```bash
./gradlew :boofcpp-test-android:connectedReleaseAndroidTest
```

Tests of the source files, e.g. `TestEnforceCodeStandards`, don't run on the device.

# Benchmarks

`libs/benchmark-android` times the JMH benchmarks of `libs/benchmark` listed in its `AndroidBenchmarks` with AndroidX
Microbenchmark. Like `benchmarkRun`, each op runs once with BoofCV's Java code and once for each library that has a
native hook for it, with 1 thread, half the cores and every core. Connect one device with USB debugging, unlocked and
charging, with its screen saver off, which otherwise hides AndroidX's activity and fails each test after 45 seconds.
Then:

```bash
./gradlew :boofcpp-benchmark-android:androidBenchmarkRun # installs and runs the benchmarks, copies their results
./gradlew :boofcpp-benchmark-android:androidBenchmarkResults -Pprofile=my-phone # saves results/benchmark/my-phone
./gradlew :boofcpp-benchmark:benchmarkReport -Pprofile=my-phone # writes the reports and my-phone.hooks.csv
```

`androidBenchmarkRun` runs the tests with `adb shell am instrument`, not AGP's `connectedAndroidTest`. AGP's test
runner sends every test's result to Gradle in one gRPC message, which large runs push over gRPC's 4 MB limit, for
reports these benchmarks don't use.

Each case is a test, e.g. `time[benchmark=Blur.mean,impl=strict,threads=1,type=U8]`, and its time is AndroidX's
median, without an error. The run prints each finished test, then the failed ones, which have no results, and copies
the results into `build/androidBenchmark`. They stay on the device until the next run, which refuses to start while
they aren't saved in the profile and prints the commands that save them or delete them with `-Pdiscard`.

A stopped run is continued with `-Presume`, which skips the tests whose results are saved. Save its results with
`-Presume` too, to add them to those saved. Results of another build of BoofCV or BoofCPP aren't added.

```bash
./gradlew :boofcpp-benchmark-android:androidBenchmarkRun -Presume -Pprofile=my-phone
./gradlew :boofcpp-benchmark-android:androidBenchmarkResults -Presume -Pprofile=my-phone
```

An app loads `my-phone.hooks.csv` with `HookTimes.load(InputStream)`, e.g. from its assets, see
[Architecture Profile](readme.md#architecture-profile).

Instrumentation arguments are given as for `connectedAndroidTest`, e.g. to run only some tests with the
[AndroidJUnitRunner](https://developer.android.com/reference/androidx/test/runner/AndroidJUnitRunner)'s `tests_regex`:

```bash
./gradlew :boofcpp-benchmark-android:androidBenchmarkRun \
  -Pandroid.testInstrumentationRunnerArguments.tests_regex='benchmark=Blur\.mean,'
```

A dry run calls each op once, without timing it, which checks every test in a few minutes. AndroidX writes no times
for it:

```bash
./gradlew :boofcpp-benchmark-android:androidBenchmarkRun \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.dryRunMode.enable=true
```

# Known Issues

## Process crashed on the first test

If a run fails on its first test with "Instrumentation run failed due to Process crashed", Gradle's test runner from a
run stopped with Ctrl-C may still be running. It uninstalls the app while the new run starts. `./gradlew --stop`
doesn't stop it:

```bash
pkill -f com.google.testing.platform
adb kill-server
```

## Duplicate Kotlin classes

If the build fails with classes found in both `kotlin-stdlib` and `kotlin-stdlib-jdk7` or `kotlin-stdlib-jdk8`,
`~/.m2` probably has a `kotlin-stdlib` that Maven downloaded. Maven saves only its `.pom`, without the Gradle module
metadata that keeps `kotlin-stdlib-jdk7` and `kotlin-stdlib-jdk8` at its version, and Gradle searches `mavenLocal()`
first. Delete `~/.m2/repository/org/jetbrains/kotlin/` and Gradle downloads it from Maven Central.
