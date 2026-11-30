package org.boofcpp.testing;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.Test;

/// Checks of a variant's block mean threshold, shared by every variant. A variant's test class extends this and passes
/// its hook and the image types it supports
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class NativeBlockMeanChecks extends ThresholdChecks {
    private final BOverrideFactoryThresholdBinary.LocalBlockMean hook;

    protected NativeBlockMeanChecks( BOverrideFactoryThresholdBinary.LocalBlockMean hook, Class... imageTypes ) {
        super(() -> BOverrideFactoryThresholdBinary.blockMean = hook, imageTypes);
        this.hook = hook;
    }

    @Override protected InputToBinary create( Class type ) {
        return hook.handle(REGION, 0.95, true, true, type);
    }

    @Override protected InputToBinary createBoofCV( Class type ) {
        return FactoryThresholdBinary.blockMean(REGION, 0.95, true, true, type);
    }

    /// Both directions, and thresholds from the 3x3 local blocks or the block alone
    @Test public void compareToBoofCV() {
        ImageGray input = input(fullPassType());
        for (boolean down : new boolean[]{true, false}) {
            for (boolean local : new boolean[]{true, false}) {
                compare(input, () -> hook.handle(REGION, 0.95, down, local, input.getClass()),
                        () -> FactoryThresholdBinary.blockMean(REGION, 0.95, down, local, input.getClass()));
            }
        }
    }

    /// Scales whose double and float products round differently, and negative scales
    @Test public void unusualScales() {
        ImageGray input = input(fullPassType());
        for (double scale : new double[]{0.82, -0.5}) {
            for (boolean down : new boolean[]{true, false}) {
                compare(input, () -> hook.handle(REGION, scale, down, true, input.getClass()),
                        () -> FactoryThresholdBinary.blockMean(REGION, scale, down, true, input.getClass()));
            }
        }
    }
}
