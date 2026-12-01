package org.boofcpp;

import boofcv.alg.filter.blur.BOverrideBlurImageOps;
import boofcv.alg.filter.convolve.BOverrideConvolveImage;
import boofcv.alg.filter.convolve.BOverrideConvolveImageNormalized;
import boofcv.alg.filter.derivative.BOverrideGradient;
import boofcv.alg.filter.derivative.DerivativeType;
import boofcv.alg.filter.misc.BOverrideAverageDownSampleOps;
import boofcv.alg.transform.census.BOverrideCensusTransform;
import boofcv.factory.disparity.BOverrideStereoDisparity;
import boofcv.factory.disparity.ConfigDisparityBM;
import boofcv.factory.feature.detect.extract.BOverrideFactoryFeatureExtractor;
import boofcv.factory.filter.binary.BOverrideFactoryBinaryContourFinder;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import org.boofcpp.contour.NativeChang2004;
import org.boofcpp.convolve.NativeConvolveImage;
import org.boofcpp.convolve.NativeImageBlurOps;
import org.boofcpp.convolve.NativeImageConvolveNormalized;
import org.boofcpp.derivative.NativeGradient;
import org.boofcpp.disparity.NativeDisparityBlockMatch;
import org.boofcpp.feature.NativeNonMaxBlock;
import org.boofcpp.misc.NativeAverageDownSampleOps;
import org.boofcpp.threshold.*;
import org.boofcpp.transform.NativeCensusTransform;

import java.util.Map;

/// Strict: BoofCPP's native code with results identical to BoofCV's Java code
public class BoofCPPStrict {

    static {
        NativeLoader.load("JNIBoofCPP", "boofcpp-strict-jni");
    }

    /// Strict, for HookSelector. Block matching is decided for each error type and gradients for each derivative
    /// type
    public static final HookLibrary LIBRARY = new HookLibrary("strict", BoofCPPStrict::initialize,
            BoofCPPStrict::nativeBuildInfo, Map.of(
            BOverrideStereoDisparity.class.getName() + ".opCreateBlockMatch",
            args -> Map.of("error", ((ConfigDisparityBM)args[0]).errorType.name()),
            BOverrideGradient.class.getName() + ".gradient",
            args -> Map.of("derivative", ((DerivativeType)args[0]).name())));

    /**
     * Do nothing function that will cause the static above to be invoked.
     */
    public static void loadlib(){
        // intentionally empty
    }

    /// Compiler, build type, compiler flags and git SHA of the native library
    public static native String nativeBuildInfo();

    /// Registers the strict hooks with BoofCV, replacing any registered for the same functions. Throws if the native
    /// library is from another commit, see NativeLoader.requireSameCommit
    public static void initialize() {
        NativeLoader.checkCommit("strict", nativeBuildInfo());
        BOverrideFactoryThresholdBinary.globalFixed = NativeGlobalFixed::new;
        BOverrideFactoryThresholdBinary.globalOtsu = NativeGlobalBinaryFilter::otsu;
        BOverrideFactoryThresholdBinary.globalEntropy = NativeGlobalBinaryFilter::entropy;
        BOverrideFactoryThresholdBinary.blockMinMax = NativeBlockMinMax::new;
        BOverrideFactoryThresholdBinary.blockMean = NativeBlockMean::new;
        BOverrideFactoryThresholdBinary.blockOtsu = NativeBlockOtsu::create;
        BOverrideFactoryThresholdBinary.localMean = NativeLocalMean::new;
        BOverrideFactoryThresholdBinary.localGaussian = NativeLocalGaussian::new;
        BOverrideFactoryThresholdBinary.localNiblackFamily = NativeNiblackFamily::create;
        BOverrideFactoryThresholdBinary.localNick = NativeNick::create;
        BOverrideFactoryThresholdBinary.localOtsu = NativeLocalOtsu::create;

        BOverrideFactoryFeatureExtractor.nonmax = NativeNonMaxBlock::create;

        BOverrideBlurImageOps.mean = new NativeImageBlurOps();
        BOverrideBlurImageOps.gaussian = new NativeImageBlurOps();

        BOverrideConvolveImageNormalized.horizontal = new NativeImageConvolveNormalized();
        BOverrideConvolveImageNormalized.vertical = new NativeImageConvolveNormalized();
        BOverrideConvolveImageNormalized.convolve = new NativeImageConvolveNormalized();

//        BOverrideConvolveImageMean.horizontal = ?;
//        BOverrideConvolveImageMean.vertical = ?;

        BOverrideConvolveImage.horizontal = new NativeConvolveImage();
        BOverrideConvolveImage.vertical = new NativeConvolveImage();
        BOverrideConvolveImage.convolve = new NativeConvolveImage();

        BOverrideAverageDownSampleOps.square = new NativeAverageDownSampleOps();
        BOverrideAverageDownSampleOps.general = new NativeAverageDownSampleOps();
        BOverrideAverageDownSampleOps.horizontal = new NativeAverageDownSampleOps();
        BOverrideAverageDownSampleOps.vertical = new NativeAverageDownSampleOps();

        BOverrideCensusTransform.census = new NativeCensusTransform<>();

        BOverrideGradient.gradient = new NativeGradient();


        BOverrideFactoryBinaryContourFinder.chang2004 = NativeChang2004::new;

        BOverrideStereoDisparity.opCreateBlockMatch = NativeDisparityBlockMatch::create;
    }
}
