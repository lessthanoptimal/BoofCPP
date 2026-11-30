package org.boofcpp.testing;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.Test;

/// Checks of a variant's local mean threshold, shared by every variant. A variant's test class extends this and passes
/// its hook and the image types it supports
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class NativeLocalMeanChecks extends ThresholdChecks {
    private final BOverrideFactoryThresholdBinary.LocalMean hook;

    protected NativeLocalMeanChecks( BOverrideFactoryThresholdBinary.LocalMean hook, Class... imageTypes ) {
        super(() -> BOverrideFactoryThresholdBinary.localMean = hook, imageTypes);
        this.hook = hook;
    }

    @Override protected InputToBinary create( Class type ) {
        return hook.handle(REGION, 0.95, true, type);
    }

    @Override protected InputToBinary createBoofCV( Class type ) {
        return FactoryThresholdBinary.localMean(REGION, 0.95, true, type);
    }

    /// Both directions
    @Test public void compareToBoofCV() {
        ImageGray input = input(fullPassType());
        for (boolean down : new boolean[]{true, false}) {
            compare(input, () -> hook.handle(REGION, 0.95, down, input.getClass()),
                    () -> FactoryThresholdBinary.localMean(REGION, 0.95, down, input.getClass()));
        }
    }
}
