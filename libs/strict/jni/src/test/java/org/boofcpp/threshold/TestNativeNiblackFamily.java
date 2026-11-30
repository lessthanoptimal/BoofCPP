package org.boofcpp.threshold;

import boofcv.alg.filter.binary.ThresholdNiblackFamily;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayU8;
import org.boofcpp.BoofCPPStrict;
import org.boofcpp.testing.BoofCPPTesting;
import org.boofcpp.testing.NativeNiblackFamilyChecks;
import org.boofcpp.testing.NativeSingleThreaded;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.boofcpp.testing.BoofCPPTesting.assertConcurrentToggle;

/// The Niblack family threshold checks shared with the other variants, single threaded
@ExtendWith(NativeSingleThreaded.class)
public class TestNativeNiblackFamily extends NativeNiblackFamilyChecks {
    static {
        BoofCPPStrict.loadlib();
    }

    public TestNativeNiblackFamily() {
        super(NativeNiblackFamily::create, BoofCPPTesting.grayTypesStartingWith(GrayF32.class));
    }

    /// Runs the _MT code with more than one thread
    @Test void concurrentToggle() {
        var filter = new NativeNiblackFamily(ThresholdNiblackFamily.Variant.SAUVOLA, ConfigLength.fixed(5), 0.3f, true);
        var input = (GrayF32)randomSubImage(GrayF32.class, 40, 30, 0, 200);
        assertConcurrentToggle(true, () -> filter.process(input, new GrayU8(40, 30)));
    }
}
