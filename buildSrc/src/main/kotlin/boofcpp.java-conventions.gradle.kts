plugins {
    `java-library`
    `maven-publish`
    signing
}

val libs = the<VersionCatalogsExtension>().named("libs")

java {
    withJavadocJar()
    withSourcesJar()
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

// Fail on jar conflict. Jabel's Byte Buddy must read Java 25 classes
configurations.configureEach {
    resolutionStrategy {
        failOnVersionConflict()
        force(libs.findLibrary("bytebuddy").get().get())
        force(libs.findLibrary("bytebuddy-agent").get().get())
    }
}

dependencies {
    testImplementation(platform(libs.findLibrary("junit-bom").get()))
    testImplementation(libs.findLibrary("junit-jupiter-api").get())
    testRuntimeOnly(libs.findLibrary("junit-jupiter-engine").get())
    testRuntimeOnly(libs.findLibrary("junit-platform-launcher").get())
}

// Java 25 syntax and Java 11 byte code, like BoofCV. Jabel lets javac accept the newer syntax
tasks.withType<JavaCompile>().configureEach {
    sourceCompatibility = "25"
    options.release = 11
}
configurations.matching { it.name == "annotationProcessor" || it.name.endsWith("AnnotationProcessor") }.configureEach {
    dependencies.add(project.dependencies.create(libs.findLibrary("jabel").get().get()))
}

tasks.test {
    useJUnitPlatform()
    // JDK 24+ warns when native libraries are loaded unless native access is enabled
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

tasks.javadoc {
    isFailOnError = false
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            pom { boofcppPom("BoofCPP", "A C++ port of BoofCV") }
        }
    }
    repositories { mavenCentralPublishing(project) }
}

if (hasPublishingCredentials()) {
    signing { sign(publishing.publications["mavenJava"]) }
}
