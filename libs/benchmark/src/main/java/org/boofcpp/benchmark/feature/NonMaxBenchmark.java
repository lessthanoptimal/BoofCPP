package org.boofcpp.benchmark.feature;

import boofcv.abst.feature.detect.extract.ConfigExtract;
import boofcv.abst.feature.detect.extract.NonMaxSuppression;
import boofcv.alg.filter.blur.BlurImageOps;
import boofcv.alg.misc.PixelMath;
import boofcv.factory.feature.detect.extract.BOverrideFactoryFeatureExtractor;
import boofcv.factory.feature.detect.extract.FactoryFeatureExtractor;
import boofcv.struct.QueueCorner;
import boofcv.struct.image.GrayF32;
import org.boofcpp.benchmark.Hook;
import org.boofcpp.benchmark.Images;
import org.boofcpp.benchmark.ImplementationBenchmark;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.BenchmarkParams;

/// Non-maximum suppression created by BoofCV's FactoryFeatureExtractor. The intensity image is the test image minus
/// its Gaussian blur, which has local minimums and maximums
@State(Scope.Benchmark)
public class NonMaxBenchmark extends ImplementationBenchmark {
    @Param({"true", "false"})
    public boolean strict;

    @Param({"MAX", "MINMAX"})
    public String extremes;

    @Param({"2", "5"})
    public int radius;

    GrayF32 intensity;
    NonMaxSuppression<QueueCorner> alg;
    QueueCorner foundMin = new QueueCorner(), foundMax = new QueueCorner();

    @Setup public void setup( BenchmarkParams params ) {
        setupImplementation(params);
        var gray = (GrayF32)Images.testImage("F32");
        GrayF32 blurred = BlurImageOps.gaussian(gray, null, -1, 3, null);
        intensity = gray.createSameShape();
        PixelMath.subtract(gray, blurred, intensity);
        var config = new ConfigExtract(radius, 5.0f, 0, strict, extremes.equals("MINMAX"), true);
        alg = checked(FactoryFeatureExtractor.nonmax(config, 1.0f));
    }

    @Benchmark @Hook(type = BOverrideFactoryFeatureExtractor.class, field = "nonmax")
    public void nonmax() { alg.process(intensity, null, null, foundMin, foundMax); }
}
