import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File

/// Runs the benchmarks with `am instrument` and copies their results into [data]. The results are left on the device
/// and only deleted there when the next run starts, which refuses while they aren't saved in [results], unless
/// [discard]. With [resume] the tests whose results are saved in [results] are skipped
abstract class AndroidBenchmarkRunTask : DefaultTask() {
    /// The adb of the Android SDK
    @get:Internal
    abstract val adb: RegularFileProperty

    /// The test APK's application ID, which names the directory of the results on the device
    @get:Input
    abstract val applicationId: Property<String>

    /// The instrumentation runner's class
    @get:Input
    abstract val runner: Property<String>

    /// The class of the tests
    @get:Input
    abstract val testClass: Property<String>

    /// The instrumentation arguments
    @get:Input
    abstract val arguments: MapProperty<String, String>

    /// The local copy of the results
    @get:Internal
    abstract val data: DirectoryProperty

    /// The profile's saved results, results/benchmark/<profile>
    @get:Internal
    abstract val results: DirectoryProperty

    /// Deletes the results on the device even if they aren't saved
    @get:Input
    abstract val discard: Property<Boolean>

    /// Skips the tests whose results are saved, adding the new results to them
    @get:Input
    abstract val resume: Property<Boolean>

    /// The command that saves the results, without -Presume
    @get:Input
    abstract val saveCommand: Property<String>

    /// This run's command with -Pdiscard
    @get:Input
    abstract val discardCommand: Property<String>

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun run() {
        val device = AndroidDevice(adb.get().asFile, applicationId.get())
        val local = data.get().asFile
        val profile = if (results.isPresent) results.get().asFile else null
        val saved = if (profile != null) AndroidBenchmarkResults.finished(profile) else listOf()
        device.stop()
        if (device.pull(local) && !discard.get()) {
            val unsaved = AndroidBenchmarkRun.unsaved(local, saved)
            // A save without -Presume would replace the saved results
            if (unsaved.isNotEmpty())
                throw GradleException(AndroidBenchmarkRun.unsavedMessage(unsaved.size, local, profile,
                    saveCommand.get() + if (saved.isEmpty()) "" else " -Presume", discardCommand.get()))
        }
        device.clear()

        val args = LinkedHashMap(arguments.get())
        args[ADDITIONAL_OUTPUT] = device.outputDir
        if (resume.get()) {
            if (saved.isEmpty())
                throw GradleException("No saved results to resume" +
                        if (profile == null) ", name the profile with -Pprofile=<name>" else " in $profile")
            val skipped = File(temporaryDir, "skipped_tests.txt")
            skipped.writeText(saved.joinToString("") { "${testClass.get()}#time[$it]\n" })
            args["notTestFile"] = device.push(skipped)
            logger.lifecycle("Skipping the ${saved.size} tests saved in $profile")
        }
        val output = InstrumentationOutput { logger.lifecycle(it) }
        device.instrument(runner.get(), args) { output.line(it) }
        output.finish()
        device.pull(local)
        logger.lifecycle(output.summary())
        logger.lifecycle("Results copied to ${local.absolutePath}. Save them with:\n  ${saveCommand.get()}" +
                if (resume.get()) " -Presume" else "")
        if (!output.completed)
            throw GradleException("The run stopped before finishing: " +
                    output.result.ifEmpty { "the device's output ended, e.g. it was disconnected" })
    }

    companion object {
        /// The instrumentation argument with AndroidX Microbenchmark's output directory
        const val ADDITIONAL_OUTPUT = "additionalTestOutputDir"
    }
}

/// The device's results directory of the test APK 'applicationId', through 'adb'
class AndroidDevice( val adb: File, val applicationId: String ) {
    /// The directory on the device AndroidX Microbenchmark writes the results into
    val outputDir = "/sdcard/Android/media/$applicationId/additional_test_output"

    /// Stops a run that's still going, e.g. one whose Gradle build was stopped
    fun stop() {
        shell("am force-stop $applicationId")
    }

    /// Names of the files in [outputDir]
    fun files(): List<String> = shell("ls $outputDir 2>/dev/null; true").lines().map { it.trim() }.filter { it.isNotEmpty() }

    /// Copies [outputDir] into 'dir', replacing it only once the copy is complete. Returns false if it has no files
    fun pull( dir: File ): Boolean {
        if (files().isEmpty())
            return false
        val pulling = File(dir.parentFile, dir.name + ".pulling")
        pulling.deleteRecursively()
        pulling.mkdirs()
        run(listOf(adb.absolutePath, "pull", outputDir, pulling.absolutePath))
        val pulled = File(pulling, File(outputDir).name)
        dir.deleteRecursively()
        if (!pulled.renameTo(dir))
            throw GradleException("Couldn't move $pulled to $dir")
        pulling.deleteRecursively()
        return true
    }

    /// Copies 'file' into the device's temporary directory and returns its path there
    fun push( file: File ): String {
        val path = "/data/local/tmp/${file.name}"
        run(listOf(adb.absolutePath, "push", file.absolutePath, path))
        return path
    }

    /// Deletes the results on the device, leaving an empty [outputDir]
    fun clear() {
        shell("rm -rf $outputDir && mkdir -p $outputDir")
    }

    /// Runs the instrumentation with 'arguments', passing each line of its raw output to 'line'
    fun instrument( runner: String, arguments: Map<String, String>, line: (String) -> Unit ) {
        val command = "am instrument -w -r " + arguments.entries.joinToString("") {
            "-e ${AndroidBenchmarkRun.quote(it.key)} ${AndroidBenchmarkRun.quote(it.value)} " } + "$applicationId/$runner"
        val process = ProcessBuilder(adb.absolutePath, "shell", command).redirectErrorStream(true).start()
        val reader = Thread { process.inputStream.bufferedReader().forEachLine { line(it.trimEnd('\r')) } }
        reader.start()
        try {
            process.waitFor()
            reader.join()
        } catch (e: InterruptedException) {
            // The build was stopped, e.g. with Ctrl-C
            process.destroy()
            stop()
            throw e
        }
    }

    private fun shell( command: String ) = run(listOf(adb.absolutePath, "shell", command))

    private fun run( command: List<String> ): String {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().readText()
        if (process.waitFor() != 0)
            throw GradleException("${command.joinToString(" ")} failed:\n$text")
        return text
    }
}

/// Reads the raw output of `am instrument -r`, logging each finished test and collecting the failures
class InstrumentationOutput( val log: (String) -> Unit ) {
    /// Each failed test's name and the first line of its stack trace
    val failures = ArrayList<Pair<String, String>>()

    /// Number of tests that finished
    var finished = 0
        private set

    /// Number of tests the run has
    var total = 0
        private set

    /// Whether the run finished all its tests
    var completed = false
        private set

    /// The run's result, e.g. why it stopped
    var result = ""
        private set

    private val status = LinkedHashMap<String, String>()
    private var key: String? = null
    private var inResult = false
    private val started = HashMap<String, Long>()

    fun line( text: String ) {
        when {
            text.startsWith("INSTRUMENTATION_STATUS: ") -> setValue(status, text.removePrefix("INSTRUMENTATION_STATUS: "))
            text.startsWith("INSTRUMENTATION_STATUS_CODE: ") -> {
                statusCode(text.removePrefix("INSTRUMENTATION_STATUS_CODE: ").trim().toIntOrNull())
                status.clear()
                key = null
            }
            text.startsWith("INSTRUMENTATION_RESULT: ") -> {
                inResult = true
                result += text.removePrefix("INSTRUMENTATION_RESULT: ") + "\n"
            }
            text.startsWith("INSTRUMENTATION_CODE: ") -> completed = text.removePrefix("INSTRUMENTATION_CODE: ").trim() == "-1"
            text.startsWith("INSTRUMENTATION_FAILED: ") || text.startsWith("INSTRUMENTATION_ABORTED: ") -> result += text + "\n"
            inResult -> result += text + "\n"
            key != null -> status[key!!] = status[key!!] + "\n" + text
            else -> result += text + "\n"
        }
    }

    /// Called once the output ends
    fun finish() {
        result = result.trim()
        if (completed && total > 0 && finished < total)
            completed = false
    }

    /// How many tests passed and the failed ones, which have no results
    fun summary(): String {
        var text = "${finished - failures.size} of $total tests passed"
        if (failures.isNotEmpty())
            text += ". ${failures.size} failed, without results, which -Presume runs again:\n" +
                    failures.joinToString("\n") { "  ${it.first}: ${it.second}" }
        return text
    }

    private fun setValue( map: MutableMap<String, String>, text: String ) {
        val k = text.substringBefore('=')
        map[k] = text.substringAfter('=', "")
        key = k
    }

    private fun statusCode( code: Int? ) {
        val test = status["test"] ?: return
        status["numtests"]?.toIntOrNull()?.let { total = it }
        when (code) {
            1 -> started[test] = System.nanoTime()
            0, -1, -2, -3, -4 -> {
                finished++
                val seconds = started.remove(test)?.let { (System.nanoTime() - it)/1e9 } ?: 0.0
                val progress = "$finished/$total $test " + String.format("%.0f s", seconds)
                if (code == -1 || code == -2) {
                    val cause = status["stack"].orEmpty().lines().firstOrNull { it.isNotBlank() }.orEmpty().trim()
                    failures.add(test to cause)
                    log("$progress FAILED: $cause")
                } else {
                    log(progress)
                }
            }
        }
    }
}

object AndroidBenchmarkRun {
    /// Names of the tests whose results are in the local copy 'data' but not in 'saved', test names as
    /// [AndroidBenchmarkResults.finished] returns
    fun unsaved( data: File, saved: List<String> ): List<String> {
        val file = data.walkTopDown().firstOrNull { it.name.endsWith("benchmarkData.json") } ?: return listOf()
        val savedSet = saved.toSet()
        val benchmarks = (groovy.json.JsonSlurper().parse(file) as Map<*, *>)["benchmarks"] as List<*>
        return benchmarks.map { (it as Map<*, *>)["name"].toString().substringAfter('[').substringBeforeLast(']') }
            .filter { it !in savedSet }
    }

    /// Why a run doesn't start when the device has 'count' unsaved results, with the commands that let it start
    fun unsavedMessage( count: Int, data: File, results: File?, save: String, discard: String ): String {
        val where = if (results == null) "no profile is given" else "they aren't saved in $results"
        return """
            |The device has the results of $count tests from an earlier run, and $where. A new run deletes them.
            |They were copied to $data.
            |Save them:
            |  $save
            |Or delete them and run:
            |  $discard""".trimMargin()
    }

    /// 'text' quoted for the device's shell
    fun quote( text: String ) = "'" + text.replace("'", "'\\''") + "'"

    /// The command line of a Gradle 'task' with the project 'properties', quoted for a POSIX shell
    fun command( task: String, properties: Map<String, String> ) = "./gradlew $task" + properties.entries.joinToString("") {
        val arg = if (it.value.isEmpty()) "-P${it.key}" else "-P${it.key}=${it.value}"
        " " + if (arg.all { c -> c.isLetterOrDigit() || c in "-_.=/,:" }) arg else quote(arg)
    }
}
