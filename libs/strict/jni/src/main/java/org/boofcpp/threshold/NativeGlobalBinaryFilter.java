package org.boofcpp.threshold;

import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;

/// Native global threshold selected from the image's histogram, BoofCV's GlobalBinaryFilter, created by BoofCV's
/// FactoryThresholdBinary through BOverrideFactoryThresholdBinary with [#otsu] or [#entropy]
///
/// BOOFCPP_OVERRIDE BOverrideFactoryThresholdBinary.globalOtsu
/// BOOFCPP_OVERRIDE BOverrideFactoryThresholdBinary.globalEntropy
public class NativeGlobalBinaryFilter<T extends ImageGray<T>> extends NativeThresholdBase<T> {
    /// How the threshold is selected. The native code numbers them in this order
    public enum Method {OTSU, ENTROPY}

    private final Method method;

    public NativeGlobalBinaryFilter( Method method, double minValue, double maxValue, double scale, boolean down,
                                     Class<T> imageType ) {
        super(imageType, GLOBAL_TYPES);
        this.method = method;
        nativeinit(method.ordinal(), minValue, maxValue, scale, down);
    }

    /// Otsu's threshold, BoofCPPStrict's globalOtsu hook
    public static <T extends ImageGray<T>> NativeGlobalBinaryFilter<T> otsu( double minValue, double maxValue,
                                                                             double scale, boolean down,
                                                                             Class<T> imageType ) {
        return new NativeGlobalBinaryFilter<>(Method.OTSU, minValue, maxValue, scale, down, imageType);
    }

    /// The maximum entropy threshold, BoofCPPStrict's globalEntropy hook
    public static <T extends ImageGray<T>> NativeGlobalBinaryFilter<T> entropy( int minValue, int maxValue,
                                                                                double scale, boolean down,
                                                                                Class<T> imageType ) {
        return new NativeGlobalBinaryFilter<>(Method.ENTROPY, minValue, maxValue, scale, down, imageType);
    }

    @Override
    public void process( T input, GrayU8 output ) {
        output.reshape(input.width, input.height);
        nativeprocess(method.ordinal(), input, output);
    }

    @Override protected void finalize() throws Throwable {
        nativedestroy(method.ordinal());
        super.finalize();
    }

    public native void nativeprocess( int method, T input, GrayU8 output );
    public native void nativedestroy( int method );
    public native void nativeinit( int method, double minValue, double maxValue, double scale, boolean down );
}
