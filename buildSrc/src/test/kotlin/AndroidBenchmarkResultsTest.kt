import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AndroidBenchmarkResultsTest {
    @TempDir
    lateinit var dir: File

    private fun test( impl: String, type: String, medianNs: Double ) = """
        {"name": "time[benchmark=Blur.mean,impl=$impl,threads=1,type=$type]",
         "params": {}, "className": "org.boofcpp.benchmark.android.AndroidBenchmarks",
         "metrics": {"timeNs": {"minimum": 1.0, "maximum": 9.0e9, "median": $medianNs, "runs": [$medianNs]}}}"""

    /// Writes AndroidX's results of 'tests' and the metadata of java and strict in 'name', as the device does
    private fun device( name: String, sha: String, elapsed: String, vararg tests: String ): File {
        val device = File(dir, "$name/releaseAndroidTest/connected/Pixel 7 - 14")
        device.mkdirs()
        File(device, "org.boofcpp.benchmark.android.test-benchmarkData.json").writeText(
            """{"context": {}, "benchmarks": [${tests.joinToString()}]}""")
        for (impl in listOf("java", "strict"))
            File(device, "$impl.metadata.json").writeText("""{"implementation": "$impl", "date": "$name",
                "elapsed": "$elapsed", "cores": 8, "boofcv": {"sha": "$sha"},
                "hooks": {"org.boofcpp.benchmark.blur.BlurBenchmark.mean": "boofcv.Hooks.mean"}}""")
        return File(dir, name)
    }

    /// Each implementation's results are saved in JMH's format, in milliseconds, with the device's metadata, so
    /// benchmarkReport reads them
    @Test fun save() {
        val data = device("first", "a1", "5s", test("java", "U8", 6.0e6), test("strict", "U8", 2.0e6))
        val results = File(dir, "results")

        assertEquals(listOf("java", "strict"), AndroidBenchmarkResults.save(data, results, false))
        assertTrue(File(results, "strict.metadata.json").exists())
        assertTrue(File(results, "strict.json").readText().contains("org.boofcpp.benchmark.blur.BlurBenchmark.mean"))
        val lines = BenchmarkReport.render(results).lines()
        assertTrue(lines.contains("| mean | 1 | U8 | 6.00 | 2.00 | 3.00x |"), lines.joinToString("\n"))
    }

    /// The names of saved results are the names of the tests that measured them, which a resumed run skips
    @Test fun finished() {
        val results = File(dir, "results")
        AndroidBenchmarkResults.save(device("first", "a1", "5s", test("java", "U8", 6.0e6)), results, false)
        File(results, "java.json").writeText(File(results, "java.json").readText()
            .replace("\"type\": \"U8\"", "\"type\": \"U8\", \"border\": \"true\""))

        assertEquals(listOf("benchmark=Blur.mean,impl=java,threads=1,border=true,type=U8"),
            AndroidBenchmarkResults.finished(results))
    }

    /// Resumed results are added to the saved ones and replace those of the same test. The metadata keeps the start of
    /// the first run and adds up the elapsed times
    @Test fun resume() {
        val results = File(dir, "results")
        AndroidBenchmarkResults.save(device("first", "a1", "1m 05s",
            test("java", "U8", 6.0e6), test("java", "F32", 9.0e6)), results, false)
        AndroidBenchmarkResults.save(device("second", "a1", "1h 00m 01s",
            test("java", "F32", 8.0e6), test("java", "U16", 7.0e6)), results, true)

        assertEquals(listOf("benchmark=Blur.mean,impl=java,threads=1,type=U8",
            "benchmark=Blur.mean,impl=java,threads=1,type=F32", "benchmark=Blur.mean,impl=java,threads=1,type=U16"),
            AndroidBenchmarkResults.finished(results))
        val json = File(results, "java.json").readText()
        assertTrue(json.contains("8.0") && !json.contains("9.0"), json)
        val metadata = File(results, "java.metadata.json").readText()
        assertTrue(metadata.contains("\"date\":\"first\"") && metadata.contains("\"elapsed\":\"1h 01m 06s\""),
            metadata)
    }

    /// Results of another build aren't added to the saved ones
    @Test fun resumeOtherBuild() {
        val results = File(dir, "results")
        AndroidBenchmarkResults.save(device("first", "a1", "5s", test("java", "U8", 6.0e6)), results, false)
        val other = device("second", "b2", "5s", test("java", "F32", 8.0e6))

        assertThrows(GradleException::class.java) { AndroidBenchmarkResults.save(other, results, true) }
        assertTrue(!File(results, "java.json").readText().contains("F32"))
    }
}
