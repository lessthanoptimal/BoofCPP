package org.boofcpp.benchmark.threshold;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;
import org.boofcpp.benchmark.Hook;
import org.boofcpp.benchmark.Images;
import org.boofcpp.benchmark.ImplementationBenchmark;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.BenchmarkParams;

/// Thresholds created by BoofCV's FactoryThresholdBinary. Each op takes the image types of its state: those BoofCV
/// supports, or only the type BoofCV converts the others to
@SuppressWarnings({"rawtypes", "unchecked"})
public class ThresholdingBenchmark extends ImplementationBenchmark {
    boolean down = true;
    double scale = 0.95;
    ConfigLength regionWidth = ConfigLength.fixed(40);
    boolean localBlocks = false;

    /// Input image and the op's filter for it
    public abstract static class Thresholding {
        ImageGray input;
        GrayU8 output;
        InputToBinary filter;

        void create( ThresholdingBenchmark benchmark, BenchmarkParams params, String type ) {
            String op = benchmark.setupImplementation(params);
            input = Images.testImage(type);
            filter = benchmark.checked(benchmark.create(op, input.getClass()));
            output = new GrayU8(input.width, input.height);
        }

        void process() { filter.process(input, output); }
    }

    /// Types of the global thresholds
    @State(Scope.Benchmark)
    public static class Global extends Thresholding {
        @Param({"U8", "U16", "S16", "S32", "F32", "F64"})
        public String type;

        @Setup public void setup( ThresholdingBenchmark benchmark, BenchmarkParams params ) {
            create(benchmark, params, type);
        }
    }

    /// Types of the local mean and Gaussian thresholds
    @State(Scope.Benchmark)
    public static class Local extends Thresholding {
        @Param({"U8", "U16", "F32"})
        public String type;

        @Setup public void setup( ThresholdingBenchmark benchmark, BenchmarkParams params ) {
            create(benchmark, params, type);
        }
    }

    /// Types of the block min-max and mean thresholds
    @State(Scope.Benchmark)
    public static class Block extends Thresholding {
        @Param({"U8", "F32"})
        public String type;

        @Setup public void setup( ThresholdingBenchmark benchmark, BenchmarkParams params ) {
            create(benchmark, params, type);
        }
    }

    /// Every gray type, for thresholds that BoofCV converts the input of first
    @State(Scope.Benchmark)
    public static class Converting extends Thresholding {
        @Param({"U8", "S8", "U16", "S16", "S32", "S64", "F32", "F64"})
        public String type;

        @Setup public void setup( ThresholdingBenchmark benchmark, BenchmarkParams params ) {
            create(benchmark, params, type);
        }
    }

    /// Only F32, for thresholds that BoofCV converts every other image type to F32 for first, which takes a negligible
    /// part of the time. Their ops have [Hook#anyImageType]
    @State(Scope.Benchmark)
    public static class ConvertedToF32 extends Thresholding {
        @Param({"F32"})
        public String type;

        @Setup public void setup( ThresholdingBenchmark benchmark, BenchmarkParams params ) {
            create(benchmark, params, type);
        }
    }

    /// Only U8, for thresholds that BoofCV converts every other image type to U8 for first, which takes a negligible
    /// part of the time. Their ops have [Hook#anyImageType]
    @State(Scope.Benchmark)
    public static class ConvertedToU8 extends Thresholding {
        @Param({"U8"})
        public String type;

        @Setup public void setup( ThresholdingBenchmark benchmark, BenchmarkParams params ) {
            create(benchmark, params, type);
        }
    }

    InputToBinary create( String op, Class imageType ) {
        switch (op) {
            case "global_fixed": return FactoryThresholdBinary.globalFixed(125, down, imageType);
            case "global_otsu": return FactoryThresholdBinary.globalOtsu(0, 255, 1.0, down, imageType);
            case "global_entropy": return FactoryThresholdBinary.globalEntropy(0, 255, 1.0, down, imageType);
            case "local_mean": return FactoryThresholdBinary.localMean(regionWidth, scale, down, imageType);
            case "local_gaussian": return FactoryThresholdBinary.localGaussian(regionWidth, scale, down, imageType);
            case "block_min_max":
                return FactoryThresholdBinary.blockMinMax(regionWidth, scale, down, localBlocks, 1, imageType);
            case "block_mean": return FactoryThresholdBinary.blockMean(regionWidth, scale, down, localBlocks, imageType);
            case "block_otsu":
                return FactoryThresholdBinary.blockOtsu(regionWidth, scale, down, localBlocks, true, 0, imageType);
            case "local_niblack": return FactoryThresholdBinary.localNiblack(regionWidth, down, 0.3f, imageType);
            case "local_sauvola": return FactoryThresholdBinary.localSauvola(regionWidth, down, 0.3f, imageType);
            case "local_wolf": return FactoryThresholdBinary.localWolf(regionWidth, down, 0.3f, imageType);
            case "local_nick": return FactoryThresholdBinary.localNick(regionWidth, down, -0.2f, imageType);
            case "local_otsu": return FactoryThresholdBinary.localOtsu(regionWidth, scale, down, false, 0, imageType);
            default: throw new IllegalArgumentException("Unknown op " + op);
        }
    }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "globalFixed")
    public void global_fixed( Global t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "globalOtsu")
    public void global_otsu( Global t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "globalEntropy")
    public void global_entropy( Global t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "localMean")
    public void local_mean( Local t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "localGaussian")
    public void local_gaussian( Local t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "localNiblackFamily", anyImageType = true)
    public void local_niblack( ConvertedToF32 t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "localNiblackFamily", anyImageType = true)
    public void local_sauvola( ConvertedToF32 t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "localNiblackFamily", anyImageType = true)
    public void local_wolf( ConvertedToF32 t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "localNick", anyImageType = true)
    public void local_nick( ConvertedToF32 t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "localOtsu", anyImageType = true)
    public void local_otsu( ConvertedToU8 t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "blockMinMax")
    public void block_min_max( Block t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "blockMean")
    public void block_mean( Block t ) { t.process(); }

    @Benchmark @Hook(type = BOverrideFactoryThresholdBinary.class, field = "blockOtsu")
    public void block_otsu( Converting t ) { t.process(); }
}
