package org.boofcpp.benchmark;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/// The BoofCV hook field a benchmarked op's native implementations are registered with, e.g.
/// `@Hook(type = BOverrideFactoryThresholdBinary.class, field = "globalOtsu")`. [BenchmarkRunner] only runs a variant
/// on the ops whose field it sets
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Hook {
    /// BoofCV's class with the hook field
    Class<?> type();

    /// Name of the hook field
    String field();

    /// Parameters whose values, with the image type and threads, form the hook's key parameters, e.g. "error". Every
    /// op of a hook names the same ones
    String[] by() default {};

    /// The op's times count for every image type, not only the one it ran, e.g. when BoofCV converts every type to
    /// that one first
    boolean anyImageType() default false;
}
