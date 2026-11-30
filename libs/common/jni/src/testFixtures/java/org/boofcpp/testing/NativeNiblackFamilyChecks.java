package org.boofcpp.testing;

import boofcv.abst.filter.binary.InputToBinary;
import boofcv.alg.filter.binary.ThresholdNiblackFamily.Variant;
import boofcv.alg.misc.ImageStatistics;
import boofcv.factory.filter.binary.BOverrideFactoryThresholdBinary;
import boofcv.factory.filter.binary.FactoryThresholdBinary;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/// Checks of a variant's Niblack, Sauvola and Wolf-Jolion thresholds, shared by every variant. A variant's test class
/// extends this and passes its hook and the image types it supports
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class NativeNiblackFamilyChecks extends ThresholdChecks {
    private final BOverrideFactoryThresholdBinary.LocalNiblackFamily hook;

    protected NativeNiblackFamilyChecks( BOverrideFactoryThresholdBinary.LocalNiblackFamily hook,
                                         Class... imageTypes ) {
        super(() -> BOverrideFactoryThresholdBinary.localNiblackFamily = hook, imageTypes);
        this.hook = hook;
    }

    @Override protected InputToBinary create( Class type ) {
        return hook.handle(Variant.SAUVOLA, REGION, 0.3f, true, type);
    }

    @Override protected InputToBinary createBoofCV( Class type ) {
        return boofcv(Variant.SAUVOLA, REGION, 0.3f, true, type);
    }

    /// Each variant, both directions, and a positive and negative k
    @Test public void compareToBoofCV() {
        ImageGray input = input(fullPassType());
        Class type = input.getClass();
        for (Variant variant : Variant.values()) {
            for (boolean down : new boolean[]{true, false}) {
                for (float k : new float[]{0.3f, -0.2f}) {
                    compare(input, () -> hook.handle(variant, REGION, k, down, type),
                            () -> boofcv(variant, REGION, k, down, type));
                }
            }
        }
    }

    /// Nearly flat pixels around the first pixel, whose variance rounds to a negative number. Its NaN standard
    /// deviation is the maximum, so Sauvola's and Wolf-Jolion's thresholds are all NaN
    @Test public void nanStandardDeviation() {
        var input = (GrayF32)input(GrayF32.class);
        float[][] corner = {{0.100000203f, 0.100000001f, 0.100000203f, 0.100000001f},
                {0.100000098f, 0.100000203f, 0.100000098f, 0.100000098f},
                {0.100000098f, 0.100000203f, 0.100000098f, 0.100000098f},
                {0.100000098f, 0.100000001f, 0.100000001f, 0.100000001f}};
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++)
                input.set(x, y, corner[y][x]);
        }
        for (Variant variant : new Variant[]{Variant.SAUVOLA, Variant.WOLF_JOLION}) {
            compare(input, () -> hook.handle(variant, ConfigLength.fixed(7), 0.3f, true, GrayF32.class),
                    () -> boofcv(variant, ConfigLength.fixed(7), 0.3f, true, GrayF32.class));
            var output = new GrayU8(input.width, input.height);
            boofcv(variant, ConfigLength.fixed(7), 0.3f, true, GrayF32.class).process(input, output);
            assertEquals(0, ImageStatistics.sum(output), variant.name());
        }
    }

    /// A region whose radius is 0 throws, as BoofCV's mean filter does
    @Test public void zeroRadius() {
        ImageGray input = input(fullPassType());
        GrayU8 output = new GrayU8(input.width, input.height);
        Class type = input.getClass();
        assertThrows(RuntimeException.class,
                () -> boofcv(Variant.NIBLACK, ConfigLength.fixed(1), 0.3f, true, type).process(input, output));
        assertThrows(RuntimeException.class,
                () -> hook.handle(Variant.NIBLACK, ConfigLength.fixed(1), 0.3f, true, type).process(input, output));
    }

    /// BoofCV's filter of the variant, from its factory
    private static InputToBinary boofcv( Variant variant, ConfigLength width, float k, boolean down, Class type ) {
        switch (variant) {
            case NIBLACK: return FactoryThresholdBinary.localNiblack(width, down, k, type);
            case SAUVOLA: return FactoryThresholdBinary.localSauvola(width, down, k, type);
            case WOLF_JOLION: return FactoryThresholdBinary.localWolf(width, down, k, type);
            default: throw new IllegalArgumentException("Unknown variant " + variant);
        }
    }
}
