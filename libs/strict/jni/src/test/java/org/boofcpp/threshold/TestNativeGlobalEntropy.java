package org.boofcpp.threshold;

import boofcv.struct.image.GrayU8;
import org.boofcpp.BoofCPPStrict;
import org.boofcpp.testing.NativeGlobalEntropyChecks;
import org.boofcpp.testing.NativeSingleThreaded;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.boofcpp.testing.BoofCPPTesting.assertConcurrentToggle;

/// The global entropy threshold checks shared with the other variants, single threaded
@ExtendWith(NativeSingleThreaded.class)
public class TestNativeGlobalEntropy extends NativeGlobalEntropyChecks {
    static {
        BoofCPPStrict.loadlib();
    }

    public TestNativeGlobalEntropy() {
        super(NativeGlobalBinaryFilter::entropy, NativeThresholdBase.GLOBAL_TYPES);
    }

    /// Runs the _MT code with more than one thread
    @Test void concurrentToggle() {
        var filter = NativeGlobalBinaryFilter.entropy(0, 255, 1.0, true, GrayU8.class);
        var input = (GrayU8)randomSubImage(GrayU8.class, 40, 30, 0, 200);
        assertConcurrentToggle(true, () -> filter.process(input, new GrayU8(40, 30)));
    }
}
