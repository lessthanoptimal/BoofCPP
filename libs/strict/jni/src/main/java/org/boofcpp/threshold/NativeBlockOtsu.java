package org.boofcpp.threshold;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;

/// Native block Otsu threshold, created by BoofCV's FactoryThresholdBinary through BOverrideFactoryThresholdBinary
///
/// BOOFCPP_OVERRIDE BOverrideFactoryThresholdBinary.blockOtsu
public class NativeBlockOtsu<T extends ImageGray<T>> extends NativeThresholdBase<T>
{

    public NativeBlockOtsu(boolean otsu2, ConfigLength regionWidth , double tuning, double scale,
                           boolean down, boolean thresholdFromLocalBlocks,  Class<T> inputType) {
        super(inputType);
        nativeinit(otsu2, regionWidth, tuning, scale, down, thresholdFromLocalBlocks);
    }

    /// BoofCPPStrict's hook. GrayU8 and GrayF32 are thresholded natively. BoofCV converts the other gray types to
    /// GrayU8 first, so they're converted the same way by NativeInputToBinarySwitch, then thresholded natively
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static <T extends ImageGray<T>> InputToBinary<T> create( boolean otsu2, ConfigLength regionWidth,
                                                                    double tuning, double scale, boolean down,
                                                                    boolean thresholdFromLocalBlocks,
                                                                    Class<T> inputType ) {
        Class nativeType = inputType == GrayF32.class ? GrayF32.class : GrayU8.class;
        return forInput(new NativeBlockOtsu<>(otsu2, regionWidth, tuning, scale, down, thresholdFromLocalBlocks,
                nativeType), inputType);
    }

    @Override
    public void process(T input, GrayU8 output) {
        output.reshape(input.width,input.height);
        nativeprocess(input,output);
    }

    @Override protected void finalize() throws Throwable {
        nativedestroy();
        super.finalize();
    }


    public native void nativeprocess(T input, GrayU8 output);
    public native void nativedestroy();
    public native void nativeinit( boolean otsu2, ConfigLength regionWidth , double tuning, double scale,
                                   boolean down, boolean thresholdFromLocalBlocks);
}
