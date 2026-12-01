package org.boofcpp.derivative;

import boofcv.alg.filter.derivative.BOverrideGradient;
import boofcv.alg.filter.derivative.DerivativeType;
import boofcv.alg.filter.derivative.GImageDerivativeOps;
import boofcv.alg.filter.derivative.GradientThree;
import boofcv.alg.misc.GImageMiscOps;
import boofcv.core.image.border.FactoryImageBorder;
import boofcv.struct.border.BorderType;
import boofcv.struct.border.ImageBorder_S32;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayS16;
import boofcv.struct.image.GrayS32;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;
import org.boofcpp.BoofCPPStrict;
import org.boofcpp.testing.BoofCPPStandardJUnit;
import org.boofcpp.testing.NativeSingleThreaded;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.boofcpp.testing.BoofCPPTesting.assertConcurrentToggle;
import static org.boofcpp.testing.BoofCPPTesting.singleThreaded;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/// NativeGradient against BoofCV's Java code. The C++ tests cover the arithmetic, so a few cases per gradient
@SuppressWarnings({"rawtypes", "unchecked"})
@ExtendWith(NativeSingleThreaded.class)
public class TestNativeGradient extends BoofCPPStandardJUnit {
    static {
        BoofCPPStrict.loadlib();
    }

    private static final BorderType[] BORDERS = {BorderType.SKIP, BorderType.EXTENDED, BorderType.REFLECT,
            BorderType.WRAP, BorderType.ZERO};

    @AfterEach void clearHook() {
        BOverrideGradient.gradient = null;
    }

    /// Every gradient, input type and border, through BoofCV with the hook registered. Pixels without a border are
    /// left alone by both
    @Test void compareToJava() {
        for (DerivativeType type : DerivativeType.values()) {
            for (Class imageType : new Class[]{GrayU8.class, GrayS16.class, GrayF32.class}) {
                Class derivType = imageType == GrayF32.class ? GrayF32.class : GrayS16.class;
                for (BorderType border : BORDERS) {
                    for (int[] shape : new int[][]{{31, 22}, {2, 3}}) {
                        ImageGray input = imageType == GrayU8.class ?
                                randomSubImage(imageType, shape[0], shape[1], 0, 255) :
                                randomSubImage(imageType, shape[0], shape[1], -1000, 1000);
                        compare(input, derivType, ( dx, dy ) -> GImageDerivativeOps.gradient(type, input, dx, dy,
                                border), type + " " + imageType.getSimpleName() + " " + border);
                    }
                }
            }
        }
    }

    /// GradientThree's integer derivatives of GrayU8
    @Test void compareThreeS32() {
        var input = (GrayU8)randomSubImage(GrayU8.class, 31, 22, 0, 255);
        compare(input, GrayS32.class, ( dx, dy ) -> GradientThree.process(input, (GrayS32)dx, (GrayS32)dy,
                (ImageBorder_S32)FactoryImageBorder.wrap(BorderType.REFLECT, input)), "THREE S32");
    }

    /// BoofCV throws for 1D kernels with a border if the image is less than 2 pixels wide or tall. So does the hook,
    /// and BoofCV then runs its own code, which throws
    @Test void tooSmallThrows() {
        var hook = new NativeGradient();
        var input = new GrayU8(1, 5);
        for (DerivativeType type : new DerivativeType[]{DerivativeType.THREE, DerivativeType.TWO_0, DerivativeType.TWO_1}) {
            assertThrows(RuntimeException.class, () -> hook.process(type, input, new GrayS16(1, 5), new GrayS16(1, 5),
                    BorderType.REFLECT));
        }
    }

    /// Each native function runs the _MT code with more than one thread. They share one switch
    @Test void concurrentToggle() {
        var hook = new NativeGradient();
        var input = (GrayF32)randomSubImage(GrayF32.class, 40, 30, 0, 100);
        assertConcurrentToggle(true, () -> hook.process(DerivativeType.SOBEL, input, new GrayF32(40, 30),
                new GrayF32(40, 30), BorderType.REFLECT));
        assertConcurrentToggle(true, () -> hook.process(DerivativeType.TWO_0, input, new GrayF32(40, 30),
                new GrayF32(40, 30), BorderType.REFLECT));
    }

    interface Gradient {
        void process( ImageGray dx, ImageGray dy );
    }

    /// BoofCV's single threaded Java code against the same call with the hook registered. The outputs start filled
    /// with a value no gradient produces here, so pixels left alone are compared too
    private void compare( ImageGray input, Class derivType, Gradient gradient, String what ) {
        ImageGray expectedX = derivImage(derivType, input), expectedY = derivImage(derivType, input);
        ImageGray foundX = derivImage(derivType, input), foundY = derivImage(derivType, input);
        BOverrideGradient.gradient = null;
        singleThreaded(() -> gradient.process(expectedX, expectedY));
        // counts the calls the hook processed, since BoofCV runs its own code if the hook throws
        var processed = new int[1];
        var hook = new NativeGradient();
        BOverrideGradient.gradient = ( type, in, dx, dy, border ) -> {
            hook.process(type, in, dx, dy, border);
            processed[0]++;
        };
        gradient.process(foundX, foundY);
        assertEquals(1, processed[0], what);
        assertMatches(expectedX, foundX);
        assertMatches(expectedY, foundY);
    }

    private static ImageGray derivImage( Class type, ImageGray input ) {
        ImageGray image = (ImageGray)ImageGray.create(type, input.width, input.height);
        GImageMiscOps.fill(image, 1234);
        return image;
    }
}
