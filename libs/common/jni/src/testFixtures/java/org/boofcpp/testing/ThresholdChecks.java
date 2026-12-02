package org.boofcpp.testing;

import boofcv.BoofTesting;
import boofcv.abst.filter.binary.InputToBinary;
import boofcv.alg.misc.GImageMiscOps;
import boofcv.core.image.GeneralizedImageOps;
import boofcv.override.BOverrideManager;
import boofcv.override.BOverrideUnsupportedException;
import boofcv.struct.ConfigLength;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/// Base of the checks of a variant's thresholding filters, which BoofCV creates through BOverrideFactoryThresholdBinary.
/// The binary images must be identical to BoofCV's
@SuppressWarnings({"rawtypes", "unchecked"})
public abstract class ThresholdChecks extends BoofCPPStandardJUnit {
    protected final Class[] imageTypes;
    /// Registers the variant's hook with BoofCV
    private final Runnable register;

    protected ThresholdChecks( Runnable register, Class... imageTypes ) {
        this.register = register;
        this.imageTypes = imageTypes;
    }

    /// Region width of the local and block thresholds. It doesn't divide input()'s width or height, so the last blocks
    /// are partial
    protected static final ConfigLength REGION = ConfigLength.fixed(7);

    /// The variant's filter for 'type' with typical arguments
    protected abstract InputToBinary create( Class type );

    /// BoofCV's filter for 'type', from its factory, with the arguments of [#create]
    protected abstract InputToBinary createBoofCV( Class type );

    @AfterEach
    public void clearHooks() {
        BOverrideManager.clear();
    }

    /// Types the variant doesn't support return null or throw BOverrideUnsupportedException, so BoofCV uses its own
    /// filter
    @Test public void unsupportedTypesDecline() {
        for (Class type : BoofCPPTesting.unsupported(imageTypes)) {
            InputToBinary filter;
            try {
                filter = create(type);
            } catch (BOverrideUnsupportedException ignore) {
                continue;
            }
            assertNull(filter, type.getSimpleName());
        }
    }

    /// The image type each case is compared with BoofCV's in. The other types are identical by construction: the native
    /// code is the same for every type, with C++ tests of each, or BoofCV converts them to a type that's tested. They're
    /// compared once each in [#otherTypes], only so that the unit tests stay fast
    protected Class fullPassType() {
        return imageTypes[0];
    }

    /// A 401 by 297 sub-image of 'type' with values in [0, 255]. The odd size leaves partial blocks, and a sub-image's
    /// offset and stride also cover whole images
    protected ImageGray input( Class type ) {
        ImageGray input = GeneralizedImageOps.createSingleBand(type, 401, 297);
        GImageMiscOps.fillUniform(input, rand, 0, 255);
        return BoofTesting.createSubImageOf(input);
    }

    /// One case with each supported type other than [#fullPassType]
    @Test public void otherTypes() {
        for (Class type : imageTypes) {
            if (type != fullPassType())
                compare(input(type), () -> create(type), () -> createBoofCV(type));
        }
    }

    /// Compares the variant's filter with BoofCV's, both called directly and created by BoofCV's factory with the
    /// variant's hook registered
    ///
    /// @param variant Creates the variant's filter
    /// @param factory Creates a filter with BoofCV's factory
    protected void compare( ImageGray input, Supplier<InputToBinary> variant, Supplier<InputToBinary> factory ) {
        BOverrideManager.clear();
        InputToBinary boofcv = factory.get();
        InputToBinary hooked;
        try {
            register.run();
            hooked = factory.get();
        } finally {
            BOverrideManager.clear();
        }
        InputToBinary direct = variant.get();
        assertEquals(direct.getClass(), hooked.getClass(), "BoofCV's factory didn't use the hook");

        GrayU8 expected = new GrayU8(input.width, input.height);
        boofcv.process(input, expected);
        for (InputToBinary filter : new InputToBinary[]{direct, hooked}) {
            GrayU8 found = new GrayU8(1, 1);
            filter.process(input, found);
            BoofCPPTesting.assertIdentical(expected, found);
        }
    }
}
