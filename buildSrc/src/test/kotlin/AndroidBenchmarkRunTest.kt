import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AndroidBenchmarkRunTest {
    @TempDir
    lateinit var dir: File

    private fun started( test: String ) = """
        INSTRUMENTATION_STATUS: class=org.boofcpp.benchmark.android.AndroidBenchmarks
        INSTRUMENTATION_STATUS: current=1
        INSTRUMENTATION_STATUS: id=AndroidJUnitRunner
        INSTRUMENTATION_STATUS: numtests=2
        INSTRUMENTATION_STATUS: stream=
        INSTRUMENTATION_STATUS: test=$test
        INSTRUMENTATION_STATUS_CODE: 1
        INSTRUMENTATION_STATUS: android.studio.display.benchmark=   33,504,517   ns    AndroidBenchmarks.$test
        INSTRUMENTATION_STATUS_CODE: 2"""

    private val passed = """
        INSTRUMENTATION_STATUS: class=org.boofcpp.benchmark.android.AndroidBenchmarks
        INSTRUMENTATION_STATUS: numtests=2
        INSTRUMENTATION_STATUS: stream=.
        INSTRUMENTATION_STATUS: test=time[a]
        INSTRUMENTATION_STATUS_CODE: 0"""

    private val failed = """
        INSTRUMENTATION_STATUS: class=org.boofcpp.benchmark.android.AndroidBenchmarks
        INSTRUMENTATION_STATUS: numtests=2
        INSTRUMENTATION_STATUS: stack=java.lang.IllegalStateException: Failed to stop perfetto
        	at androidx.benchmark.Shell.killProcessesAndWait(Shell.kt:607)
        INSTRUMENTATION_STATUS: stream=
        Error in time[b](org.boofcpp.benchmark.android.AndroidBenchmarks):
        java.lang.IllegalStateException: Failed to stop perfetto
        INSTRUMENTATION_STATUS: test=time[b]
        INSTRUMENTATION_STATUS_CODE: -2"""

    private fun read( text: String ): Pair<InstrumentationOutput, List<String>> {
        val logged = ArrayList<String>()
        val output = InstrumentationOutput { logged.add(it) }
        text.lines().map { it.trimStart() }.filter { it.isNotEmpty() }.forEach { output.line(it) }
        output.finish()
        return output to logged
    }

    /// Each finished test is logged with its progress, and failed ones with the cause
    @Test fun instrumentationOutput() {
        val (output, logged) = read(started("time[a]") + passed + started("time[b]") + failed + """
            INSTRUMENTATION_RESULT: stream=

            Time: 12.3
            FAILURES!!!
            Tests run: 2,  Failures: 1

            INSTRUMENTATION_CODE: -1""")

        assertTrue(output.completed)
        assertEquals(2, output.total)
        assertEquals(listOf("time[b]" to "java.lang.IllegalStateException: Failed to stop perfetto"), output.failures)
        assertEquals(2, logged.size)
        assertTrue(logged[0].startsWith("1/2 time[a] "), logged[0])
        assertTrue(logged[1].startsWith("2/2 time[b] ") && logged[1].endsWith("FAILED: " +
            "java.lang.IllegalStateException: Failed to stop perfetto"), logged[1])
        assertTrue(output.summary().startsWith("1 of 2 tests passed. 1 failed"), output.summary())
    }

    /// A crash stops the run before its last test
    @Test fun instrumentationCrash() {
        val (output, _) = read(started("time[a]") + passed + started("time[b]") + """
            INSTRUMENTATION_RESULT: shortMsg=Process crashed.
            INSTRUMENTATION_CODE: 0""")

        assertFalse(output.completed)
        assertEquals("shortMsg=Process crashed.", output.result)
    }

    /// Results whose test isn't among the saved ones are unsaved
    @Test fun unsaved() {
        File(dir, "org.boofcpp.benchmark.android.test-benchmarkData.json").writeText("""{"benchmarks": [
            {"name": "time[benchmark=Blur.mean,impl=java,threads=1,type=U8]"},
            {"name": "time[benchmark=Blur.mean,impl=java,threads=1,type=F32]"}]}""")

        assertEquals(listOf("benchmark=Blur.mean,impl=java,threads=1,type=F32"),
            AndroidBenchmarkRun.unsaved(dir, listOf("benchmark=Blur.mean,impl=java,threads=1,type=U8")))
        assertEquals(listOf<String>(), AndroidBenchmarkRun.unsaved(File(dir, "missing"), listOf()))
    }

    /// Arguments the shell would change are quoted
    @Test fun command() {
        assertEquals("./gradlew :a:run -Pprofile=pixel -Pdiscard '-Pregex=Blur\\.mean,'",
            AndroidBenchmarkRun.command(":a:run", linkedMapOf("profile" to "pixel", "discard" to "",
                "regex" to "Blur\\.mean,")))
        assertEquals("'it'\\''s'", AndroidBenchmarkRun.quote("it's"))
    }

    /// An adb whose device storage is the directory 'sdcard', which logs each command to 'commands'
    private fun fakeAdb(): File {
        val adb = File(dir, "adb")
        adb.writeText("""
            #!/bin/bash
            root="${dir.absolutePath}"
            echo "${'$'}*" >> "${'$'}root/commands"
            if [ "${'$'}1" = shell ]; then
                shift
                cmd="${'$'}{*//\/sdcard/${'$'}root/sdcard}"
                case "${'$'}cmd" in am*) exit 0;; esac
                bash -c "${'$'}cmd"
            elif [ "${'$'}1" = pull ]; then
                cp -r "${'$'}{2/\/sdcard/${'$'}root/sdcard}" "${'$'}3"
            elif [ "${'$'}1" = push ]; then
                mkdir -p "${'$'}root/data/local/tmp"
                cp "${'$'}2" "${'$'}root${'$'}3"
            fi
            """.trimIndent() + "\n")
        adb.setExecutable(true)
        return adb
    }

    /// The device's results are copied, replacing the local copy, and stay on the device until cleared. Files are pushed
    /// into its temporary directory
    @Test fun device() {
        val device = AndroidDevice(fakeAdb(), "org.test")
        val local = File(dir, "local")
        assertFalse(device.pull(local))

        val onDevice = File(dir, "sdcard/Android/media/org.test/additional_test_output")
        onDevice.mkdirs()
        File(onDevice, "java.metadata.json").writeText("{}")
        File(local, "old").mkdirs()
        assertTrue(device.pull(local))
        assertEquals(listOf("java.metadata.json"), local.list()!!.toList())
        assertEquals(listOf("java.metadata.json"), device.files())

        device.clear()
        assertEquals(listOf<String>(), device.files())
        assertTrue(onDevice.isDirectory)
        assertEquals(listOf("java.metadata.json"), local.list()!!.toList())

        val skipped = File(dir, "skipped.txt")
        skipped.writeText("a\n")
        assertEquals("/data/local/tmp/skipped.txt", device.push(skipped))
        assertEquals("a\n", File(dir, "data/local/tmp/skipped.txt").readText())

        device.instrument("Runner", linkedMapOf("tests_regex" to "Blur\\.mean,")) {}
        assertTrue(File(dir, "commands").readLines().last()
            .endsWith("am instrument -w -r -e 'tests_regex' 'Blur\\.mean,' org.test/Runner"))
    }
}
