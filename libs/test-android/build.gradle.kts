// Runs the JUnit 5 tests of common, strict and fast on an Android device, with the android-junit plugin. It builds
// the native libraries itself, with the test-only JNIBoofCPPCommonTest. Not published
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.android.junit)
}

repositories {
    google()
    mavenLocal()
    mavenCentral()
    maven("https://central.sonatype.com/repository/maven-snapshots/")
}

android {
    namespace = "org.boofcpp.test.android"
    compileSdk = 35
    // Same as boofcpp-android
    ndkVersion = "27.0.12077973"

    defaultConfig {
        // JUnit 5 needs Android 8
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17", "-fexceptions", "-frtti")
                arguments += "-DANDROID_STL=c++_shared"
                arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
                arguments += "-DCMAKE_BUILD_TYPE=Release"
            }
        }
    }

    // Tests the native code as it's released
    testBuildType = "release"

    externalNativeBuild {
        cmake {
            path = file("CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The tests of each module. TestEnforceCodeStandards reads the source files, which aren't on the device
    sourceSets["androidTest"].java {
        srcDirs(listOf("common", "strict", "fast").map { rootProject.file("libs/$it/jni/src/test/java") })
        (this as com.android.build.gradle.api.AndroidSourceDirectorySet).filter.exclude("**/TestEnforceCodeStandards.java")
    }
}

dependencies {
    androidTestImplementation(project(":boofcpp-fast"))
    androidTestImplementation(testFixtures(project(":boofcpp-common")))
    androidTestImplementation(platform(libs.junit.bom))
    androidTestImplementation(libs.junit.jupiter.api)
}
