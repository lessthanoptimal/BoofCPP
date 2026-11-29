package org.boofcpp;

import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/// A BoofCPP library, e.g. strict or fast, as [HookSelector] registers it
public class HookLibrary {
    /// Its name in saved benchmark results
    public final String name;
    /// Registers its hooks with BoofCV
    public final Runnable initialize;
    /// Compiler, build type and compiler flags of its native library
    public final Supplier<String> buildInfo;
    /// By hook field, the values of the hook's key parameters, see [HookTimes#keys], in a call's arguments, e.g.
    /// "error" from the config of BOverrideStereoDisparity.opCreateBlockMatch
    public final Map<String, Function<Object[], Map<String, String>>> keys;

    public HookLibrary( String name, Runnable initialize, Supplier<String> buildInfo ) {
        this(name, initialize, buildInfo, Map.of());
    }

    public HookLibrary( String name, Runnable initialize, Supplier<String> buildInfo,
                        Map<String, Function<Object[], Map<String, String>>> keys ) {
        this.name = name;
        this.initialize = initialize;
        this.buildInfo = buildInfo;
        this.keys = keys;
    }
}
