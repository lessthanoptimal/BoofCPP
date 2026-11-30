package org.boofcpp.testing;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;

/// Checks of a variant's global entropy threshold, shared by every variant. A variant's test class extends this and
/// passes its hook and the image types it supports
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class NativeGlobalEntropyChecks extends GlobalHistogramChecks {
    private final BOverrideFactoryThresholdBinary.GlobalEntropy hook;

    protected NativeGlobalEntropyChecks( BOverrideFactoryThresholdBinary.GlobalEntropy hook, Class... imageTypes ) {
        super(() -> BOverrideFactoryThresholdBinary.globalEntropy = hook, imageTypes);
        this.hook = hook;
    }

    @Override protected InputToBinary create( int minValue, int maxValue, double scale, boolean down, Class type ) {
        return hook.handle(minValue, maxValue, scale, down, type);
    }

    @Override
    protected InputToBinary createBoofCV( int minValue, int maxValue, double scale, boolean down, Class type ) {
        return FactoryThresholdBinary.globalEntropy(minValue, maxValue, scale, down, type);
    }
}
