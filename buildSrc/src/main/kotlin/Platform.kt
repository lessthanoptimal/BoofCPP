/// Name of this platform, e.g. linux-x86_64 or macosx-arm64, BoofCV's names. It's the native jar's classifier and the
/// default name of saved benchmarks, -Pprofile. org.boofcpp.MachineInfo.platform() computes the same name at runtime
fun platformName(): String = platformName(System.getProperty("os.name"), System.getProperty("os.arch"))

fun platformName( osName: String, osArch: String ): String {
    val os = osName.lowercase()
    val name = when {
        os.contains("linux") -> "linux"
        os.contains("mac") || os.contains("darwin") -> "macosx"
        os.contains("windows") -> "windows"
        else -> os.replace(Regex("[^a-z0-9]+"), "")
    }
    val arch = when (val a = osArch.lowercase()) {
        "amd64", "x86_64", "x64" -> "x86_64"
        "aarch64", "arm64" -> "arm64"
        "x86", "i386", "i486", "i586", "i686" -> "x86"
        else -> if (a.startsWith("arm")) "arm" else a
    }
    return "$name-$arch"
}
