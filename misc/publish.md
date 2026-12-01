# Publishing a Release

A release has the native libraries of linux-x86_64, windows-x86_64, macosx-arm64 and Android, all built from the same
git tag. Each platform uploads its native jars to the tag's draft GitHub release. A Linux machine then downloads them
and publishes everything to Maven Central in one run. See [build_release.py](../build_release.py).

## 1. Prepare

- All tests pass on Linux:
  ```bash
  cmake --build build && ctest --test-dir build
  ./gradlew test
  ```
- `boofcv` in `gradle/libs.versions.toml` is a released BoofCV version, not a SNAPSHOT. Maven Central rejects a release
  that depends on a SNAPSHOT
- Update `boofcpp` in `gradle/libs.versions.toml`: BoofCV's version followed by `-1`, or the next number for another
  release on the same BoofCV. The build fails until it matches `boofcv`. Then update readme.md's examples:
  ```bash
  ./gradlew updateReadmeVersion
  ```
- Add the version and release date to `change.md`
- Commit, tag and push:
  ```bash
  VERSION=v1.30.0-1
  git tag $VERSION && git push origin $VERSION
  ```

## 2. Native jars of every platform

Each platform needs CMake, a JDK, Python 3 and [gh](https://cli.github.com), the GitHub CLI, logged in with
`gh auth login`. Windows also needs MinGW and Ninja on its PATH, see the readme's Building section. Run it with
Windows' Python, not MSYS's. On linux-x86_64, windows-x86_64 and macosx-arm64:

```bash
git clone --recursive -b $VERSION https://github.com/lessthanoptimal/BoofCPP.git boofcpp
cd boofcpp
python3 build_release.py github
```

It builds the native libraries in `build_release` and uploads this platform's native jars to the draft GitHub release
of `$VERSION`, creating the draft if it doesn't exist. To check the release on that platform first, publish it to the
local Maven repository and load it:

```bash
python3 build_release.py local
cd examples && ../gradlew runLoadNative
```

## 3. Publish to Maven Central

It needs the Android SDK, see the readme's Android section, and `ossrhUsername`, `ossrhPassword` and a signing key in
`~/.gradle/gradle.properties`, as for BoofCV. On a Linux machine, from the same tag:

```bash
python3 build_release.py central
```

It downloads the GitHub release's native jars into `release/natives` and stops if any platform's are missing. Then it
publishes the Java jars, the native jars and the Android library, and closes and releases the staging repository.
The GitHub release stays a draft.
