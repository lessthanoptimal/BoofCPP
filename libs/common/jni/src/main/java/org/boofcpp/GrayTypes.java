package org.boofcpp;

import boofcv.struct.image.*;

/// Numbers of the gray image types, the native code's GrayType
public class GrayTypes {
    /// Gray image types in the order of their numbers
    private static final Class<?>[] TYPES = {GrayU8.class, GrayS8.class, GrayU16.class, GrayS16.class, GrayS32.class,
            GrayS64.class, GrayF32.class, GrayF64.class};

    /// The number of a gray image type, or -1 if it isn't one
    public static int code( Class<?> imageType ) {
        for (int i = 0; i < TYPES.length; i++) {
            if (TYPES[i] == imageType)
                return i;
        }
        return -1;
    }
}
