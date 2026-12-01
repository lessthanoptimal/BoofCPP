package org.boofcpp.feature;

import boofcv.abst.feature.detect.extract.ConfigExtract;
import boofcv.struct.QueueCorner;
import boofcv.struct.image.GrayF32;
import org.boofcpp.BoofCPPStrict;
import org.boofcpp.testing.NativeNonMaxChecks;
import org.boofcpp.testing.NativeSingleThreaded;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.boofcpp.testing.BoofCPPTesting.assertConcurrentToggle;

/// The non-maximum suppression checks shared with the other variants, single threaded
@ExtendWith(NativeSingleThreaded.class)
public class TestNativeNonMaxBlock extends NativeNonMaxChecks {
    static {
        BoofCPPStrict.loadlib();
    }

    public TestNativeNonMaxBlock() {
        super(NativeNonMaxBlock::create);
    }

    /// Runs the _MT code with more than one thread, with a radius below and at the two pass search's
    @Test void concurrentToggle() {
        var intensity = (GrayF32)randomSubImage(GrayF32.class, 40, 30, 0, 200);
        for (int radius : new int[]{1, 4}) {
            var config = new ConfigExtract();
            config.radius = radius;
            NativeNonMaxBlock<QueueCorner> alg = NativeNonMaxBlock.create(config, 1.0f);
            alg.storageAccess(QueueCorner::append, QueueCorner::reset);
            assertConcurrentToggle(true, () -> alg.process(intensity, null, null, null, new QueueCorner()));
        }
    }
}
