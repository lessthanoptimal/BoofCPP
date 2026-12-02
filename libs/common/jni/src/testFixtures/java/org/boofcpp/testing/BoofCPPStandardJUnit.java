package org.boofcpp.testing;

import boofcv.BoofTesting;
import boofcv.alg.misc.GImageMiscOps;
import boofcv.core.image.GeneralizedImageOps;
import boofcv.override.BOverrideFailures;
import boofcv.override.BOverrideManager;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertTrue;

/// Every JUnit test class extends this, which TestEnforceCodeStandards checks in each module
public class BoofCPPStandardJUnit {
    protected final Random rand = new Random(23423);

    /// Tolerance of the variant being tested. Strict's results must be identical, so a fast test class sets it
    protected Tolerance tolerance = Tolerance.IDENTICAL;

    @BeforeEach void resetOverrideFailures() {
        overrideFailures().values().forEach(BOverrideFailures::reset);
    }

    /// A hook that throws anything but BOverrideUnsupportedException has failed, and BoofCV quietly used its Java code
    /// instead. No test may leave such a failure in any BoofCV override class
    @AfterEach void noOverrideFailures() {
        List<String> failed = new ArrayList<>();
        overrideFailures().forEach(( name, failures ) -> {
            if (failures.getCount() > 0)
                failed.add(name + " " + failures.getCount() + " times, last " + failures.getLast());
            failures.reset();
        });
        assertTrue(failed.isEmpty(), "Hooks failed: " + failed);
    }

    /// The failures of each registered BoofCV override class that has them, by class name
    private static Map<String, BOverrideFailures> overrideFailures() {
        Map<String, BOverrideFailures> found = new TreeMap<>();
        List<Class> registered = new ArrayList<>(BOverrideManager.list);
        for (Class<?> type : registered) {
            try {
                Field field = type.getField("failures");
                found.put(type.getSimpleName(), (BOverrideFailures)field.get(null));
            } catch (NoSuchFieldException ignore) {
                // its overrides can't fail quietly
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return found;
    }

    /// Results must be within 'tolerance'. See [BoofCPPTesting#assertMatches(ImageGray, ImageGray, Tolerance, double)]
    protected void assertMatches( ImageGray<?> expected, ImageGray<?> found ) {
        BoofCPPTesting.assertMatches(expected, found, tolerance, 1.0);
    }

    /// Results must be within 'tolerance' with the given scale. See CodeStandards.md, Testing Fast, before changing
    /// the scale
    protected void assertMatches( ImageGray<?> expected, ImageGray<?> found, double scale ) {
        BoofCPPTesting.assertMatches(expected, found, tolerance, scale);
    }

    /// Image with uniform random values in [min, max]. It's a sub-image, so its offset and stride aren't the defaults
    protected ImageGray randomSubImage( Class type, int width, int height, double min, double max ) {
        ImageGray input = GeneralizedImageOps.createSingleBand(type, width, height);
        GImageMiscOps.fillUniform(input, rand, min, max);
        return BoofTesting.createSubImageOf(input);
    }
}
