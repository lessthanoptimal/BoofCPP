import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File

/// Saves the Android benchmarks' results as a profile's results, see [AndroidBenchmarkResults]
abstract class AndroidBenchmarkResultsTask : DefaultTask() {
    /// The results copied from the device, with AndroidX Microbenchmark's results
    @get:InputDirectory
    abstract val data: DirectoryProperty

    /// The profile's results, results/benchmark/<profile>. Without it the task fails, asking for the profile
    @get:Optional
    @get:OutputDirectory
    abstract val results: DirectoryProperty

    /// Adds the results to those already saved instead of replacing them
    @get:Input
    abstract val resume: Property<Boolean>

    @TaskAction
    fun save() {
        if (!results.isPresent)
            throw GradleException("Name the profile with -Pprofile=<name>, e.g. the device's")
        val dir = results.get().asFile
        for (impl in AndroidBenchmarkResults.save(data.get().asFile, dir, resume.get()))
            logger.lifecycle("Saved $impl in ${dir.absolutePath}")
    }
}

/// Converts the results of libs/benchmark-android into what benchmarkRun saves: each implementation's `<impl>.json` in
/// JMH's format, with the `<impl>.metadata.json` the device wrote. A test's name has its benchmark method and
/// parameters, e.g. `time[benchmark=Blur.mean,impl=java,threads=1,type=U8]`. The method's full name, e.g.
/// `org.boofcpp.benchmark.blur.BlurBenchmark.mean`, is found among the hooks of the metadata. Its score is AndroidX's
/// median time, without an error
object AndroidBenchmarkResults {
    /// Metadata that results added to saved ones must have in common with them
    val SAME_RUN = listOf("platform", "cores", "os", "vm", "boofcv", "boofcpp", "native")

    /// Saves the results in 'data', which must be of one device, in 'results' and returns the implementations saved.
    /// With 'resume' each implementation's results are added to those saved, replacing a saved result of the same
    /// test, and its metadata keeps the saved start with the sum of the elapsed times
    fun save( data: File, results: File, resume: Boolean ): List<String> {
        val files = data.walkTopDown().filter { it.name.endsWith("benchmarkData.json") }.toList()
        if (files.size != 1)
            throw GradleException("Expected the results of one device in $data, found ${files.size}: $files")
        val metadata = files[0].parentFile.listFiles { f -> f.name.endsWith(".metadata.json") }!!.sorted()
        val names = HashMap<String, String>()
        for (f in metadata) {
            for (benchmark in (parse(f)["hooks"] as Map<*, *>).keys)
                names[shortName(benchmark.toString())] = benchmark.toString()
        }
        val byImpl = convert(files[0], names)
        results.mkdirs()
        for ((impl, entries) in byImpl) {
            val found = File(files[0].parentFile, "$impl.metadata.json")
            if (!found.exists())
                throw GradleException("$found is missing")
            var json = entries
            var meta = parse(found)
            val savedJson = File(results, "$impl.json")
            val savedMeta = File(results, "$impl.metadata.json")
            if (resume && savedJson.exists()) {
                if (!savedMeta.exists())
                    throw GradleException("$savedMeta is missing")
                meta = merge(parse(savedMeta), meta, savedMeta)
                @Suppress("UNCHECKED_CAST")
                json = merge(JsonSlurper().parse(savedJson) as List<Map<String, Any>>, entries)
            }
            savedJson.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(json)) + "\n")
            savedMeta.writeText(JsonOutput.toJson(meta) + "\n")
        }
        return byImpl.keys.toList()
    }

    /// The name of a benchmark method in a test's name: its class's simple name without "Benchmark", e.g. `Blur.mean`
    fun shortName( benchmark: String ): String {
        val type = benchmark.substringBeforeLast('.').substringAfterLast('.').removeSuffix("Benchmark")
        return type + "." + benchmark.substringAfterLast('.')
    }

    /// The test name, without `time[]`, of a result in JMH's format: the benchmark, impl and threads, then the other
    /// parameters sorted by name, as AndroidBenchmarks names its tests
    fun testName( result: Map<*, *> ): String {
        val params = result["params"] as Map<*, *>
        val others = params.keys.map { it.toString() }.filter { it != "impl" && it != "threads" }.sorted()
        return "benchmark=" + shortName(result["benchmark"].toString()) + ",impl=" + params["impl"] +
                ",threads=" + params["threads"] + others.joinToString("") { ",$it=" + params[it] }
    }

    /// The test names of the results saved in 'results'
    fun finished( results: File ): List<String> {
        val files = results.listFiles { f -> f.name.endsWith(".json") && !f.name.endsWith(".metadata.json") }
        return (files ?: arrayOf()).sorted().flatMap { f -> (JsonSlurper().parse(f) as List<*>).map {
            testName(it as Map<*, *>) } }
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

    /// The saved results with 'added', which replace saved results of the same test
    fun merge( saved: List<Map<String, Any>>, added: List<Map<String, Any>> ): List<Map<String, Any>> {
        val replaced = added.map { testName(it) }.toSet()
        return saved.filter { testName(it) !in replaced } + added
    }

    /// The metadata of results 'added' to 'saved', read from 'file': the added run's, with the saved start and the sum
    /// of both elapsed times. Fails if they differ in any of [SAME_RUN]
    fun merge( saved: Map<String, Any?>, added: Map<String, Any?>, file: File ): Map<String, Any?> {
        val differ = SAME_RUN.filter { saved[it] != added[it] }
        if (differ.isNotEmpty())
            throw GradleException("The results to add differ from those in $file in " +
                    differ.joinToString { "$it: ${saved[it]} vs ${added[it]}" } + ". Save them without -Presume")
        val merged = LinkedHashMap(added)
        merged["date"] = saved["date"]
        merged["elapsed"] = duration(seconds(saved["elapsed"].toString()) + seconds(added["elapsed"].toString()))
        return merged
    }

    /// Seconds of a duration written like TrialProgress.duration(), e.g. "1h 04m 09s"
    fun seconds( duration: String ): Long = duration.split(' ').sumOf {
        val n = it.dropLast(1).toLong()
        when (it.last()) { 'h' -> n*3600; 'm' -> n*60; else -> n }
    }

    /// A duration written like TrialProgress.duration()
    fun duration( seconds: Long ): String {
        val h = seconds/3600
        val m = seconds/60%60
        val s = seconds%60
        return when {
            h > 0 -> String.format("%dh %02dm %02ds", h, m, s)
            m > 0 -> String.format("%dm %02ds", m, s)
            else -> "${s}s"
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parse( file: File ) = JsonSlurper().parse(file) as Map<String, Any?>
}
