#!/usr/bin/env python3
"""Builds and publishes a release of BoofCPP, with the native libraries of every platform.

python3 build_release.py github
    On each platform, from the release tag v<version>. Builds this platform's native jars and uploads them to the
    draft GitHub release of that tag, which it creates if it doesn't exist. Needs gh, the GitHub CLI, logged in.
python3 build_release.py central
    Once, on a Linux machine with the Android SDK, from the same tag. Downloads the GitHub release's native jars, stops
    if any platform's are missing, then publishes the Java jars, the native jars and Android's AAR to Maven Central.
python3 build_release.py local
    Builds this platform's native jars and publishes them, the Java jars and, with the Android SDK, Android's AAR to
    the local Maven repository.
"""
import os
import re
import shutil
import subprocess
import sys

if sys.version_info[0] < 3:
    print("Python 3 is required to run the script and not Python " + str(sys.version_info[0]))
    sys.exit(1)

# Every native jar a release needs is <module>-<version>-<platform>.jar
MODULES = ["boofcpp-strict", "boofcpp-fast"]
PLATFORMS = ["linux-x86_64", "windows-x86_64", "macosx-arm64"]
NATIVES = "release/natives"
TARGETS = ["github", "central", "local"]


def fail(message):
    sys.stderr.write("\n\n" + message + "\n\n")
    sys.exit(1)


def run_command(command):
    print("> " + " ".join(command))
    if subprocess.call(command):
        fail("BUILD FAILED!!! LOOK AT MESSAGES ABOVE")


def boofcpp_version():
    with open("gradle/libs.versions.toml") as f:
        match = re.search(r'^boofcpp\s*=\s*"([^"]+)"', f.read(), re.MULTILINE)
    if not match:
        fail("No boofcpp version in gradle/libs.versions.toml")
    return match.group(1)


def release_tag(version):
    """The tag v<version>, which must be checked out with no changes to tracked files"""
    tag = "v" + version
    if version.endswith("-SNAPSHOT"):
        fail(version + " is a SNAPSHOT. Releases need a stable version in gradle/libs.versions.toml")
    tags = subprocess.check_output(["git", "tag", "--points-at", "HEAD"], text=True).split()
    if tag not in tags:
        fail("HEAD must be the release tag " + tag)
    if subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=no"], text=True).strip():
        fail("Tracked files have changes. A release is built from the tag " + tag + " as it is")
    if shutil.which("gh") is None:
        fail("gh, the GitHub CLI, is needed: https://cli.github.com, then gh auth login")
    return tag


def has_android_sdk():
    """Finds the Android SDK the way settings.gradle.kts does, which skips the Android module without one"""
    if os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT"):
        return True
    if not os.path.isfile("local.properties"):
        return False
    with open("local.properties") as f:
        return re.search(r"^\s*sdk\.dir\s*[=:]", f.read(), re.MULTILINE) is not None


def build_natives():
    """Builds this platform's native libraries and replaces release/natives with its native jars"""
    for directory in ["build_release", NATIVES]:
        if os.path.isdir(directory):
            shutil.rmtree(directory)
    # Windows builds with MinGW and Ninja, which name libraries like the other platforms, e.g. libJNIBoofCPP.dll
    generator = ["-G", "Ninja"] if os.name == "nt" else []
    run_command(["cmake", "-S", ".", "-B", "build_release", "-DCMAKE_BUILD_TYPE=Release"] + generator)
    run_command(["cmake", "--build", "build_release", "-j", str(os.cpu_count() or 4)])
    run_command([gradlew, "-Pnative_build_location=build_release", "collectNativeJar"])


def native_jars(version):
    return [os.path.join(NATIVES, "%s-%s-%s.jar" % (m, version, p)) for m in MODULES for p in PLATFORMS]


def upload_to_github(tag, version):
    if subprocess.call(["gh", "release", "view", tag], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL):
        run_command(["gh", "release", "create", tag, "--draft", "--verify-tag", "--title", tag, "--notes", ""])
    platform_jars = [jar for jar in native_jars(version) if os.path.isfile(jar)]
    run_command(["gh", "release", "upload", tag, "--clobber"] + platform_jars)


def download_from_github(tag, version):
    """Replaces release/natives with the GitHub release's native jars, so only those are published"""
    if os.path.isdir(NATIVES):
        shutil.rmtree(NATIVES)
    run_command(["gh", "release", "download", tag, "--pattern", "*.jar", "--dir", NATIVES])
    missing = [os.path.basename(jar) for jar in native_jars(version) if not os.path.isfile(jar)]
    if missing:
        fail("The GitHub release " + tag + " is missing:\n  " + "\n  ".join(missing))


target = sys.argv[1] if len(sys.argv) == 2 else None
if target not in TARGETS:
    fail("Usage: python3 build_release.py " + " | ".join(TARGETS) + "\n" + __doc__)

os.chdir(os.path.dirname(os.path.realpath(__file__)))
gradlew = "gradlew.bat" if os.name == "nt" else "./gradlew"
version = boofcpp_version()
release = ["-Pnative_release=" + NATIVES]

if target == "github":
    tag = release_tag(version)
    build_natives()
    run_command([gradlew] + release + ["checkNativeCommit"])
    upload_to_github(tag, version)
elif target == "central":
    tag = release_tag(version)
    if not has_android_sdk():
        fail("No Android SDK, so Android's AAR wouldn't be published. Set ANDROID_HOME or sdk.dir in local.properties")
    download_from_github(tag, version)
    # No native build here, so every run needs release/natives
    run_command([gradlew] + release + ["checkNativeCommit", "checkReadmeVersion"])
    run_command([gradlew] + release + ["publishToSonatype", "-Dorg.gradle.parallel=false"])
    run_command([gradlew] + release + ["findSonatypeStagingRepository", "closeSonatypeStagingRepository"])
    run_command([gradlew] + release + ["findSonatypeStagingRepository", "releaseSonatypeStagingRepository"])
else:
    build_natives()
    run_command([gradlew] + release + ["publishToMavenLocal"])
