package org.boofcpp.examples;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.alg.filter.blur.BlurImageOps;
import boofcv.alg.misc.ImageMiscOps;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayU8;
import org.boofcpp.BoofCPPStrict;

import java.util.Arrays;
import java.util.Random;

/// Shows how to load the native ops, and that they're used, by timing each op with Java and then with C++.
/// First it runs the Java implementation then it loads the C++ implementation and runs each op again.
public class ExampleLoadNative {
    public static void main( String[] args ) {
        GrayU8 image = new GrayU8(3000, 4000);
        ImageMiscOps.fillUniform(image, new Random(42), 0, 256);

        // Run the ops using default Java implementations
        double javaThreshold = threshold(image);
        double javaGaussian = gaussian(image);

        // Load the 'strict' C++ implementation, should be bit for bit identical to Java
        BoofCPPStrict.initialize();

        // Run each op again, now with C++, and print both times
        print("local mean threshold", javaThreshold, threshold(image));
        print("gaussian blur", javaGaussian, gaussian(image));

        // Note: C++ isn't faster in every situation, see ExampleHookProfile for how you should handle this.
    }

    /// Median milliseconds of a local mean threshold. BoofCV's factory picks the native version when the filter is
    /// created, so it's created here, after the hooks were registered
    static double threshold( GrayU8 image ) {
        InputToBinary<GrayU8> threshold = FactoryThresholdBinary.localMean(
                ConfigLength.fixed(21), 0.95, true, GrayU8.class);
        GrayU8 binary = new GrayU8(image.width, image.height);
        return processingTime(() -> threshold.process(image, binary));
    }

    /// Median milliseconds of a Gaussian blur with radius 5
    static double gaussian( GrayU8 image ) {
        GrayU8 blurred = new GrayU8(image.width, image.height);
        GrayU8 storage = new GrayU8(image.width, image.height);
        return processingTime(() -> BlurImageOps.gaussian(image, blurred, -1, 5, storage));
    }

    /// Median of 20 runs, after 20 more that let the JIT compile BoofCV's Java code
    static double processingTime( Runnable op ) {
        for (int i = 0; i < 20; i++)
            op.run();
        double[] ms = new double[20];
        for (int i = 0; i < ms.length; i++) {
            long start = System.nanoTime();
            op.run();
            ms[i] = (System.nanoTime() - start)*1e-6;
        }
        Arrays.sort(ms);
        return ms[ms.length/2];
    }

    static void print( String op, double java, double boofcpp ) {
        System.out.printf("%-21s Java %6.2f ms, BoofCPP %6.2f ms, %.1fx faster%n", op + ":", java, boofcpp,
                java/boofcpp);
    }
}
