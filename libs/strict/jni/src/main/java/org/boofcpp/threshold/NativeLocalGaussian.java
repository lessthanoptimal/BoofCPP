package org.boofcpp.threshold;

import boofcv.factory.filter.kernel.FactoryKernelGaussian;
import boofcv.struct.ConfigLength;
import boofcv.struct.convolve.Kernel1D;
import boofcv.struct.convolve.Kernel1D_F32;
import boofcv.struct.convolve.Kernel1D_S32;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;

/// Native local Gaussian threshold, created by BoofCV's FactoryThresholdBinary through BOverrideFactoryThresholdBinary.
/// The Gaussian kernel comes from BoofCV, so it's the one BoofCV's Java code uses
///
/// BOOFCPP_OVERRIDE BOverrideFactoryThresholdBinary.localGaussian
public class NativeLocalGaussian<T extends ImageGray<T>> extends NativeThresholdBase<T> {
    private final ConfigLength regionWidth;
    private int kernelRadius = -1;

    public NativeLocalGaussian( ConfigLength regionWidth, double scale, boolean down, Class<T> inputType ) {
        super(inputType, LOCAL_TYPES);
        this.regionWidth = regionWidth.copy();
        nativeinit(regionWidth, scale, down);
    }

    @Override
    public void process( T input, GrayU8 output ) {
        output.reshape(input.width, input.height);
        // BoofCV's ThresholdImageOps.localGaussian()
        int radius = regionWidth.computeI(Math.min(input.width, input.height))/2;
        if (radius != kernelRadius) {
            nativesetkernel(isInteger ? FactoryKernelGaussian.gaussian(Kernel1D_S32.class, -1, radius) :
                    FactoryKernelGaussian.gaussian(Kernel1D_F32.class, -1, radius));
            kernelRadius = radius;
        }
        nativeprocess(input, output);
    }

    @Override protected void finalize() throws Throwable {
        nativedestroy();
        super.finalize();
    }

    public native void nativeprocess( T input, GrayU8 output );
    public native void nativesetkernel( Kernel1D kernel );
    public native void nativedestroy();
    public native void nativeinit( ConfigLength regionWidth, double scale, boolean down );
}
