package org.boofcpp.testing;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.ImageGray;
import boofcv.struct.image.GrayU8;
import org.junit.jupiter.api.Test;

/// Checks of a variant's local Gaussian threshold, shared by every variant. A variant's test class extends this and
/// passes its hook and the image types it supports
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class NativeLocalGaussianChecks extends ThresholdChecks {
    private final BOverrideFactoryThresholdBinary.LocalGaussian hook;

    protected NativeLocalGaussianChecks( BOverrideFactoryThresholdBinary.LocalGaussian hook, Class... imageTypes ) {
        super(() -> BOverrideFactoryThresholdBinary.localGaussian = hook, imageTypes);
        this.hook = hook;
    }

    @Override protected InputToBinary create( Class type ) {
        return hook.handle(REGION, 0.95, true, type);
    }

    @Override protected InputToBinary createBoofCV( Class type ) {
        return FactoryThresholdBinary.localGaussian(REGION, 0.95, true, type);
    }

    /// Both directions
    @Test public void compareToBoofCV() {
        ImageGray input = input(fullPassType());
        for (boolean down : new boolean[]{true, false}) {
            compare(input, () -> hook.handle(REGION, 0.95, down, input.getClass()),
                    () -> FactoryThresholdBinary.localGaussian(REGION, 0.95, down, input.getClass()));
        }
    }

    /// A new image size changes the radius of a relative region, so the filter's kernel must change with it
    @Test public void newRadius() {
        Class type = fullPassType();
        ConfigLength width = ConfigLength.relative(0.1, 3);
        InputToBinary filter = hook.handle(width, 0.95, true, type);
        InputToBinary expected = FactoryThresholdBinary.localGaussian(width, 0.95, true, type);
        for (int size : new int[]{100, 60, 100}) {
            var input = randomSubImage(type, size, size, 0, 255);
            var found = new GrayU8(size, size);
            var wanted = new GrayU8(size, size);
            filter.process(input, found);
            expected.process(input, wanted);
            BoofCPPTesting.assertIdentical(wanted, found);
        }
    }
}
