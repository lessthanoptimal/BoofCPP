package org.boofcpp.threshold;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.override.BOverrideUnsupportedException;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayF64;
import boofcv.struct.image.GrayS16;
import boofcv.struct.image.GrayS32;
import boofcv.struct.image.GrayU16;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;
import boofcv.struct.image.ImageType;
import org.boofcpp.NativeBase;

public abstract class NativeThresholdBase <T extends ImageGray<T>> extends NativeBase<T>
        implements InputToBinary<T>
{
    /// Types of BoofCV's global thresholds, those GThresholdImageOps.threshold() supports
    protected static final Class<?>[] GLOBAL_TYPES = {GrayU8.class, GrayU16.class, GrayS16.class, GrayS32.class,
            GrayF32.class, GrayF64.class};

    /// Types of BoofCV's local mean and Gaussian thresholds
    protected static final Class<?>[] LOCAL_TYPES = {GrayU8.class, GrayU16.class, GrayF32.class};

    /// Native supports GrayU8 and GrayF32. Other types throw a BOverrideUnsupportedException, which makes BoofCV use
    /// its Java filter
    public NativeThresholdBase( Class<T> inputType ) {
        this(inputType, GrayU8.class, GrayF32.class);
    }

    /// Native supports 'supported'. Other types throw a BOverrideUnsupportedException, which makes BoofCV use its Java
    /// filter
    protected NativeThresholdBase( Class<T> inputType, Class<?>... supported ) {
        super(inputType);
        for (Class<?> type : supported) {
            if (type == inputType)
                return;
        }
        throw new BOverrideUnsupportedException("Unsupported image type " + inputType.getSimpleName());
    }

    /// 'filter' if it takes 'inputType', otherwise 'filter' behind a NativeInputToBinarySwitch, which converts the
    /// input to the filter's type first
    @SuppressWarnings({"unchecked", "rawtypes"})
    protected static <T extends ImageGray<T>> InputToBinary<T> forInput( InputToBinary filter, Class<T> inputType ) {
        if (filter.getInputType().getImageClass() == inputType)
            return (InputToBinary<T>)filter;
        return new NativeInputToBinarySwitch<>(filter, inputType);
    }

    @Override
    public ImageType<T> getInputType() {
        return imageType;
    }
}
