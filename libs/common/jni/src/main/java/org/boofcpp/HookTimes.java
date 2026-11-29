package org.boofcpp;

import boofcv.BoofVersion;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/// Saved benchmark times of each hook, which [HookSelector] decides from. benchmarkReport writes them to
/// `results/benchmark/<profile>.hooks.csv`. Each line is a comment starting with `#`, or one of
///
///     library,<implementation>,<key>,<value>
///     key,<hook field>,<parameter names>
///     time,<hook field>,<op>,<parameters>,<threads>,<implementation>,<milliseconds per op>
///
/// e.g.
///
///     library,strict,boofcpp_sha,febd523...
///     key,boofcv.factory.disparity.BOverrideStereoDisparity.opCreateBlockMatch,error
///     time,boofcv.alg.filter.blur.BOverrideBlurImageOps.mean,Blur.mean,type=U8,1,strict,2.60
///
/// A library's value is the rest of the line, so it can have commas. A hook's key parameters are space-separated.
/// 'parameters' are the op's other settings, e.g. `type=U8 radius=5`, where `type=*` is every image type
public class HookTimes {
    /// Metadata of each implementation, e.g. java, strict or fast: platform, cores, boofcv_sha, boofcpp_sha, and the
    /// build information of each native library it used, e.g. `native.strict`
    public final Map<String, Map<String, String>> metadata = new HashMap<>();

    /// Key parameters of each hook that has them, e.g. "error"
    public final Map<String, List<String>> keys = new HashMap<>();

    public final List<Time> times = new ArrayList<>();

    /// The time of one op through one implementation
    public static class Time {
        /// The hook field, e.g. boofcv.alg.filter.blur.BOverrideBlurImageOps.mean
        public final String hook;
        public final String op;
        public final String params;
        public final int threads;
        public final String impl;
        public final double milliseconds;

        public Time( String hook, String op, String params, int threads, String impl, double milliseconds ) {
            this.hook = hook;
            this.op = op;
            this.params = params;
            this.threads = threads;
            this.impl = impl;
            this.milliseconds = milliseconds;
        }
    }

    public static HookTimes load( File file ) throws IOException {
        try (InputStream input = Files.newInputStream(file.toPath())) {
            return load(input);
        }
    }

    public static HookTimes load( InputStream input ) throws IOException {
        var found = new HookTimes();
        var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        int number = 0;
        for (String line; (line = reader.readLine()) != null; ) {
            number++;
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#"))
                continue;
            try {
                if (line.startsWith("library,")) {
                    String[] f = line.split(",", 4);
                    found.metadata.computeIfAbsent(f[1], k -> new HashMap<>()).put(f[2], f[3]);
                } else if (line.startsWith("key,")) {
                    String[] f = line.split(",", -1);
                    if (f.length != 3)
                        throw new IllegalArgumentException("expected 3 fields");
                    found.keys.put(f[1], List.of(f[2].split(" ")));
                } else if (line.startsWith("time,")) {
                    String[] f = line.split(",", -1);
                    if (f.length != 7)
                        throw new IllegalArgumentException("expected 7 fields");
                    found.times.add(new Time(f[1], f[2], f[3], Integer.parseInt(f[4]), f[5],
                            Double.parseDouble(f[6])));
                } else {
                    throw new IllegalArgumentException("unknown line type");
                }
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("Line " + number + " of the hook times: " + e.getMessage() +
                        ": " + line, e);
            }
        }
        return found;
    }

    /// What differs between the machine and builds the times were measured with and this one, for BoofCV's Java code
    /// and 'libraries'. Empty if nothing does
    public List<String> mismatches( HookLibrary... libraries ) {
        List<String> found = new ArrayList<>();
        check(found, "java", "boofcv_sha", BoofVersion.GIT_SHA);
        for (HookLibrary library : libraries) {
            check(found, library.name, "boofcpp_sha", BoofCPPVersion.GIT_SHA);
            check(found, library.name, "native." + library.name, library.buildInfo.get());
        }
        return found;
    }

    private void check( List<String> found, String impl, String key, String expected ) {
        Map<String, String> m = metadata.get(impl);
        if (m == null) {
            if (!found.contains("no metadata for " + impl))
                found.add("no metadata for " + impl);
            return;
        }
        String platform = differs(impl, "platform", m.get("platform"), MachineInfo.platform());
        if (platform != null && !found.contains(platform))
            found.add(platform);
        String issue = differs(impl, key, m.get(key), expected);
        if (issue != null)
            found.add(issue);
    }

    private static String differs( String impl, String key, String saved, String expected ) {
        return Objects.equals(saved, expected) ? null :
                impl + " " + key + " is '" + saved + "' in the hook times, '" + expected + "' here";
    }
}
