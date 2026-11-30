package org.boofcpp.testing;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.Test;

/// Checks of a variant's block Otsu threshold, shared by every variant. A variant's test class extends this and passes
/// its hook and the image types it supports
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class NativeBlockOtsuChecks extends ThresholdChecks {
    private final BOverrideFactoryThresholdBinary.LocalBlockOtsu hook;

    protected NativeBlockOtsuChecks( BOverrideFactoryThresholdBinary.LocalBlockOtsu hook, Class... imageTypes ) {
        super(() -> BOverrideFactoryThresholdBinary.blockOtsu = hook, imageTypes);
        this.hook = hook;
    }

    @Override protected InputToBinary create( Class type ) {
        return hook.handle(false, REGION, 0.05, 0.95, true, true, type);
    }

    @Override protected InputToBinary createBoofCV( Class type ) {
        return FactoryThresholdBinary.blockOtsu(REGION, 0.95, true, true, false, 0.05, type);
    }

    /// Both directions, thresholds from the 3x3 local blocks or the block alone, and both Otsu variants
    @Test public void compareToBoofCV() {
        ImageGray input = input(fullPassType());
        for (boolean down : new boolean[]{true, false}) {
            for (boolean local : new boolean[]{true, false}) {
                for (boolean otsu2 : new boolean[]{true, false}) {
                    compare(input, () -> hook.handle(otsu2, REGION, 0.05, 0.95, down, local, input.getClass()),
                            () -> FactoryThresholdBinary.blockOtsu(REGION, 0.95, down, local, otsu2, 0.05,
                                    input.getClass()));
                }
            }
        }
    }
}
