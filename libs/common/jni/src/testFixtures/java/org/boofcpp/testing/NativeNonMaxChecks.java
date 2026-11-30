package org.boofcpp.testing;

import boofcv.abst.feature.detect.extract.ConfigExtract;
import boofcv.abst.feature.detect.extract.NonMaxSuppression;
import boofcv.factory.feature.detect.extract.BOverrideFactoryFeatureExtractor;
import boofcv.factory.feature.detect.extract.FactoryFeatureExtractor;
import boofcv.override.BOverrideManager;
import boofcv.struct.QueueCorner;
import boofcv.struct.image.GrayF32;
import georegression.struct.packed.PackedArrayPoint2D_I16;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/// Checks of a variant's non-maximum suppression, shared by every variant. A variant's test class extends this and
/// passes its hook. The points and their order must be identical to BoofCV's
public abstract class NativeNonMaxChecks extends BoofCPPStandardJUnit {
    private final BOverrideFactoryFeatureExtractor.NonMax hook;

    protected NativeNonMaxChecks( BOverrideFactoryFeatureExtractor.NonMax hook ) {
        this.hook = hook;
    }

    @AfterEach public void clearHooks() {
        BOverrideManager.clear();
    }

    /// A 301 by 197 sub-image with whole numbers, so that neighbors tie
    GrayF32 intensity() {
        var image = (GrayF32)randomSubImage(GrayF32.class, 301, 197, -20, 20);
        for (int y = 0; y < image.height; y++) {
            for (int x = 0; x < image.width; x++)
                image.set(x, y, Math.round(image.get(x, y)));
        }
        return image;
    }

    /// Both rules and every type of extreme, then the radius, border and an intensity scale, each changed alone
    @Test public void compareToBoofCV() {
        GrayF32 intensity = intensity();
        for (boolean strict : new boolean[]{true, false}) {
            for (int type = 0; type < 3; type++) {
                ConfigExtract config = new ConfigExtract(2, 3.0f, 0, strict, type != 1, type != 0);
                compare(intensity, config, 1.0f);
            }
        }
        compare(intensity, new ConfigExtract(5, 3.0f, 0, true, true, true), 1.0f);
        compare(intensity, new ConfigExtract(2, 3.0f, 7, true, true, true), 1.0f);
        compare(intensity, new ConfigExtract(2, 3.0f, 0, true, true, true), 0.6f);
    }

    /// Points stored in a PackedArrayPoint2D_I16, which the native code fills directly
    @Test public void packed() {
        GrayF32 intensity = intensity();
        ConfigExtract config = new ConfigExtract(2, 3.0f, 0, false, true, true);
        PackedArrayPoint2D_I16 expectedMin = new PackedArrayPoint2D_I16(), expectedMax = new PackedArrayPoint2D_I16();
        PackedArrayPoint2D_I16 foundMin = new PackedArrayPoint2D_I16(), foundMax = new PackedArrayPoint2D_I16();
        foundMin.append(1, 2);
        process(() -> FactoryFeatureExtractor.nonmaxPack16(config, 1.0f), intensity, expectedMin, expectedMax);
        BOverrideFactoryFeatureExtractor.nonmax = hook;
        process(() -> FactoryFeatureExtractor.nonmaxPack16(config, 1.0f), intensity, foundMin, foundMax);
        assertTrue(expectedMax.size() > 0);
        assertTrue(expectedMin.isEquals(foundMin));
        assertTrue(expectedMax.isEquals(foundMax));
    }

    /// The storage of a detected type can't be null
    @Test public void nullStorage() {
        BOverrideFactoryFeatureExtractor.nonmax = hook;
        NonMaxSuppression<QueueCorner> alg = FactoryFeatureExtractor.nonmax(new ConfigExtract(), 1.0f);
        assertThrows(NullPointerException.class,
                () -> alg.process(intensity(), null, null, null, null));
    }

    void compare( GrayF32 intensity, ConfigExtract config, float intensityScale ) {
        QueueCorner expectedMin = new QueueCorner(), expectedMax = new QueueCorner();
        QueueCorner foundMin = new QueueCorner(), foundMax = new QueueCorner();
        foundMax.append(1, 2);
        BOverrideManager.clear();
        process(() -> FactoryFeatureExtractor.nonmax(config, intensityScale), intensity, expectedMin, expectedMax);
        BOverrideFactoryFeatureExtractor.nonmax = hook;
        NonMaxSuppression<QueueCorner> hooked = FactoryFeatureExtractor.nonmax(config, intensityScale);
        assertEquals(hook.handle(config, intensityScale).getClass(), hooked.getClass(),
                "BoofCV's factory didn't use the hook");
        process(() -> hooked, intensity, foundMin, foundMax);
        BOverrideManager.clear();

        String name = "strict=" + config.useStrictRule + " min=" + config.detectMinimums + " max=" +
                config.detectMaximums + " radius=" + config.radius + " border=" + config.ignoreBorder;
        assertTrue(expectedMax.size + expectedMin.size > 0, name);
        assertEquals(expectedMin.size, foundMin.size, name);
        assertEquals(expectedMax.size, foundMax.size, name);
        for (int i = 0; i < expectedMin.size; i++)
            assertTrue(foundMin.get(i).isIdentical(expectedMin.get(i).x, expectedMin.get(i).y), name);
        for (int i = 0; i < expectedMax.size; i++)
            assertTrue(foundMax.get(i).isIdentical(expectedMax.get(i).x, expectedMax.get(i).y), name);
    }

    /// Storage of a type that isn't detected is passed too, so it's reset
    static <S> void process( Supplier<NonMaxSuppression<S>> create, GrayF32 intensity, S min, S max ) {
        create.get().process(intensity, null, null, min, max);
    }
}
