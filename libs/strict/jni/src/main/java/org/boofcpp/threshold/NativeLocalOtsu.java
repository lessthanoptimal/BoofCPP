package org.boofcpp.threshold;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;

/// Native local Otsu threshold, BoofCV's ThresholdLocalOtsu, created by BoofCV's FactoryThresholdBinary through
/// BOverrideFactoryThresholdBinary with [#create]
///
/// BOOFCPP_OVERRIDE BOverrideFactoryThresholdBinary.localOtsu
public class NativeLocalOtsu extends NativeThresholdBase<GrayU8> {
    public NativeLocalOtsu( boolean otsu2, ConfigLength regionWidth, double tuning, double scale, boolean down ) {
        super(GrayU8.class, GrayU8.class);
        nativeinit(otsu2, regionWidth, tuning, scale, down);
    }

    /// BoofCPPStrict's hook. GrayU8 is thresholded natively. BoofCV converts the other gray types to GrayU8 first, so
    /// they're converted the same way by NativeInputToBinarySwitch, then thresholded natively
    public static <T extends ImageGray<T>> InputToBinary<T> create( boolean otsu2, ConfigLength regionWidth,
                                                                    double tuning, double scale, boolean down,
                                                                    Class<T> inputType ) {
        var filter = new NativeLocalOtsu(otsu2, regionWidth, tuning, scale, down);
        return forInput(filter, inputType);
    }

    @Override
    public void process( GrayU8 input, GrayU8 output ) {
        output.reshape(input.width, input.height);
        nativeprocess(input, output);
    }

    @Override protected void finalize() throws Throwable {
        nativedestroy();
        super.finalize();
    }

    public native void nativeprocess( GrayU8 input, GrayU8 output );
    public native void nativedestroy();
    public native void nativeinit( boolean otsu2, ConfigLength regionWidth, double tuning, double scale,
                                   boolean down );
}
