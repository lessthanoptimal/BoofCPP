package org.boofcpp.benchmark;

import boofcv.BoofVersion;
import org.boofcpp.BoofCPPStrict;
import org.boofcpp.BoofCPPVersion;
import org.boofcpp.MachineInfo;
import org.boofcpp.fast.BoofCPPFast;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/// What an implementation's saved results were measured with: when, on which machine and JDK, and with which builds of
/// BoofCV and BoofCPP. Written as `<impl>.metadata.json` next to `<impl>.json`
public class RunMetadata {
    /// The metadata of a run of 'implementation' on this machine, which started at 'start' milliseconds since the epoch
    /// and finished now: the start and finish times in UTC and the time in between. 'hooks' is the [Hook] of each op it
    /// ran.
    /// Written as the hook field of each op, e.g. "boofcv.alg.filter.blur.BOverrideBlurImageOps.mean", then the
    /// space-separated [Hook#by] of each op with them and the ops with [Hook#anyImageType]
    public static Map<String, Object> of( Implementation implementation, Map<String, Hook> hooks, long start ) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("implementation", implementation.name());
        long finished = System.currentTimeMillis();
        m.put("date", utc(start));
        m.put("finished", utc(finished));
        m.put("elapsed", TrialProgress.duration(finished - start));
        m.put("platform", MachineInfo.platform());
        m.put("cores", Runtime.getRuntime().availableProcessors());
        m.put("os", System.getProperty("os.name") + " " + System.getProperty("os.version") + " " +
                System.getProperty("os.arch"));
        m.put("jdk", System.getProperty("java.version"));
        m.put("vm", System.getProperty("java.vm.name") + " " + System.getProperty("java.vm.version"));
        m.put("boofcv", version(BoofVersion.VERSION, BoofVersion.GIT_SHA, BoofVersion.DIRTY));
        if (implementation != Implementation.java) {
            m.put("boofcpp", version(BoofCPPVersion.VERSION, BoofCPPVersion.GIT_SHA, BoofCPPVersion.DIRTY));
            // Each native library it ran, since fast also runs strict's code
            Map<String, Object> builds = new LinkedHashMap<>();
            builds.put("strict", BoofCPPStrict.nativeBuildInfo());
            if (implementation == Implementation.fast)
                builds.put("fast", BoofCPPFast.nativeBuildInfo());
            m.put("native", builds);
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        Map<String, Object> by = new LinkedHashMap<>();
        Map<String, Object> anyImageType = new LinkedHashMap<>();
        for (Map.Entry<String, Hook> e : hooks.entrySet()) {
            Hook hook = e.getValue();
            fields.put(e.getKey(), hook.type().getName() + "." + hook.field());
            if (hook.by().length > 0)
                by.put(e.getKey(), String.join(" ", hook.by()));
            if (hook.anyImageType())
                anyImageType.put(e.getKey(), true);
        }
        m.put("hooks", fields);
        m.put("by", by);
        m.put("anyImageType", anyImageType);
        return m;
    }

    private static String utc( long millis ) {
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC)
                .format(Instant.ofEpochMilli(millis));
    }

    private static Map<String, Object> version( String version, String sha, int dirty ) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", version);
        m.put("sha", sha);
        m.put("dirty", dirty != 0);
        return m;
    }

    /// 'value' as JSON. Supports maps, strings, numbers and booleans
    public static String toJson( Object value ) {
        if (value instanceof Map) {
            var out = new StringBuilder("{");
            for (Map.Entry<?, ?> e : ((Map<?, ?>)value).entrySet()) {
                if (out.length() > 1)
                    out.append(", ");
                out.append(toJson(e.getKey().toString())).append(": ").append(toJson(e.getValue()));
            }
            return out.append("}").toString();
        }
        if (value instanceof Number || value instanceof Boolean)
            return value.toString();
        var out = new StringBuilder("\"");
        for (char c : value.toString().toCharArray()) {
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20)
                        out.append(String.format("\\u%04x", (int)c));
                    else
                        out.append(c);
            }
        }
        return out.append("\"").toString();
    }
}
