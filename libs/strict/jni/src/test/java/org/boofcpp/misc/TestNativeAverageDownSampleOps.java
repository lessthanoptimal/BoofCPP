package org.boofcpp.misc;

import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayF64;
import boofcv.struct.image.GrayS16;
import boofcv.struct.image.GrayS32;
import boofcv.struct.image.GrayS8;
import boofcv.struct.image.GrayU16;
import boofcv.struct.image.GrayU8;
import org.boofcpp.BoofCPPStrict;
import org.boofcpp.testing.NativeAverageDownSampleChecks;
import org.junit.jupiter.api.Test;

import static org.boofcpp.testing.BoofCPPTesting.assertConcurrentToggle;

/// The average down sampling checks shared with the other variants. Strict supports every type BoofCV does
public class TestNativeAverageDownSampleOps extends NativeAverageDownSampleChecks {
    static {
        BoofCPPStrict.loadlib();
    }

    public TestNativeAverageDownSampleOps() {
        super(new NativeAverageDownSampleOps(), GrayU8.class, GrayS8.class, GrayU16.class, GrayS16.class, GrayS32.class,
                GrayF32.class, GrayF64.class);
    }

    /// Runs the _MT code with more than one thread, through each native function's switch
    @Test void concurrentToggle() {
        var ops = new NativeAverageDownSampleOps();
        var input = (GrayU8)randomSubImage(GrayU8.class, 40, 30, 0, 200);
        var middle = (GrayF32)randomSubImage(GrayF32.class, 25, 30, 0, 200);
        assertConcurrentToggle(true, () -> ops.processDown(input, 3, new GrayU8(14, 10)));
        assertConcurrentToggle(true, () -> ops.processDown(input, false, new GrayU8(25, 20), null));
        assertConcurrentToggle(true, () -> ops.processHorizontal(input, false, new GrayF32(25, 30)));
        assertConcurrentToggle(true, () -> ops.processVertical(middle, false, new GrayU8(25, 20)));
    }
}
