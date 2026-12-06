import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AndroidBenchmarkResultsTest {
    @TempDir
    lateinit var dir: File

    private fun test( impl: String, medianNs: Double ) = """
        {"name": "time[benchmark=Blur.mean,impl=$impl,threads=1,type=U8]",
         "params": {}, "className": "org.boofcpp.benchmark.android.AndroidBenchmarks",
         "metrics": {"timeNs": {"minimum": 1.0, "maximum": 9.0e9, "median": $medianNs, "runs": [$medianNs]}}}"""

    /// Each implementation's results are saved in JMH's format, in milliseconds, with the device's metadata, so
    /// benchmarkReport reads them
    @Test fun save() {
        val device = File(dir, "data/releaseAndroidTest/connected/Pixel 7 - 14")
        device.mkdirs()
        File(device, "org.boofcpp.benchmark.android.test-benchmarkData.json").writeText(
            """{"context": {}, "benchmarks": [${test("java", 6.0e6)}, ${test("strict", 2.0e6)}]}""")
        for (impl in listOf("java", "strict"))
            File(device, "$impl.metadata.json").writeText("""{"implementation": "$impl", "cores": 8,
                "hooks": {"org.boofcpp.benchmark.blur.BlurBenchmark.mean": "boofcv.Hooks.mean"}}""")
        val results = File(dir, "results")

        assertEquals(listOf("java", "strict"), AndroidBenchmarkResults.save(File(dir, "data"), results))
        assertTrue(File(results, "strict.metadata.json").exists())
        assertTrue(File(results, "strict.json").readText().contains("org.boofcpp.benchmark.blur.BlurBenchmark.mean"))
        val lines = BenchmarkReport.render(results).lines()
        assertTrue(lines.contains("| mean | 1 | U8 | 6.00 | 2.00 | 3.00x |"), lines.joinToString("\n"))
    }
}
