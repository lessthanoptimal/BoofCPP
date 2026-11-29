# BoofCPP Examples

A small Gradle project that uses BoofCPP the way an application does, from its Maven artifacts. It's its own build,
not part of BoofCPP's.

- `ExampleLoadNative`: runs two separate ops, a local mean threshold and a Gaussian blur, with BoofCV's Java code, then
  with BoofCPP's native code after `BoofCPPStrict.initialize()`, and prints the times of each.
- `ExampleHookProfile`: loads a profile, the `.hooks.csv` file that `benchmarkReport` writes, and uses each hook
  only for the image types and thread counts where it's at least as fast as Java on this machine, or that it has no
  times for. See [Architecture Profile](../readme.md#architecture-profile).

BoofCPP isn't on Maven Central yet, so first build it and publish it to your local Maven repository, from BoofCPP's
root directory:

```bash
cmake --build build -j
./gradlew publishToMavenLocal
```

Then, from this directory:

```bash
../gradlew runLoadNative
../gradlew runProfile --args="../results/benchmark/my-machine.hooks.csv"
```
