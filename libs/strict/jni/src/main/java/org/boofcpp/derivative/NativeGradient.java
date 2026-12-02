package org.boofcpp.derivative;

import boofcv.alg.filter.derivative.BOverrideGradient;
import boofcv.alg.filter.derivative.DerivativeType;
import boofcv.override.BOverrideUnsupportedException;
import boofcv.struct.border.BorderType;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayS16;
import boofcv.struct.image.GrayS32;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;
import org.boofcpp.NativeImageBorder;

/// Native image gradients, called by BoofCV through BOverrideGradient for every DerivativeType. Supports GrayU8 and
/// GrayS16 inputs with GrayS16 derivatives, GrayU8 with GrayS32 derivatives, GrayF32 with GrayF32, the borders
/// NativeImageBorder supports, and no border. Anything else throws a BOverrideUnsupportedException, which causes BoofCV
/// to fall back to its Java implementation. Images less than 2 pixels wide or tall with a border throw an
/// IllegalArgumentException, and BoofCV's THREE, TWO_0 and TWO_1 then throw an exception for them too.
///
/// BOOFCPP_OVERRIDE BOverrideGradient.gradient
public class NativeGradient implements BOverrideGradient.Gradient {
    @Override
    public void process( DerivativeType type, ImageGray<?> input, ImageGray<?> derivX, ImageGray<?> derivY,
                         BorderType border ) {
        NativeImageBorder b = border == BorderType.SKIP ? null : NativeImageBorder.of(border);
        boolean hasBorder = b != null;
        BorderType borderType = hasBorder ? b.type : null;
        double value = hasBorder ? b.value : 0;
        if (input instanceof GrayU8 && derivX instanceof GrayS16 && derivY instanceof GrayS16) {
            nativeU8(type, (GrayU8)input, (GrayS16)derivX, (GrayS16)derivY, hasBorder, borderType, value);
        } else if (input instanceof GrayU8 && derivX instanceof GrayS32 && derivY instanceof GrayS32) {
            nativeU8S32(type, (GrayU8)input, (GrayS32)derivX, (GrayS32)derivY, hasBorder, borderType, value);
        } else if (input instanceof GrayS16 && derivX instanceof GrayS16 && derivY instanceof GrayS16) {
            nativeS16(type, (GrayS16)input, (GrayS16)derivX, (GrayS16)derivY, hasBorder, borderType, value);
        } else if (input instanceof GrayF32 && derivX instanceof GrayF32 && derivY instanceof GrayF32) {
            nativeF32(type, (GrayF32)input, (GrayF32)derivX, (GrayF32)derivY, hasBorder, borderType, value);
        } else {
            throw new BOverrideUnsupportedException("Unsupported image types " + input.getClass().getSimpleName() + " " +
                    derivX.getClass().getSimpleName());
        }
    }

    // 'borderType' is the border type, or null if every pixel outside the image has 'value'
    private static native void nativeU8( DerivativeType type, GrayU8 input, GrayS16 derivX, GrayS16 derivY,
                                         boolean hasBorder, BorderType borderType, double value );

    private static native void nativeU8S32( DerivativeType type, GrayU8 input, GrayS32 derivX, GrayS32 derivY,
                                            boolean hasBorder, BorderType borderType, double value );

    private static native void nativeS16( DerivativeType type, GrayS16 input, GrayS16 derivX, GrayS16 derivY,
                                          boolean hasBorder, BorderType borderType, double value );

    private static native void nativeF32( DerivativeType type, GrayF32 input, GrayF32 derivX, GrayF32 derivY,
                                          boolean hasBorder, BorderType borderType, double value );
}
