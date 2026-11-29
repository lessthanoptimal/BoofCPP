package org.boofcpp.benchmark.disparity;

import boofcv.abst.disparity.StereoDisparity;
import boofcv.factory.disparity.BOverrideStereoDisparity;
import boofcv.factory.disparity.ConfigDisparityBM;
import boofcv.factory.disparity.DisparityError;
import boofcv.factory.disparity.FactoryStereoDisparity;
import boofcv.factory.transform.census.CensusVariants;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.ImageGray;
import org.boofcpp.benchmark.Hook;
import org.boofcpp.benchmark.Images;
import org.boofcpp.benchmark.ImplementationBenchmark;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.BenchmarkParams;

/// Stereo block matching with BoofCV's FactoryStereoDisparity of the stereo pair from [Images#stereoPair], with the
/// default configuration: subpixel and every check on. Each error type has the image types its op lists, and its own
/// decisions of the hook
@SuppressWarnings({"rawtypes", "unchecked"})
public class DisparityBlockMatchBenchmark extends ImplementationBenchmark {
    /// Stereo pair and block matching of a configuration
    public abstract static class Matching {
        ImageGray left, right;
        StereoDisparity alg;

        void create( DisparityBlockMatchBenchmark benchmark, BenchmarkParams params, String type,
                     ConfigDisparityBM config ) {
            benchmark.setupImplementation(params);
            ImageGray[] pair = Images.stereoPair(type);
            left = pair[0];
            right = pair[1];
            alg = benchmark.checked(FactoryStereoDisparity.blockMatch(config, left.getClass(), GrayF32.class));
        }
    }

    @State(Scope.Benchmark)
    public static class SadSsd extends Matching {
        @Param({"SAD", "SSD"})
        public String error;

        @Param({"U8", "U16", "S16", "F32"})
        public String type;

        @Setup public void setup( DisparityBlockMatchBenchmark benchmark, BenchmarkParams params ) {
            var config = new ConfigDisparityBM();
            config.errorType = DisparityError.valueOf(error);
            create(benchmark, params, type, config);
        }
    }

    /// Only F32, since BoofCV converts every other image type to F32 first, which takes a negligible part of the time
    @State(Scope.Benchmark)
    public static class ZssdNcc extends Matching {
        @Param({"ZSSD", "NCC"})
        public String error;

        @Param({"F32"})
        public String type;

        @Setup public void setup( DisparityBlockMatchBenchmark benchmark, BenchmarkParams params ) {
            var config = new ConfigDisparityBM();
            config.errorType = DisparityError.valueOf(error);
            create(benchmark, params, type, config);
        }
    }

    @State(Scope.Benchmark)
    public static class Census extends Matching {
        @Param({"CENSUS"})
        public String error;

        @Param({"BLOCK_3_3", "BLOCK_5_5", "BLOCK_7_7", "BLOCK_9_7", "BLOCK_13_5", "CIRCLE_9"})
        public String variant;

        @Param({"U8", "U16", "F32"})
        public String type;

        @Setup public void setup( DisparityBlockMatchBenchmark benchmark, BenchmarkParams params ) {
            var config = new ConfigDisparityBM();
            config.errorType = DisparityError.CENSUS;
            config.configCensus.variant = CensusVariants.valueOf(variant);
            create(benchmark, params, type, config);
        }
    }

    @Benchmark @Hook(type = BOverrideStereoDisparity.class, field = "opCreateBlockMatch", by = "error")
    public void sad_ssd( SadSsd m ) { m.alg.process(m.left, m.right); }

    @Benchmark @Hook(type = BOverrideStereoDisparity.class, field = "opCreateBlockMatch", by = "error",
            anyImageType = true)
    public void zssd_ncc( ZssdNcc m ) { m.alg.process(m.left, m.right); }

    @Benchmark @Hook(type = BOverrideStereoDisparity.class, field = "opCreateBlockMatch", by = "error")
    public void census( Census m ) { m.alg.process(m.left, m.right); }
}
