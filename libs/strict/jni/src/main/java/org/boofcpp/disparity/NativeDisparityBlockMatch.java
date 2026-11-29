package org.boofcpp.disparity;

import boofcv.abst.disparity.StereoDisparityBlockMatch;
import boofcv.alg.InputSanityCheck;
import boofcv.alg.misc.GImageMiscOps;
import boofcv.core.image.GeneralizedImageOps;
import boofcv.factory.disparity.ConfigDisparityBM;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayF64;
import boofcv.struct.image.GrayS16;
import boofcv.struct.image.GrayS32;
import boofcv.struct.image.GrayS64;
import boofcv.struct.image.GrayS8;
import boofcv.struct.image.GrayU16;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;
import boofcv.struct.image.ImageType;
import org.boofcpp.BoofCPPStrict;

/// Native stereo block matching, a replacement for BoofCV's WrapBaseBlockMatch. Use [#isSupported] to see
/// if a configuration can be computed natively.
///
/// BOOFCPP_OVERRIDE BOverrideStereoDisparity.opCreateBlockMatch
public class NativeDisparityBlockMatch<T extends ImageGray<T>, DI extends ImageGray<DI>>
        implements StereoDisparityBlockMatch<T, DI> {
    static {
        BoofCPPStrict.loadlib();
    }

    protected long nativePtr;

    final ImageType<T> inputType;
    final Class<DI> disparityType;
    final int disparityMin;
    final int disparityRange;
    final int radiusY;

    DI disparity;
    GrayF32 score;

    public NativeDisparityBlockMatch( ConfigDisparityBM config, Class<T> imageType, Class<DI> disparityType ) {
        if (!isSupported(config, imageType))
            throw new IllegalArgumentException("Configuration not supported natively");
        config.checkValidity();
        if (config.subpixel != (disparityType == GrayF32.class))
            throw new IllegalArgumentException("Disparity type must be GrayF32 with subpixel and GrayU8 without");

        this.inputType = ImageType.single(imageType);
        this.disparityType = disparityType;
        this.disparityMin = config.disparityMin;
        this.disparityRange = config.disparityRange;
        this.radiusY = config.regionRadiusY;
        nativeinit(config, inputTypeCode(imageType));
        setScoreEnabled(config.saveScore);
    }

    /// Native block matching, or null if the configuration and image type can't be computed natively, which makes
    /// BoofCV use its Java implementation. BoofCPPStrict.initialize() registers it with
    /// BOverrideStereoDisparity.opCreateBlockMatch
    public static <T extends ImageGray<T>, DI extends ImageGray<DI>> StereoDisparityBlockMatch<T, DI>
    create( ConfigDisparityBM config, Class<T> imageType, Class<DI> disparityType ) {
        if (!isSupported(config, imageType))
            return null;
        return new NativeDisparityBlockMatch<>(config, imageType, disparityType);
    }

    /// True if the configuration and image type can be computed natively, the same types BoofCV supports. SAD and
    /// SSD: GrayU8, GrayU16, GrayS16 and GrayF32. Census: GrayU8, GrayU16 and GrayF32. ZSSD and NCC: any gray type,
    /// except that NCC can't normalize GrayF64
    public static boolean isSupported( ConfigDisparityBM config, Class<?> imageType ) {
        if (inputTypeCode(imageType) < 0)
            return false;
        switch (config.errorType) {
            case SAD:
            case SSD:
                return imageType == GrayU8.class || imageType == GrayU16.class || imageType == GrayS16.class ||
                        imageType == GrayF32.class;
            case CENSUS:
                return imageType == GrayU8.class || imageType == GrayU16.class || imageType == GrayF32.class;
            case ZSSD:
                return true;
            case NCC:
                return !config.configNCC.normalizeInput || imageType != GrayF64.class;
            default:
                return false;
        }
    }

    /// The native code's number for a gray image type, or -1 if it isn't one
    static int inputTypeCode( Class<?> imageType ) {
        for (int i = 0; i < INPUT_TYPES.length; i++) {
            if (INPUT_TYPES[i] == imageType)
                return i;
        }
        return -1;
    }

    /// Gray image types in the order of the native code's InputType
    private static final Class<?>[] INPUT_TYPES = {GrayU8.class, GrayS8.class, GrayU16.class, GrayS16.class,
            GrayS32.class, GrayS64.class, GrayF32.class, GrayF64.class};

    @Override public void process( T imageLeft, T imageRight ) {
        InputSanityCheck.checkSameShape(imageLeft, imageRight);
        if (disparity == null || disparity.width != imageLeft.width || disparity.height != imageLeft.height) {
            // make sure the image borders are marked as invalid
            disparity = GeneralizedImageOps.createSingleBand(disparityType, imageLeft.width, imageLeft.height);
            GImageMiscOps.fill(disparity, getInvalidValue());
        }
        disparity.reshape(imageLeft);
        if (score != null)
            score.reshape(disparity);
        nativeprocess(imageLeft, imageRight, disparity, score);
    }

    @Override public void setScoreEnabled( boolean enabled ) {
        if (enabled && score != null)
            return;
        score = enabled ? new GrayF32(1, 1) : null;
    }

    /// Returns this, since the implementation is native
    @Override public <Obj> Obj getAlg() {
        return (Obj)this;
    }

    @Override public DI getDisparity() {return disparity;}

    @Override public GrayF32 getDisparityScore() {return score;}

    @Override public int getDisparityMin() {return disparityMin;}

    @Override public int getDisparityRange() {return disparityRange;}

    @Override public int getInvalidValue() {return disparityRange;}

    @Override public int getBorderX() {return 0;}

    @Override public int getBorderY() {return radiusY;}

    @Override public ImageType<T> getInputType() {return inputType;}

    @Override public Class<DI> getDisparityType() {return disparityType;}

    @Override protected void finalize() throws Throwable {
        nativedestroy();
        super.finalize();
    }

    // Protected so a variant's subclass replaces them with its native code
    protected native void nativeinit( ConfigDisparityBM config, int imageType );

    protected native void nativedestroy();

    protected native void nativeprocess( T left, T right, DI disparity, GrayF32 score );
}
