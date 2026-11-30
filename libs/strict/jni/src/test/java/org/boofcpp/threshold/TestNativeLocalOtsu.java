package org.boofcpp.threshold;

import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayU8;
import org.boofcpp.BoofCPPStrict;
import org.boofcpp.testing.BoofCPPTesting;
import org.boofcpp.testing.NativeLocalOtsuChecks;
import org.boofcpp.testing.NativeSingleThreaded;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.boofcpp.testing.BoofCPPTesting.assertConcurrentToggle;

/// The local Otsu threshold checks shared with the other variants, single threaded
@ExtendWith(NativeSingleThreaded.class)
public class TestNativeLocalOtsu extends NativeLocalOtsuChecks {
    static {
        BoofCPPStrict.loadlib();
    }

    public TestNativeLocalOtsu() {
        super(NativeLocalOtsu::create, BoofCPPTesting.GRAY_TYPES);
    }

    /// Runs the _MT code with more than one thread
    @Test void concurrentToggle() {
        var filter = new NativeLocalOtsu(false, ConfigLength.fixed(5), 0, 1.0, true);
        var input = (GrayU8)randomSubImage(GrayU8.class, 40, 30, 0, 200);
        assertConcurrentToggle(true, () -> filter.process(input, new GrayU8(40, 30)));
    }
}
