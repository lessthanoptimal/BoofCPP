import org.gradle.api.GradleException
import java.io.File
import java.util.zip.ZipFile

/// A module's native libraries: its JNI library, in `<native build>/<directory>`, and the common library it links
class NativeModule( val name: String, val version: String, val library: String, val directory: String )

private val libraryFile = Regex("""\.(so|dll|dylib)$""")

/// Fails unless every native library has 'sha' in its bytes. A library has the git SHA it was built from compiled in as
/// text. Without 'releaseNatives' it searches this platform's libraries in 'nativeBuild'. With it, the libraries inside
/// every platform's native jars there, <module>-<version>-<platform>.jar, so other platforms' libraries are checked too
fun checkNativeCommit( sha: String, modules: List<NativeModule>, nativeBuild: File, releaseNatives: File? ) {
    val errors = ArrayList<String>()
    // Every module links the same common library in the native build, which is searched once
    val searched = HashSet<String>()
    fun search( where: String, bytes: ByteArray ) {
        if (!String(bytes, Charsets.ISO_8859_1).contains(sha))
            errors.add("$where wasn't built from git $sha")
    }
    for (module in modules) {
        // Start of each library's file name and its directory in the native build
        val libraries = listOf("lib${module.library}." to module.directory, "libBoofCPPCommon." to "boofcpp-common")
        if (releaseNatives == null) {
            for ((prefix, directory) in libraries) {
                val files = nativeBuild.resolve(directory)
                    .listFiles { f -> f.isFile && f.name.startsWith(prefix) && libraryFile.containsMatchIn(f.name) }
                if (files.isNullOrEmpty())
                    errors.add("No $prefix library in ${nativeBuild.resolve(directory)}")
                for (file in files.orEmpty().sortedBy { it.name }) {
                    if (searched.add(file.path))
                        search(file.path, file.readBytes())
                }
            }
            continue
        }
        val jars = releaseNatives.listFiles { f -> f.name.startsWith("${module.name}-${module.version}-") &&
                f.name.endsWith(".jar") }.orEmpty().sortedBy { it.name }
        if (jars.isEmpty())
            errors.add("No native jars of ${module.name} ${module.version} in $releaseNatives")
        for (jar in jars) {
            ZipFile(jar).use { zip ->
                for ((prefix, _) in libraries) {
                    val entry = zip.entries().asSequence().firstOrNull {
                        !it.isDirectory && it.name.startsWith(prefix) && libraryFile.containsMatchIn(it.name)
                    }
                    if (entry == null)
                        errors.add("${jar.name}: no $prefix library")
                    else
                        search("${jar.name}: ${entry.name}", zip.getInputStream(entry).use { it.readBytes() })
                }
            }
        }
    }
    if (errors.isNotEmpty())
        throw GradleException("Native libraries from another commit than the Java code. Rebuild them with CMake\n  " +
                errors.joinToString("\n  "))
}
