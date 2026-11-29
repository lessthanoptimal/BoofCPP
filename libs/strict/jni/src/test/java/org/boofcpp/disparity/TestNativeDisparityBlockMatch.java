package org.boofcpp.disparity;

import boofcv.factory.disparity.BOverrideStereoDisparity;
import boofcv.factory.disparity.ConfigDisparityBM;
import boofcv.factory.disparity.DisparityError;
import boofcv.factory.disparity.FactoryStereoDisparity;
import boofcv.override.BOverrideManager;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayU8;
import org.boofcpp.BoofCPPStrict;
import org.boofcpp.ConfigHookSelection;
import org.boofcpp.HookSelector;
import org.boofcpp.HookTimes;
import org.boofcpp.testing.BoofCPPTesting;
import org.boofcpp.testing.NativeDisparityBlockMatchChecks;
import org.boofcpp.testing.NativeSingleThreaded;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

import static org.boofcpp.testing.BoofCPPTesting.assertConcurrentToggle;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// The block matching checks shared with the other variants, single threaded
@ExtendWith(NativeSingleThreaded.class)
public class TestNativeDisparityBlockMatch extends NativeDisparityBlockMatchChecks {
    static {
        BoofCPPStrict.loadlib();
    }

    public TestNativeDisparityBlockMatch() {
        super(NativeDisparityBlockMatch::create, BoofCPPTesting.GRAY_TYPES);
    }

    /// HookSelector decides block matching for each error type: native SAD, where it's faster, and Java NCC
    @Test void selectedByError() {
        String hook = BOverrideStereoDisparity.class.getName() + ".opCreateBlockMatch";
        var times = new HookTimes();
        times.keys.put(hook, List.of("error"));
        for (String[] e : new String[][]{{"SAD", "java", "10"}, {"SAD", "strict", "5"}, {"NCC", "java", "10"},
                {"NCC", "strict", "12"}}) {
            times.times.add(new HookTimes.Time(hook, "DisparityBlockMatch.match", "error=" + e[0] + " type=U8", 1,
                    e[1], Double.parseDouble(e[2])));
        }
        var config = new ConfigHookSelection();
        config.onMismatch = ConfigHookSelection.OnMismatch.USE_ANYWAY;
        try {
            HookSelector.initialize(config, times, BoofCPPStrict.LIBRARY);
            var bm = new ConfigDisparityBM();
            bm.errorType = DisparityError.SAD;
            assertTrue(FactoryStereoDisparity.blockMatch(bm, GrayU8.class, GrayF32.class)
                    instanceof NativeDisparityBlockMatch);
            bm.errorType = DisparityError.NCC;
            assertFalse(FactoryStereoDisparity.blockMatch(bm, GrayU8.class, GrayF32.class)
                    instanceof NativeDisparityBlockMatch);
        } finally {
            BOverrideManager.clear();
        }
    }

    /// Runs the _MT code with more than one thread
    @Test void concurrentToggle() {
        var config = new ConfigDisparityBM();
        config.errorType = DisparityError.SAD;
        config.disparityRange = 20;
        config.subpixel = false;

        var left = (GrayU8)randomSubImage(GrayU8.class, 40, 30, 0, 255);
        var right = (GrayU8)randomSubImage(GrayU8.class, 40, 30, 0, 255);
        var algU8 = NativeDisparityBlockMatch.create(config, GrayU8.class, GrayU8.class);
        assertConcurrentToggle(true, () -> algU8.process(left, right));
    }
}
