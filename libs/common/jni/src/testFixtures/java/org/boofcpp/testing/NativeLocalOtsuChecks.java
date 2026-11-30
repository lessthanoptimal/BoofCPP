package org.boofcpp.testing;

import boofcv.BoofTesting;
import boofcv.abst.filter.binary.InputToBinary;
import boofcv.alg.misc.GImageMiscOps;
import boofcv.core.image.GeneralizedImageOps;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.Test;

/// Checks of a variant's local Otsu threshold, shared by every variant. A variant's test class extends this and passes
/// its hook and the image types it supports
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class NativeLocalOtsuChecks extends ThresholdChecks {
    private final BOverrideFactoryThresholdBinary.LocalOtsu hook;

    protected NativeLocalOtsuChecks( BOverrideFactoryThresholdBinary.LocalOtsu hook, Class... imageTypes ) {
        super(() -> BOverrideFactoryThresholdBinary.localOtsu = hook, imageTypes);
        this.hook = hook;
    }

    @Override protected InputToBinary create( Class type ) {
        return hook.handle(false, REGION, 0, 0.95, true, type);
    }

    @Override protected InputToBinary createBoofCV( Class type ) {
        return FactoryThresholdBinary.localOtsu(REGION, 0.95, true, false, 0, type);
    }

    /// A 61 by 47 sub-image, smaller than the other thresholds', since each pixel has its own Otsu threshold
    @Override protected ImageGray input( Class type ) {
        ImageGray input = GeneralizedImageOps.createSingleBand(type, 61, 47);
        GImageMiscOps.fillUniform(input, rand, 0, 255);
        return BoofTesting.createSubImageOf(input);
    }

    /// Both Otsu variants and directions, then a tuning that changes the threshold
    @Test public void compareToBoofCV() {
        ImageGray input = input(fullPassType());
        Class type = input.getClass();
        for (boolean otsu2 : new boolean[]{false, true}) {
            for (boolean down : new boolean[]{true, false}) {
                compare(input, () -> hook.handle(otsu2, REGION, 0, 0.95, down, type),
                        () -> FactoryThresholdBinary.localOtsu(REGION, 0.95, down, otsu2, 0, type));
            }
        }
        compare(input, () -> hook.handle(false, REGION, 0.5, 0.95, true, type),
                () -> FactoryThresholdBinary.localOtsu(REGION, 0.95, true, false, 0.5, type));
    }

    /// A region wider than the image, which is shrunk to fit, and one 0 wide, whose histograms are empty
    @Test public void regionSizes() {
        ImageGray input = input(fullPassType());
        Class type = input.getClass();
        for (ConfigLength width : new ConfigLength[]{ConfigLength.fixed(500), ConfigLength.fixed(0)}) {
            compare(input, () -> hook.handle(false, width, 0, 0.95, true, type),
                    () -> FactoryThresholdBinary.localOtsu(width, 0.95, true, false, 0, type));
        }
    }
}
