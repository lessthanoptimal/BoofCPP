package org.boofcpp.benchmark.derivative;

import boofcv.alg.filter.derivative.BOverrideGradient;
import boofcv.alg.filter.derivative.DerivativeType;
import boofcv.alg.filter.derivative.GradientPrewitt;
import boofcv.alg.filter.derivative.GradientScharr;
import boofcv.alg.filter.derivative.GradientSobel;
import boofcv.alg.filter.derivative.GradientThree;
import boofcv.alg.filter.derivative.GradientTwo0;
import boofcv.alg.filter.derivative.GradientTwo1;
import boofcv.core.image.border.FactoryImageBorder;
import boofcv.struct.border.BorderType;
import boofcv.struct.border.ImageBorder;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayS16;
import boofcv.struct.image.ImageGray;
import org.boofcpp.benchmark.Hook;
import org.boofcpp.benchmark.Images;
import org.boofcpp.benchmark.ImplementationBenchmark;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.BenchmarkParams;

/// Image gradients of the test image through each gradient class's process(), with a reflected border
@State(Scope.Benchmark)
@SuppressWarnings({"rawtypes", "unchecked"})
public class GradientBenchmark extends ImplementationBenchmark {
    @Param({"PREWITT", "SOBEL", "SCHARR", "THREE", "TWO_0", "TWO_1"})
    public String derivative;

    @Param({"U8", "S16", "F32"})
    public String type;

    ImageGray input, derivX, derivY;
    ImageBorder border;
    Runnable gradient;

    @Setup public void setup( BenchmarkParams params ) {
        setupImplementation(params);
        input = Images.testImage(type);
        // integer images give GrayS16 derivatives
        Class derivType = type.equals("F32") ? GrayF32.class : GrayS16.class;
        derivX = (ImageGray)ImageGray.create(derivType, input.width, input.height);
        derivY = (ImageGray)ImageGray.create(derivType, input.width, input.height);
        border = FactoryImageBorder.wrap(BorderType.REFLECT, input);
        DerivativeType op = DerivativeType.valueOf(derivative);
        gradient = switch (op) {
            case PREWITT -> () -> GradientPrewitt.process(input, derivX, derivY, border);
            case SOBEL -> () -> GradientSobel.process(input, derivX, derivY, border);
            case SCHARR -> () -> GradientScharr.process(input, derivX, derivY, border);
            case THREE -> () -> GradientThree.process(input, derivX, derivY, border);
            case TWO_0 -> () -> GradientTwo0.process(input, derivX, derivY, border);
            case TWO_1 -> () -> GradientTwo1.process(input, derivX, derivY, border);
        };
        checkHandled(BOverrideGradient.invokeNative(op, input, derivX, derivY, border));
    }

    @Benchmark @Hook(type = BOverrideGradient.class, field = "gradient", by = "derivative")
    public void gradient() { gradient.run(); }
}
