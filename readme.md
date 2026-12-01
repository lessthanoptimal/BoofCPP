# WARNING

BoofCPP is still in the early stages of development. Not all functions are optimized to be released for general 
distribution. A couple of functions can even some times be slower than the Java version. Various optimization
tricks are still being deployed, like getting the compiler to unroll inner loops under specific situations. It
doesn't do that by default because when it's built as a library it doesn't know the size of a kernel, as an example.

# Introduction

BoofCPP is a partial port the Java computer vision library [BoofCV](http://boofcv.org) to C++17.
It has been released under an Apache 2.0 open source license and is free to use and redistribute.
Ported operations are typically ones that are time consuming and likely to experience a significant
(at least 2x) speed improvement when compiled as native code. These are typically array heavy operations,
which can be difficult for the Java Virtual Machine (JVM) to fully optimise, e.g. SIMD and remove bounds
checking. Full compatibility (up to floating point precision) with the original library is a design goal
and enforced with unit tests that compare the results generated in BoofCV to BoofCPP.

It's very easy to add BoofCPP to your project. For most people this will involve adding a dependency to their
[Gradle](https://gradle.org/) or [Maven](https://maven.apache.org/) build script and
one line code code to their project. If you wish to build a custom version of BoofCPP
for your architecture please follow the build instructions below. Those who do not RTFM are likely to be punished with
code that is 2x to 3x slower than the pure Java code.

# Adding BoofCPP to Your Project

BoofCPP will be on Maven Central (IT'S NOT THERE YET!!), so it can be added as a dependency without building it.
Native libraries are provided for linux-x86_64, windows-x86_64, macosx-arm64 and Android. The Java library is
`boofcpp-strict`, and each platform's native libraries are in a jar with the platform as its classifier. Add the
native jar of every platform your application runs on. Gradle (Kotlin):

```kotlin
val boofcppVersion = "0.30"

dependencies {
    implementation("org.boofcpp:boofcpp-strict:$boofcppVersion")
    runtimeOnly("org.boofcpp:boofcpp-strict:$boofcppVersion:linux-x86_64")
    runtimeOnly("org.boofcpp:boofcpp-strict:$boofcppVersion:windows-x86_64")
    runtimeOnly("org.boofcpp:boofcpp-strict:$boofcppVersion:macosx-arm64")
}
```

Maven, with a dependency like the second one for each platform:

```xml
<properties>
    <boofcpp.version>0.30</boofcpp.version>
</properties>

<dependencies>
    <dependency>
        <groupId>org.boofcpp</groupId>
        <artifactId>boofcpp-strict</artifactId>
        <version>${boofcpp.version}</version>
    </dependency>
    <dependency>
        <groupId>org.boofcpp</groupId>
        <artifactId>boofcpp-strict</artifactId>
        <version>${boofcpp.version}</version>
        <classifier>linux-x86_64</classifier>
        <scope>runtime</scope>
    </dependency>
</dependencies>
```

On Android, `boofcpp-android` has the native libraries instead of the platform jars:
```kotlin
implementation("org.boofcpp:boofcpp-strict:$boofcppVersion")
implementation("org.boofcpp:boofcpp-android:$boofcppVersion")
```

To use native libraries you need to do a very simple modification to your Java code. C++ code is injected into BoofCV 
through its BOverride API. Before invoking certain functions or creating
certain classes BoofCV will check to see if there exists a BOverride. If so it will invoke that instead.

```Java
BoofCPPStrict.initialize()
```

Now all functions which BoofCPP supports will be overrided. This will also override any previously loaded overrides.
Initialize must be called before any image processing is done. `BOverrideManager.clear()` removes them again.
It throws if the native library was built from another git commit than the Java code, e.g. a native build that wasn't
redone after a pull. Set `NativeLoader.requireSameCommit = false` before it to use them anyway.

The `fast` library is optional. Its results are within floating point tolerance of BoofCV instead of identical, and
it's at least 1.3x faster than the default library for the functions it has. Add it as a dependency and register it
after strict, which handles the functions fast doesn't have:

```kotlin
implementation("org.boofcpp:boofcpp-fast:$boofcppVersion")
runtimeOnly("org.boofcpp:boofcpp-fast:$boofcppVersion:linux-x86_64")
// and the native jar of each other platform, as for strict
```

```Java
BoofCPPStrict.initialize()
BoofCPPFast.initialize()
```

To use each hook only where it's faster than Java on your machine, see [Architecture Profile](#architecture-profile).

# Dependencies

The main source code has no external dependencies, making it very easy to build. It needs a C++17 compiler and
CMake. CMake needs an installed JDK for the JNI library. Gradle needs JDK 17 or newer and downloads JDK 25 to build the
Java library. Unit tests and benchmarks have external dependencies. First make sure you have
the gtest (unit tests) source code checked out, from the root of the repository:
```bash
git submodule update --init --recursive
```
Next install the following libraries required for the C++ benchmarks that load images (Ubuntu):
```bash
sudo apt-get install libpng-dev libjpeg-dev
```
Without them CMake skips those benchmarks and builds everything else. On Windows they can be installed with
vcpkg (`vcpkg install libjpeg-turbo libpng`) and passing vcpkg's toolchain file to CMake.

The Java library is built against the BoofCV version in `gradle/libs.versions.toml` (`boofcv`). A SNAPSHOT comes from
the local Maven repository if it's there, otherwise from Central's snapshot repository, where BoofCV publishes them. To
use your own BoofCV, run `./gradlew publishToMavenLocal` in the BoofCV repository.

# Building

First build the native libraries:

Linux (cmake/make):
```bash
sudo apt-get install libpng-dev libjpeg-dev
mkdir build;cd build
cmake -DCMAKE_BUILD_TYPE=Release ..
make -j8
ctest
```

Windows (cmake/ninja):
```bash
# export PATH="/c/msys64/ucrt64/bin:$PATH"  <-- if using git-bash
mkdir build;cd build
cmake -G Ninja -DCMAKE_BUILD_TYPE=Release ..
ninja
ctest
```

Verify JNI hooks all work properly and that `strict` and `fast` behave as expected:

```bash
./gradlew test
```

Publish into your local Maven repo so that it can be used in external projects:
```bash
./gradlew publishToMavenLocal
```

## Releasing

A release has the native libraries of every platform, built from the same git tag by `build_release.py`. The steps
are in [misc/publish.md](misc/publish.md).

## Android

The Android module is only included when an Android SDK is found (`ANDROID_HOME`, `ANDROID_SDK_ROOT` or `sdk.dir`
in `local.properties`). Without it everything else still builds. It requires NDK 27.0.12077973 and CMake 3.22.1
from the SDK manager:

```bash
sdkmanager "ndk;27.0.12077973" "cmake;3.22.1"
./gradlew :boofcpp-android:publishToMavenLocal
```

# Performance Benchmarks

The main benchmarks are done to directly compare Java and JNI code. There is also a second minimal set of C++ benchmarks
as a form of sanity check to make sure JNI or simply building the C++ code as a library does slow it down too much.

C++ Benchmark: benchmark
Java/JNI Benchmark: libs/benchmark

To run a C++ benchmark, run the generated executable from the `datasets` directory, which has the test image:
```bash
cd datasets
../build/benchmark/thresholding
```
Every file in `benchmark/src` that has a `main()` is its own executable.

`concurrency` measures the thread pool's overhead on short calls, next to oneTBB and OpenMP, to guide changes to
the pool. `./build/benchmark/concurrency --help` prints its manual.

The Java benchmarks use JMH (https://openjdk.java.net/projects/code-tools/jmh/) and call BoofCV's API, once with
BoofCV's Java code and once for each library that has a native hook for the op, with 1 thread, half the cores and
every core.
Results are written to `libs/benchmark/build/reports/benchmark`, one file per implementation.
```bash
./gradlew :boofcpp-benchmark:benchmarkRun
./gradlew :boofcpp-benchmark:benchmarkRun -Pinclude=ThresholdingBenchmark -Pimpl=java,strict -Pthreads=1,8
./gradlew :boofcpp-benchmark:benchmarkRun -Pquick
```
`-Phelp` lists every option, e.g. `-Psave`, which keeps a run in `results/benchmark/<profile>`.

```bash
./gradlew :boofcpp-benchmark:benchmarkReport -Presults=<dir>
```
Writes an HTML and Markdown report of saved results. `-Phelp` lists the options.

# Architecture Profile

By default, when you load a library it will override all implemented features. However, it is possible for Java
to be faster. Therefor, you can provide benchmark results and it will automatically enable or disable
different features. Here's how you do it:

```bash
./gradlew :boofcpp-benchmark:benchmarkRun -Psave -Pprofile=my-machine # profile the machine
./gradlew :boofcpp-benchmark:benchmarkReport -Pprofile=my-machine # Generate human readable results to review
```

`benchmarkReport` also writes `my-machine.hooks.csv`, the time of each hook. Load it with `HookSelector` instead of
calling `initialize()` and each hook is only used for the image types and thread counts where it's faster than Java on
this machine, and for those without times:

```Java
HookTimes times = HookTimes.load(new File("my-machine.hooks.csv"));
HookSelector.initialize(new ConfigHookSelection(), times, BoofCPPStrict.LIBRARY, BoofCPPFast.LIBRARY);
```

`ConfigHookSelection` sets the rule (a hook isn't used for an image type and thread count if any or only if every
case there, e.g. an image size, is slower),
the minimum speedup, 1.05x by default, and what to do when the profile is from another platform or build.
[examples](examples) shows how to load one.

A profile only fits the machine and build it was measured on, so run it again after updating BoofCPP or BoofCV, and
close other heavy programs while it runs.

# Accuracy

The accuracy tool measures how far each library's results are from BoofCV's Java code: the largest absolute and
relative error, RMS error, the largest distance in ULPs, the fraction of pixels which differ, and the mean error. For
census transforms the error is the number of differing bits. It saves a record in
`results/accuracy/<library>/<platform>.json` and reports metrics which grew more than 2x since the saved record.
```bash
./gradlew :boofcpp-strict:accuracyRun
./gradlew :boofcpp-fast:accuracyRun
```

# Trouble Shooting

* When I load this project into IntelliJ the IDE becomes unstable
** As of this writing, IntelliJ can't handle a project with the Java plugin and Android plugin
** Comment out the line which includes the Android plugin and restart IntelliJ

# Design Comments

BoofCPP has been designed and built to feel like a C++ library and not a Java library, but has Java roots.
In some cases limitations from Java are inherited, e.g. limits on array sizes and focus on certain data types.
Function and class names have been tweaked to follow C++ standards.

Changes from BoofCV
* Use of unsigned data types.
  * Justification: F*** Java's lack of unsigned data types and the hacks it forces upon people
* Array length's are unsigned 32-bit integerss (uint32_t)
  * Justification: Simplifies precondition checks, e.g. impossible to pass in a negative number
* Templates
  * Justification: Despite all of its flaws, C++ templates are easier to maintain than autogenerating code.
* Bloated Unit Tests:
  * Justification: Java reflections make iterating through functions and data types much easier and more concise

# Performance Comments

Java is much faster than most non-Java developers believe. Saying if C++
or Java is faster is a complex question. For well written Java and C++ code, operations which are array 
heavy and can be processed in sequence typically run 1.5x to 2.5x faster. Linear algebra is a perfect
example of code which can be optimized to run much faster in C++. For all other operations it's a
coin toss if Java or C++ is faster. If the code is not well written then typically C++ will run faster and 
crash harder than equally poorly written Java code.

BoofCPP has several good examples of the general rule stated in the previous paragraph. Very simple operations
run much faster in C++ (e.g. a simple global threshold) while complex algorithm with out of order operations
(e.g. contour finding) run at approximately the same speed in C++ and Java.

General expectations:
* Algorithms which consume sparse data structures typically run at the same speed in C++ and Java.
* Dense, vector heavy code should be faster in C++.
* The fast library (see CodeStandards.md) is at least 1.3x faster than strict for the functions it has.

x86-64 builds use SSE4.2 (`x86-64-v2`). On CPUs with AVX2, `cmake -DBOOFCPP_MARCH=x86-64-v3 ..` (or `native`) is
faster with identical results, e.g. 1.75x for a horizontal convolution of radius 5. The library then only runs on such
CPUs.

It's worth mentioning that the reason Java was used as the language for
BoofCV is because Java projects are easier to write and maintain as
they get larger, plus the development tools are better.

# Known Issues

For the most part everything should "just work", but if there are any known issues they will be listed here.

## IntelliJ

IntelliJ doesn't like projects which mix together the Java and Android plugin. It's recommended that you go into 
settings.gradle.kts and comment out ```include("boofcpp-android")```. If you don't do that it might appear to be work
but will have erratic behavior.