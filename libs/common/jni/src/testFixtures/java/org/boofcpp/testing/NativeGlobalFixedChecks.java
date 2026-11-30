package org.boofcpp.testing;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.Test;

/// Checks of a variant's global fixed threshold, shared by every variant. A variant's test class extends this and passes
/// its hook and the image types it supports
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class NativeGlobalFixedChecks extends ThresholdChecks {
    private final BOverrideFactoryThresholdBinary.GlobalFixed hook;

    protected NativeGlobalFixedChecks( BOverrideFactoryThresholdBinary.GlobalFixed hook, Class... imageTypes ) {
        super(() -> BOverrideFactoryThresholdBinary.globalFixed = hook, imageTypes);
        this.hook = hook;
    }

    @Override protected InputToBinary create( Class type ) {
        return hook.handle(125.5, true, type);
    }

    @Override protected InputToBinary createBoofCV( Class type ) {
        return FactoryThresholdBinary.globalFixed(125.5, true, type);
    }

    /// A fraction, which is truncated, thresholds below the pixel range and at its maximum, which fill the output, and
    /// NaN, which Java's (int) cast makes 0
    @Test public void compareToBoofCV() {
        ImageGray input = input(fullPassType());
        for (double threshold : new double[]{125.5, -1, 255, Double.NaN}) {
            for (boolean down : new boolean[]{true, false}) {
                compare(input, () -> hook.handle(threshold, down, input.getClass()),
                        () -> FactoryThresholdBinary.globalFixed(threshold, down, input.getClass()));
            }
        }
    }
}
