import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File

/// Saves the Android benchmarks' results as a profile's results, see [AndroidBenchmarkResults]
abstract class AndroidBenchmarkResultsTask : DefaultTask() {
    /// The test output of connectedReleaseAndroidTest, with AndroidX Microbenchmark's results
    @get:InputDirectory
    abstract val data: DirectoryProperty

    /// The profile's results, results/benchmark/<profile>. Without it the task fails, asking for the profile
    @get:Optional
    @get:OutputDirectory
    abstract val results: DirectoryProperty

    @TaskAction
    fun save() {
        if (!results.isPresent)
            throw GradleException("Name the profile with -Pprofile=<name>, e.g. the device's")
        val dir = results.get().asFile
        for (impl in AndroidBenchmarkResults.save(data.get().asFile, dir))
            logger.lifecycle("Saved $impl in ${dir.absolutePath}")
    }
}

/// Converts the results of libs/benchmark-android into what benchmarkRun saves: each implementation's `<impl>.json` in
/// JMH's format, with the `<impl>.metadata.json` the device wrote. A test's name has its benchmark method and
/// parameters, e.g. `time[benchmark=Blur.mean,impl=java,threads=1,type=U8]`. The method's full name, e.g.
/// `org.boofcpp.benchmark.blur.BlurBenchmark.mean`, is found among the hooks of the metadata. Its score is AndroidX's
/// median time, without an error
object AndroidBenchmarkResults {
    /// Saves the results in 'data', which must be of one device, in 'results' and returns the implementations saved
    fun save( data: File, results: File ): List<String> {
        val files = data.walkTopDown().filter { it.name.endsWith("benchmarkData.json") }.toList()
        if (files.size != 1)
            throw GradleException("Expected the results of one device in $data, found ${files.size}: $files")
        val metadata = files[0].parentFile.listFiles { f -> f.name.endsWith(".metadata.json") }!!.sorted()
        val names = HashMap<String, String>()
        for (f in metadata) {
            for (benchmark in ((JsonSlurper().parse(f) as Map<*, *>)["hooks"] as Map<*, *>).keys)
                names[shortName(benchmark.toString())] = benchmark.toString()
        }
        val byImpl = convert(files[0], names)
        results.mkdirs()
        for ((impl, entries) in byImpl) {
            File(results, "$impl.json").writeText(JsonOutput.prettyPrint(JsonOutput.toJson(entries)) + "\n")
            val found = File(files[0].parentFile, "$impl.metadata.json")
            if (!found.exists())
                throw GradleException("$found is missing")
            found.copyTo(File(results, found.name), overwrite = true)
        }
        return byImpl.keys.toList()
    }

    /// The name of a benchmark method in a test's name: its class's simple name without "Benchmark", e.g. `Blur.mean`
    fun shortName( benchmark: String ): String {
        val type = benchmark.substringBeforeLast('.').substringAfterLast('.').removeSuffix("Benchmark")
        return type + "." + benchmark.substringAfterLast('.')
    }

    /// AndroidX's results in JMH's format, by implementation. 'names' has the full name of each [shortName]
    fun convert( file: File, names: Map<String, String> ): Map<String, List<Map<String, Any>>> {
        val found = LinkedHashMap<String, MutableList<Map<String, Any>>>()
        for (b in (JsonSlurper().parse(file) as Map<*, *>)["benchmarks"] as List<*>) {
            val entry = b as Map<*, *>
            val params = entry["name"].toString().substringAfter('[').substringBeforeLast(']').split(',')
                .associate { it.substringBefore('=') to it.substringAfter('=') }.toMutableMap()
            val short = params.remove("benchmark") ?: throw GradleException("${entry["name"]} has no benchmark")
            val benchmark = names[short] ?: throw GradleException("No metadata has the benchmark $short")
            val median = (((entry["metrics"] as Map<*, *>)["timeNs"] as Map<*, *>)["median"] as Number).toDouble()
            found.getOrPut(params.getValue("impl")) { mutableListOf() }.add(mapOf(
                "benchmark" to benchmark, "mode" to "avgt", "params" to params,
                "primaryMetric" to mapOf("score" to median/1e6, "scoreError" to "NaN", "scoreUnit" to "ms/op")))
        }
        return found
    }
}
