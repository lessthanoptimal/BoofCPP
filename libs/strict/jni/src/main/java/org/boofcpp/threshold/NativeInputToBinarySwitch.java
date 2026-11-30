package org.boofcpp.threshold;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.abst.filter.binary.InputToBinarySwitch;
import boofcv.struct.image.ImageGray;

/// BoofCV's InputToBinarySwitch around a native threshold: the input is converted to the native filter's image type
/// as BoofCV converts it, then thresholded natively
public class NativeInputToBinarySwitch<T extends ImageGray<T>> extends InputToBinarySwitch<T> {
    public NativeInputToBinarySwitch( InputToBinary nativeFilter, Class<T> inputType ) {
        super(nativeFilter, inputType);
    }
}
