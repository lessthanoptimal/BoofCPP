package org.boofcpp.benchmark;

/// A benchmark's own `@State` class that creates the op, for benchmark methods that take it as an argument. Runners
/// other than JMH set its `@Param` fields then call [#setup]
public interface OpState {
    /// Registers the implementation's hooks of 'benchmark', sets its threads and creates 'op', the name of the
    /// benchmark method, e.g. "global_otsu"
    void setup( ImplementationBenchmark benchmark, String op );
}
