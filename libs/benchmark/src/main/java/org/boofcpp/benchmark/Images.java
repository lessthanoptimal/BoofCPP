package org.boofcpp.benchmark;

import boofcv.core.image.GConvertImage;
import boofcv.core.image.GeneralizedImageOps;
import boofcv.io.image.ConvertBufferedImage;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageDataType;
import boofcv.struct.image.ImageGray;
import org.boofcpp.testing.BenchmarkUtils;

/// Input images of the benchmarks
public class Images {
    /// The test image, BenchmarkUtils.TEST_IMAGE, which [#testImage] and [#stereoPair] use. It's loaded the first time
    /// it's needed, unless it was set before, e.g. on Android, which can't load it with ImageIO
    public static GrayU8 testGray;

    /// The test image as an image of 'type', e.g. "U8"
    public static ImageGray testImage( String type ) {
        loadTestGray();
        ImageGray image = GeneralizedImageOps.createSingleBand(ImageDataType.valueOf(type), testGray.width,
                testGray.height);
        GConvertImage.convert(testGray, image);
        return image;
    }

    /// BenchmarkUtils.stereoPair() of the test image as images of 'type', e.g. "U16"
    public static ImageGray[] stereoPair( String type ) {
        loadTestGray();
        GrayU8[] pair = BenchmarkUtils.stereoPair(testGray);
        var ret = new ImageGray[2];
        for (int i = 0; i < 2; i++) {
            ret[i] = GeneralizedImageOps.createSingleBand(ImageDataType.valueOf(type), pair[i].width, pair[i].height);
            GConvertImage.convert(pair[i], ret[i]);
        }
        return ret;
    }

    private static void loadTestGray() {
        if (testGray == null)
            testGray = ConvertBufferedImage.convertFrom(BenchmarkUtils.loadImage(BenchmarkUtils.TEST_IMAGE),
                    (GrayU8)null);
    }
}
