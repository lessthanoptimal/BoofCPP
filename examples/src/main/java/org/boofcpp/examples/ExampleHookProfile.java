package org.boofcpp.examples;

import org.boofcpp.BoofCPPStrict;
import org.boofcpp.ConfigHookSelection;
import org.boofcpp.HookSelector;
import org.boofcpp.HookTimes;
import org.boofcpp.fast.BoofCPPFast;

import java.io.File;
import java.io.IOException;

/// Loads and applies the `strict` and `fast` libraries, but only enables their hooks where they are faster than Java,
/// based on the .hooks.csv file benchmarkReport wrote. If an op has no benchmark it will default to native code.
public class ExampleHookProfile {
    public static void main( String[] args ) throws IOException {
        if (args.length != 1) {
            System.err.println("Arguments: <path to a .hooks.csv profile>");
            System.exit(1);
        }
        HookTimes times = HookTimes.load(new File(args[0]));

        // Used to configure how it decides when to switch to native code
        var config = new ConfigHookSelection();

        // If the profile is from another platform or build of BoofCV and BoofCPP, use it anyway. Not recommended.
        // config.onMismatch = ConfigHookSelection.OnMismatch.USE_ANYWAY;

        // Default to native code if it's just as fast as Java
        config.minSpeedup = 1.0;

        // Call this once at startup, before creating any BoofCV algorithms, since factories pick their hook then.
        // It loads the hooks of strict and fast, with the decision logic for selecting each. The order matters:
        // where fast isn't faster, strict's hook (or Java's) is used. You don't need to print out the decisions.
        for (HookSelector.Decision decision : HookSelector.initialize(config, times,
                BoofCPPStrict.LIBRARY, BoofCPPFast.LIBRARY))
            System.out.println(decision);

        // Don't call BoofCPPStrict.initialize() or BoofCPPFast.initialize() first. HookSelector calls them, and if
        // their hooks were already registered it keeps every one of them
    }
}
