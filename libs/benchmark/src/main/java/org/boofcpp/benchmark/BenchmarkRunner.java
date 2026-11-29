package org.boofcpp.benchmark;

import boofcv.BoofVersion;
import org.boofcpp.BoofCPPStrict;
import org.boofcpp.BoofCPPVersion;
import org.boofcpp.fast.BoofCPPFast;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.results.format.ResultFormatFactory;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.BenchmarkList;
import org.openjdk.jmh.runner.BenchmarkListEntry;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.format.OutputFormat;
import org.openjdk.jmh.runner.format.OutputFormatFactory;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.runner.options.TimeValue;
import org.openjdk.jmh.runner.options.VerboseMode;

import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/// Runs each benchmarked op once for every implementation that has it: BoofCV's Java code always, and a variant only
/// if registering it changes the op's [Hook] field from that of its base implementation. Each implementation's results
/// are written to `<impl>.json` in JMH's format, with `<impl>.metadata.json`, see [RunMetadata].
///
/// Run by benchmarkRun, which passes each `-P<name>=<value>` as `--<name> <value>`, and the results and saved
/// directories as `--out <dir>` and `--save <dir>`. [#USAGE] lists the options, which `-Phelp` prints
public class BenchmarkRunner {
    static final String USAGE = String.join("\n",
            "Options of benchmarkRun, as -P<name>=<value>:",
            "  -Pinclude=<regex>          Only the benchmarks that match. Without it, every op runs",
            "  -Pimpl=<names>             Only these implementations, separated by commas. Without it, every one",
            "                             that runs on this machine",
            "  -Pthreads=<counts>         Thread counts, separated by commas. Default 1, half the cores and every core",
            "  -Pprogress=<minutes>       Prints the elapsed time, trials done and time left after the first trial",
            "                             to end once this long has passed since the last print. Default 5",
            "  -Pquick                    One short measurement without warmup, to check that the benchmarks run",
            "  -Psave                     Also saves each implementation that ran in results/benchmark/<profile>,",
            "                             replacing the saved ones. Only a run of every op without -Pquick",
            "  -Pprofile=<name>           Name of the saved results, e.g. the machine's. Default the platform, e.g.",
            "                             linux-x86_64",
            "  -PrequireSameCommit=false  Runs even if a native library is from another git commit than the Java code",
            "  -Phelp                     Prints this",
            "Results are written to libs/benchmark/build/reports/benchmark. At the end it prints the total time");

    public static void main( String[] args ) throws Exception {
        Map<String, String> options = parse(args);
        if (options.containsKey("help")) {
            System.out.println(USAGE);
            return;
        }
        File out = new File(options.getOrDefault("out", "."));
        String include = options.get("include");
        File save = options.containsKey("save") ? new File(options.get("save")) : null;
        boolean quick = Boolean.parseBoolean(options.getOrDefault("quick", "false"));
        boolean requireSameCommit = Boolean.parseBoolean(options.getOrDefault("requireSameCommit", "true"));
        if (save != null && include != null)
            throw new IllegalArgumentException("Only a run of every op can be saved, so --save can't have --include");
        if (save != null && quick)
            throw new IllegalArgumentException("A quick run can't be saved");
        double progressMinutes = Double.parseDouble(options.getOrDefault("progress", "5"));
        List<Implementation> requested = requested(options.get("impl"));
        String[] threads = threads(options.get("threads"));
        // Before any hooks are registered, which checks it too. The forks get it as a system property
        System.setProperty(Implementation.REQUIRE_SAME_COMMIT, String.valueOf(requireSameCommit));
        if (requireSameCommit) {
            for (Implementation implementation : requested) {
                if (implementation != Implementation.java && !buildInfo(implementation).contains("git " +
                        BoofCPPVersion.GIT_SHA))
                    throw new IllegalStateException(implementation + "'s native library was built from another " +
                            "commit than the Java code. Rebuild it with CMake, or run with -PrequireSameCommit=false");
            }
        }

        OutputFormat format = OutputFormatFactory.createFormatInstance(System.out, VerboseMode.NORMAL);
        List<BenchmarkListEntry> entries = new ArrayList<>(BenchmarkList.defaultList()
                .find(format, List.of(include == null ? ".*" : include), List.of()));
        // Which implementations run each op, and how many runs that is
        List<List<String>> implementationsOf = new ArrayList<>();
        int runs = 0;
        for (BenchmarkListEntry entry : entries) {
            List<String> implementations = new ArrayList<>();
            for (Implementation i : implementationsOf(entry.getUsername())) {
                if (requested.contains(i))
                    implementations.add(i.name());
            }
            implementationsOf.add(implementations);
            runs += implementations.size()*threads.length*otherParamCombinations(entry);
        }
        long start = System.currentTimeMillis();
        System.out.println("# Started " +
                ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")));
        System.out.println("# BoofCPP " + BoofCPPVersion.VERSION + " " + BoofCPPVersion.GIT_SHA +
                (BoofCPPVersion.DIRTY != 0 ? " (dirty: built with uncommitted changes)" : "") +
                ", branch " + BoofCPPVersion.GIT_BRANCH);
        for (Implementation implementation : requested) {
            if (implementation == Implementation.java)
                continue;
            String build = buildInfo(implementation);
            System.out.println("# " + implementation + " native: " + build);
            if (!build.contains("git " + BoofCPPVersion.GIT_SHA))
                System.out.println("# WARNING: " + implementation + "'s native library was built from another commit " +
                        "than the Java code");
        }
        System.out.println("# BoofCV " + BoofVersion.VERSION + " " + BoofVersion.GIT_SHA +
                (BoofVersion.DIRTY != 0 ? " (dirty)" : ""));
        System.out.println("# " + entries.size() + " ops, " + runs + " runs, threads " + String.join(",", threads));
        var progress = new TrialProgress(runs, (long)(progressMinutes*60_000), start);

        List<RunResult> results = new ArrayList<>();
        Map<String, Hook> hooks = new LinkedHashMap<>();
        for (int index = 0; index < entries.size(); index++) {
            String name = entries.get(index).getUsername();
            List<String> implementations = implementationsOf.get(index);
            System.out.printf("# Op %d of %d, %s elapsed: %s %s%n", index + 1, entries.size(),
                    TrialProgress.duration(System.currentTimeMillis() - start), name, implementations);
            hooks.put(name, hookAnnotation(name));
            if (implementations.isEmpty())
                continue;
            var jmh = new OptionsBuilder()
                    .include("^" + Pattern.quote(name) + "$")
                    .jvmArgsAppend("-D" + Implementation.REQUIRE_SAME_COMMIT + "=" + requireSameCommit)
                    .param("impl", implementations.toArray(new String[0]))
                    .param("threads", threads);
            if (quick)
                jmh.warmupIterations(0).measurementIterations(1).measurementTime(TimeValue.milliseconds(100));
            results.addAll(new Runner(jmh.build(), progress.wrap(format)).run());
        }
        System.out.println("# Total time " + TrialProgress.duration(System.currentTimeMillis() - start));

        out.mkdirs();
        if (save != null)
            save.mkdirs();
        for (Implementation implementation : requested) {
            List<RunResult> own = new ArrayList<>();
            for (RunResult r : results) {
                if (r.getParams().getParam("impl").equals(implementation.name()))
                    own.add(r);
            }
            if (own.isEmpty())
                continue;
            File resultFile = new File(out, implementation + ".json");
            File metadataFile = new File(out, implementation + ".metadata.json");
            try (var stream = new PrintStream(resultFile, StandardCharsets.UTF_8)) {
                ResultFormatFactory.getInstance(ResultFormatType.JSON, stream).writeOut(own);
            }
            Files.writeString(metadataFile.toPath(), RunMetadata.toJson(RunMetadata.of(implementation, hooks, start)) + "\n");
            System.out.println("Wrote " + resultFile.getAbsolutePath());
            if (save != null) {
                copy(resultFile, save);
                copy(metadataFile, save);
                System.out.println("Saved " + implementation + " in " + save.getAbsolutePath());
            }
        }
    }

    private static void copy( File file, File directory ) throws IOException {
        Files.copy(file.toPath(), new File(directory, file.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    /// The native library's build info of a native implementation
    static String buildInfo( Implementation implementation ) {
        return implementation == Implementation.strict ? BoofCPPStrict.nativeBuildInfo() :
                BoofCPPFast.nativeBuildInfo();
    }

    /// Number of combinations of the op's parameters other than impl and threads
    static int otherParamCombinations( BenchmarkListEntry entry ) {
        int combinations = 1;
        Map<String, String[]> params = entry.getParams().orElse(Map.of());
        for (Map.Entry<String, String[]> e : params.entrySet()) {
            if (!e.getKey().equals("impl") && !e.getKey().equals("threads"))
                combinations *= e.getValue().length;
        }
        return combinations;
    }

    /// `--name value` pairs
    static Map<String, String> parse( String[] args ) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i += 2) {
            if (!args[i].startsWith("--") || i + 1 == args.length)
                throw new IllegalArgumentException("Expected --name value, found " + args[i]);
            options.put(args[i].substring(2), args[i + 1]);
        }
        return options;
    }

    /// The thread counts in 'counts', separated by commas, or if it's null [#defaultThreads] of the cores the JVM sees
    static String[] threads( String counts ) {
        if (counts != null)
            return counts.split(",");
        return defaultThreads(Runtime.getRuntime().availableProcessors());
    }

    /// 1, half the cores and every core, without repeats
    static String[] defaultThreads( int cores ) {
        var counts = new LinkedHashSet<String>();
        for (int count : new int[]{1, Math.max(1, cores/2), cores})
            counts.add(String.valueOf(count));
        return counts.toArray(new String[0]);
    }

    /// The implementations named in 'names', separated by commas, or every supported one if it's null. Throws if one
    /// is unknown or doesn't run here
    static List<Implementation> requested( String names ) {
        List<Implementation> found = new ArrayList<>();
        if (names == null) {
            for (Implementation i : Implementation.values()) {
                if (i.isSupported())
                    found.add(i);
            }
            return found;
        }
        for (String name : names.split(",")) {
            Implementation i = Implementation.valueOf(name.trim());
            if (!i.isSupported())
                throw new IllegalArgumentException(name + " doesn't run on this machine");
            found.add(i);
        }
        return found;
    }

    static Hook hookAnnotation( String benchmark ) throws Exception {
        int split = benchmark.lastIndexOf('.');
        String name = benchmark.substring(split + 1);
        // A benchmark method can take its own @State as an argument
        for (Method method : Class.forName(benchmark.substring(0, split)).getMethods()) {
            if (method.getName().equals(name) && method.isAnnotationPresent(Hook.class))
                return method.getAnnotation(Hook.class);
        }
        throw new IllegalArgumentException(benchmark + " has no @Hook");
    }

    /// Implementations that have the op, e.g. "org.boofcpp.benchmark.threshold.ThresholdingBenchmark.global_otsu"
    static List<Implementation> implementationsOf( String benchmark ) throws Exception {
        Hook hook = hookAnnotation(benchmark);
        Field field = hook.type().getField(hook.field());
        List<Implementation> found = new ArrayList<>();
        for (Implementation implementation : Implementation.values()) {
            if (!implementation.isSupported())
                continue;
            if (implementation.base == null) {
                found.add(implementation);
                continue;
            }
            implementation.base.register();
            Object before = field.get(null);
            implementation.registerOwn();
            if (field.get(null) != before)
                found.add(implementation);
        }
        Implementation.java.register();
        return found;
    }
}
