package org.boofcpp.threshold;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;

/// Native NICK threshold, BoofCV's ThresholdNick, created by BoofCV's FactoryThresholdBinary through
/// BOverrideFactoryThresholdBinary with [#create]
///
/// BOOFCPP_OVERRIDE BOverrideFactoryThresholdBinary.localNick
public class NativeNick extends NativeThresholdBase<GrayF32> {
    public NativeNick( ConfigLength regionWidth, float k, boolean down ) {
        super(GrayF32.class, GrayF32.class);
        nativeinit(regionWidth, k, down);
    }

    /// BoofCPPStrict's hook. GrayF32 is thresholded natively. BoofCV converts the other gray types to GrayF32 first,
    /// so they're converted the same way by NativeInputToBinarySwitch, then thresholded natively
    public static <T extends ImageGray<T>> InputToBinary<T> create( ConfigLength regionWidth, float k, boolean down,
                                                                    Class<T> inputType ) {
        var filter = new NativeNick(regionWidth, k, down);
        return forInput(filter, inputType);
    }

    @Override
    public void process( GrayF32 input, GrayU8 output ) {
        output.reshape(input.width, input.height);
        nativeprocess(input, output);
    }

    @Override protected void finalize() throws Throwable {
        nativedestroy();
        super.finalize();
    }

    public native void nativeprocess( GrayF32 input, GrayU8 output );
    public native void nativedestroy();
    public native void nativeinit( ConfigLength regionWidth, float k, boolean down );
}
