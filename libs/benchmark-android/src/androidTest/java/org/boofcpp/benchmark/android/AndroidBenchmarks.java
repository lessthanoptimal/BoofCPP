package org.boofcpp.benchmark.android;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import androidx.benchmark.Outputs;
import androidx.benchmark.junit4.BenchmarkRule;
import androidx.benchmark.junit4.BenchmarkRuleKt;
import boofcv.android.ConvertBitmap;
import boofcv.struct.image.GrayU8;
import org.boofcpp.benchmark.BenchmarkRunner;
import org.boofcpp.benchmark.Hook;
import org.boofcpp.benchmark.Images;
import org.boofcpp.benchmark.Implementation;
import org.boofcpp.benchmark.ImplementationBenchmark;
import org.boofcpp.benchmark.OpState;
import org.boofcpp.benchmark.RunMetadata;
import org.boofcpp.benchmark.blur.BlurBenchmark;
import org.boofcpp.benchmark.census.CensusTransformBenchmark;
import org.boofcpp.benchmark.contour.ContourBenchmark;
import org.boofcpp.benchmark.convolve.ConvolveBenchmark;
import org.boofcpp.benchmark.convolve.ConvolveNormalizedBenchmark;
import org.boofcpp.benchmark.derivative.GradientBenchmark;
import org.boofcpp.benchmark.disparity.DisparityBlockMatchBenchmark;
import org.boofcpp.benchmark.feature.NonMaxBenchmark;
import org.boofcpp.benchmark.misc.AverageDownSampleBenchmark;
import org.boofcpp.benchmark.misc.AverageDownSampleGeneralBenchmark;
import org.boofcpp.benchmark.threshold.ThresholdingBenchmark;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Param;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import kotlin.Unit;

/// Times the ops of the JMH benchmarks in [#BENCHMARKS] with AndroidX Microbenchmark, the way [BenchmarkRunner] runs
/// them: once for BoofCV's Java code and each variant that hooks the op, with each thread count of
/// [BenchmarkRunner#defaultThreads] and each combination of the other `@Param`s, the benchmark's and those of the
/// `@State` arguments of its method. A test's name has the benchmark method, see [#shortName], and the parameters,
/// e.g. `time[benchmark=Blur.mean,impl=strict,threads=1,type=U8]`, which androidBenchmarkResults reads from AndroidX's
/// results. Names are short because AndroidX names files after them, at most 200 characters. Each implementation's
/// `<impl>.metadata.json` is written next to them after each test, so a stopped run keeps it
@RunWith(Parameterized.class)
public class AndroidBenchmarks {
    /// Benchmarks whose ops are timed. Their ops are created by [ImplementationBenchmark#setup(String)] or by the
    /// [OpState] arguments of their methods
    static final List<Class<? extends ImplementationBenchmark>> BENCHMARKS = List.of(
            AverageDownSampleBenchmark.class, AverageDownSampleGeneralBenchmark.class, BlurBenchmark.class,
            CensusTransformBenchmark.class, ContourBenchmark.class, ConvolveBenchmark.class,
            ConvolveNormalizedBenchmark.class, DisparityBlockMatchBenchmark.class, GradientBenchmark.class,
            NonMaxBenchmark.class, ThresholdingBenchmark.class);

    static final long START = System.currentTimeMillis();

    /// Implementations that were timed
    static final Set<Implementation> timed = new LinkedHashSet<>();

    @Rule public BenchmarkRule rule = new BenchmarkRule();

    @Parameterized.Parameter public String name;

    @Parameterized.Parameters(name = "{0}")
    public static List<String> cases() throws Exception {
        String[] threads = BenchmarkRunner.defaultThreads(Runtime.getRuntime().availableProcessors());
        List<String> cases = new ArrayList<>();
        for (Class<? extends ImplementationBenchmark> type : BENCHMARKS) {
            for (Method method : benchmarkMethods(type)) {
                Map<String, String[]> params = otherParams(type);
                for (Class<?> state : method.getParameterTypes())
                    params.putAll(otherParams(state));
                List<String> others = combinations(params);
                String benchmark = type.getName() + "." + method.getName();
                for (Implementation implementation : BenchmarkRunner.implementationsOf(benchmark)) {
                    for (String count : threads) {
                        for (String other : others) {
                            cases.add("benchmark=" + shortName(type, method.getName()) + ",impl=" +
                                    implementation + ",threads=" + count + other);
                        }
                    }
                }
            }
        }
        return cases;
    }

    @Test public void time() throws Exception {
        if (Images.testGray == null)
            Images.testGray = loadTestImage();
        Map<String, String> params = parse(name);
        String benchmark = params.remove("benchmark");
        int split = benchmark.lastIndexOf('.');
        Class<?> type = benchmarkClass(benchmark.substring(0, split));
        String op = benchmark.substring(split + 1);

        Method method = benchmarkMethod(type, op);
        var instance = (ImplementationBenchmark)type.getConstructor().newInstance();
        Object[] states = new Object[method.getParameterCount()];
        for (int i = 0; i < states.length; i++)
            states[i] = method.getParameterTypes()[i].getConstructor().newInstance();
        for (Map.Entry<String, String> e : params.entrySet())
            setParam(e.getKey(), e.getValue(), instance, states);
        instance.setup(op);
        for (Object state : states)
            ((OpState)state).setup(instance, op);
        timed.add(Implementation.valueOf(instance.impl));

        // measureRepeated, not BenchmarkState.keepRunning(), which fails when AndroidX pauses for thermal throttling
        BenchmarkRuleKt.measureRepeated(rule, scope -> {
            try {
                method.invoke(instance, states);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
            return Unit.INSTANCE;
        });
        writeMetadata();
    }

    /// Writes the metadata of each implementation that was timed
    static void writeMetadata() throws Exception {
        Map<String, Hook> hooks = new LinkedHashMap<>();
        for (Class<? extends ImplementationBenchmark> type : BENCHMARKS) {
            for (Method method : benchmarkMethods(type)) {
                String benchmark = type.getName() + "." + method.getName();
                hooks.put(benchmark, BenchmarkRunner.hookAnnotation(benchmark));
            }
        }
        File directory = Outputs.INSTANCE.getOutputDirectory();
        for (Implementation implementation : timed) {
            String json = RunMetadata.toJson(RunMetadata.of(implementation, hooks, START)) + "\n";
            Files.write(new File(directory, implementation + ".metadata.json").toPath(),
                    json.getBytes(StandardCharsets.UTF_8));
        }
    }

    /// The name of a benchmark method in a test's name: its class's simple name without "Benchmark", e.g. `Blur.mean`
    static String shortName( Class<?> type, String op ) {
        String name = type.getSimpleName();
        if (name.endsWith("Benchmark"))
            name = name.substring(0, name.length() - "Benchmark".length());
        return name + "." + op;
    }

    /// The class in [#BENCHMARKS] that 'name', the class part of [#shortName], is of
    static Class<?> benchmarkClass( String name ) {
        for (Class<?> type : BENCHMARKS) {
            if (shortName(type, "").equals(name + "."))
                return type;
        }
        throw new IllegalArgumentException("No benchmark " + name);
    }

    /// The test image, a resource of the test APK
    static GrayU8 loadTestImage() throws IOException {
        try (InputStream input = AndroidBenchmarks.class.getResourceAsStream("/test_image.jpg")) {
            Bitmap bitmap = BitmapFactory.decodeStream(input);
            GrayU8 gray = ConvertBitmap.bitmapToGray(bitmap, (GrayU8)null, null);
            bitmap.recycle();
            return gray;
        }
    }

    /// Sets the `@Param` field 'name' of the benchmark or of the state that has it
    static void setParam( String name, String value, Object benchmark, Object[] states ) throws Exception {
        List<Object> owners = new ArrayList<>();
        owners.add(benchmark);
        owners.addAll(Arrays.asList(states));
        for (Object owner : owners) {
            Field field;
            try {
                field = owner.getClass().getField(name);
            } catch (NoSuchFieldException e) {
                continue;
            }
            if (field.getType() == int.class)
                field.setInt(owner, Integer.parseInt(value));
            else if (field.getType() == boolean.class)
                field.setBoolean(owner, Boolean.parseBoolean(value));
            else
                field.set(owner, value);
            return;
        }
        throw new IllegalArgumentException("No @Param " + name);
    }

    /// The `@Benchmark` method named 'op'
    static Method benchmarkMethod( Class<?> type, String op ) {
        for (Method method : benchmarkMethods(type)) {
            if (method.getName().equals(op))
                return method;
        }
        throw new IllegalArgumentException(type.getName() + " has no benchmark " + op);
    }

    /// The `@Benchmark` methods, sorted by name
    static List<Method> benchmarkMethods( Class<?> type ) {
        List<Method> found = new ArrayList<>();
        for (Method method : type.getMethods()) {
            if (method.isAnnotationPresent(Benchmark.class))
                found.add(method);
        }
        found.sort(Comparator.comparing(Method::getName));
        return found;
    }

    /// Values of each `@Param` other than impl and threads, sorted by name
    static Map<String, String[]> otherParams( Class<?> type ) {
        Map<String, String[]> found = new TreeMap<>();
        for (Field field : type.getFields()) {
            Param param = field.getAnnotation(Param.class);
            if (param != null && !field.getName().equals("impl") && !field.getName().equals("threads"))
                found.put(field.getName(), param.value());
        }
        return found;
    }

    /// Every combination of the values, each as `,name=value` for each parameter
    static List<String> combinations( Map<String, String[]> params ) {
        List<String> found = List.of("");
        for (Map.Entry<String, String[]> e : params.entrySet()) {
            List<String> next = new ArrayList<>();
            for (String prefix : found) {
                for (String value : e.getValue())
                    next.add(prefix + "," + e.getKey() + "=" + value);
            }
            found = next;
        }
        return found;
    }

    /// The `name=value` pairs of a test's name, in order
    static Map<String, String> parse( String name ) {
        Map<String, String> found = new LinkedHashMap<>();
        for (String pair : name.split(",")) {
            int split = pair.indexOf('=');
            found.put(pair.substring(0, split), pair.substring(split + 1));
        }
        return found;
    }
}
