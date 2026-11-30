package org.boofcpp.testing;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.Test;

/// Checks of a variant's NICK threshold, shared by every variant. A variant's test class extends this and passes its
/// hook and the image types it supports
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class NativeNickChecks extends ThresholdChecks {
    private final BOverrideFactoryThresholdBinary.LocalNick hook;

    protected NativeNickChecks( BOverrideFactoryThresholdBinary.LocalNick hook, Class... imageTypes ) {
        super(() -> BOverrideFactoryThresholdBinary.localNick = hook, imageTypes);
        this.hook = hook;
    }

    @Override protected InputToBinary create( Class type ) {
        return hook.handle(REGION, -0.2f, true, type);
    }

    @Override protected InputToBinary createBoofCV( Class type ) {
        return FactoryThresholdBinary.localNick(REGION, true, -0.2f, type);
    }

    /// Both directions
    @Test public void compareToBoofCV() {
        ImageGray input = input(fullPassType());
        Class type = input.getClass();
        for (boolean down : new boolean[]{true, false}) {
            compare(input, () -> hook.handle(REGION, -0.2f, down, type),
                    () -> FactoryThresholdBinary.localNick(REGION, down, -0.2f, type));
        }
    }
}
