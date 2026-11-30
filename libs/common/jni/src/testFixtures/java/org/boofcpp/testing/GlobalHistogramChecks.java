package org.boofcpp.testing;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.alg.misc.GImageMiscOps;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.Test;

/// Checks shared by the global thresholds selected from the image's histogram, Otsu's and the maximum entropy one
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class GlobalHistogramChecks extends ThresholdChecks {
    protected GlobalHistogramChecks( Runnable register, Class... imageTypes ) {
        super(register, imageTypes);
    }

    /// The variant's filter, through its hook
    protected abstract InputToBinary create( int minValue, int maxValue, double scale, boolean down, Class type );

    /// BoofCV's filter, from its factory
    protected abstract InputToBinary createBoofCV( int minValue, int maxValue, double scale, boolean down, Class type );

    @Override protected InputToBinary create( Class type ) {
        return create(0, 255, 0.95, true, type);
    }

    @Override protected InputToBinary createBoofCV( Class type ) {
        return createBoofCV(0, 255, 0.95, true, type);
    }

    /// Bounds which start at 0 or shift the histogram, scales of 1, 0, which BoofCV treats specially when thresholding
    /// up, and 3, which moves the threshold above the pixel range, both directions
    @Test public void compareToBoofCV() {
        ImageGray input = input(fullPassType());
        Class type = input.getClass();
        for (int[] range : new int[][]{{0, 255}, {20, 200}}) {
            GImageMiscOps.fillUniform(input, rand, range[0], range[1]);
            for (double scale : new double[]{1.0, 0.0, 3.0}) {
                for (boolean down : new boolean[]{true, false}) {
                    compare(input, () -> create(range[0], range[1], scale, down, type),
                            () -> createBoofCV(range[0], range[1], scale, down, type));
                }
            }
        }
    }
}
