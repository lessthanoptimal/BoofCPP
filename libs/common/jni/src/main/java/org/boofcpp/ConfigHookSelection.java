package org.boofcpp;

import boofcv.struct.Configuration;

/// How [HookSelector] decides which hooks to keep from saved benchmark results
public class ConfigHookSelection implements Configuration {
    /// When a library isn't used for an image type and thread count, from its speedups there in the saved results
    public Rule rule = Rule.ANY_SLOWER;

    /// A speedup over BoofCV's Java code below this is slower. Hooks must be at least this much faster than Java
    public double minSpeedup = 1.05;

    /// What to do when the saved results weren't measured on this machine with these builds
    public OnMismatch onMismatch = OnMismatch.THROW;

    @Override public void checkValidity() {
        if (!(minSpeedup > 0))
            throw new IllegalArgumentException("minSpeedup must be more than 0");
    }

    public ConfigHookSelection setTo( ConfigHookSelection src ) {
        this.rule = src.rule;
        this.minSpeedup = src.minSpeedup;
        this.onMismatch = src.onMismatch;
        return this;
    }

    public enum Rule {
        /// Not used if any case, e.g. an op or image size, is slower
        ANY_SLOWER,
        /// Not used only if every case is slower
        ALL_SLOWER
    }

    public enum OnMismatch {
        /// Throw an exception that says what differs
        THROW,
        /// Ignore the results and keep every hook, with a warning
        SKIP_FILE,
        /// Use the results anyway, with a warning, e.g. for results edited by hand
        USE_ANYWAY
    }

}
