#include "gtest/gtest.h"
#include <algorithm>
#include <cmath>
#include <string>
#include "testing_utils.h"
#include "boofcv/image_misc_ops.h"
#include "boofcv/threshold_local.h"

using namespace std;
using namespace boofcv;

namespace {
    /// Local statistics of BoofCV's ThresholdNiblackFamily.process() and ThresholdNick.process(), each image computed
    /// on its own as BoofCV does
    struct Reference {
        Gray<F32> mean, pow2_mean, stdev;
        uint32_t radius = 0;
        uint32_t nan_stdev = 0;

        Reference( const Gray<F32>& input, const ConfigLength& width ) {
            radius = width.computeI(std::min(input.width, input.height))/2;
            Gray<F32> pow2, mean_pow2, storage;
            BlurImageOps::mean(input, mean, radius, storage);
            PixelMath::pow2(input, pow2);
            BlurImageOps::mean(pow2, pow2_mean, radius, storage);
            PixelMath::pow2(mean, mean_pow2);
            stdev.reshape(input.width, input.height);
            for (uint32_t y = 0; y < input.height; y++) {
                for (uint32_t x = 0; x < input.width; x++) {
                    F32 difference = pow2_mean.at(x, y) - mean_pow2.at(x, y);
                    stdev.at(x, y) = (F32)std::sqrt((double)difference);
                    if (stdev.at(x, y) != stdev.at(x, y))
                        nan_stdev++;
                }
            }
        }
    };

    /// BoofCV's ThresholdNiblackFamily
    Gray<U8> niblack_reference( const Gray<F32>& input, const ConfigLength& width, float k, bool down,
                                NiblackVariant variant ) {
        Reference r(input, width);
        F32 max_stdev = r.stdev.at(0, 0), min_intensity = input.at(0, 0);
        for (uint32_t y = 0; y < input.height; y++) {
            for (uint32_t x = 0; x < input.width; x++) {
                if (r.stdev.at(x, y) > max_stdev) max_stdev = r.stdev.at(x, y);
                if (input.at(x, y) < min_intensity) min_intensity = input.at(x, y);
            }
        }
        Gray<U8> output(input.width, input.height);
        for (uint32_t y = 0; y < input.height; y++) {
            for (uint32_t x = 0; x < input.width; x++) {
                F32 mean = r.mean.at(x, y), stdev = r.stdev.at(x, y), threshold = 0;
                switch (variant) {
                    case NiblackVariant::NIBLACK: threshold = mean + k*stdev; break;
                    case NiblackVariant::SAUVOLA: threshold = mean*(1.0f + k*(stdev/max_stdev - 1.0f)); break;
                    case NiblackVariant::WOLF_JOLION:
                        threshold = mean + k*(stdev/max_stdev - 1.0f)*(mean - min_intensity); break;
                }
                output.at(x, y) = down ? input.at(x, y) <= threshold : input.at(x, y) >= threshold;
            }
        }
        return output;
    }

    /// BoofCV's ThresholdNick
    Gray<U8> nick_reference( const Gray<F32>& input, const ConfigLength& width, float k, bool down ) {
        Reference r(input, width);
        const F32 np = (F32)((r.radius*2 + 1)*(r.radius*2 + 1));
        Gray<U8> output(input.width, input.height);
        for (uint32_t y = 0; y < input.height; y++) {
            for (uint32_t x = 0; x < input.width; x++) {
                F32 mean = r.mean.at(x, y);
                F32 a = r.pow2_mean.at(x, y) - (mean*mean/np);
                F32 threshold = mean + k*(F32)std::sqrt((double)a);
                output.at(x, y) = down ? input.at(x, y) <= threshold : input.at(x, y) >= threshold;
            }
        }
        return output;
    }

    /// A 47x31 sub-image with random values, and a flat region where rounding makes some of the variance negative
    Gray<F32> input_image( Gray<F32>& parent, std::mt19937& rng ) {
        parent.reshape(51, 36);
        Gray<F32> input = parent.makeSubimage(2, 3, 49, 34);
        ImageMiscOps::fill_uniform(input, 0.0f, 255.0f, rng);
        Gray<F32> flat = input.makeSubimage(20, 0, 47, 15);
        ImageMiscOps::fill(flat, 0.1f);
        return input;
    }

    const NiblackVariant VARIANTS[] = {NiblackVariant::NIBLACK, NiblackVariant::SAUVOLA, NiblackVariant::WOLF_JOLION};
}

class ThresholdNiblackFamilyTest : public boofcv::BoofCPPTest {};

/// Each variant, both directions and a positive and negative k. The flat region gives NaN standard deviations
TEST_F(ThresholdNiblackFamilyTest, reference) {
    Gray<F32> parent;
    Gray<F32> input = input_image(parent, rng);
    const ConfigLength width = ConfigLength::fixed(7);
    ASSERT_GT(Reference(input, width).nan_stdev, 0u);
    for (NiblackVariant variant : VARIANTS) {
        for (bool down : {true, false}) {
            for (float k : {0.3f, -0.2f}) {
                ThresholdNiblackFamily alg(width, k, down, variant);
                Gray<U8> found;
                alg.process(input, found);
                check_identical(niblack_reference(input, width, k, down, variant), found,
                                "variant=" + to_string((int)variant) + " down=" + to_string(down) + " k=" + to_string(k));
            }
        }
    }
}

/// A NaN standard deviation at the first pixel is the maximum, as in BoofCV's scan, so Sauvola's and Wolf-Jolion's
/// thresholds are all NaN and no pixel passes
TEST_F(ThresholdNiblackFamilyTest, nan_max_stdev) {
    Gray<F32> parent;
    Gray<F32> input = input_image(parent, rng);
    // The region of the first pixel, nearly flat values whose variance rounds to a negative number
    const F32 corner[4][4] = {{0.100000203f, 0.100000001f, 0.100000203f, 0.100000001f},
                              {0.100000098f, 0.100000203f, 0.100000098f, 0.100000098f},
                              {0.100000098f, 0.100000203f, 0.100000098f, 0.100000098f},
                              {0.100000098f, 0.100000001f, 0.100000001f, 0.100000001f}};
    for (uint32_t y = 0; y < 4; y++)
        for (uint32_t x = 0; x < 4; x++)
            input.at(x, y) = corner[y][x];
    const ConfigLength width = ConfigLength::fixed(7);
    Reference r(input, width);
    ASSERT_TRUE(r.stdev.at(0, 0) != r.stdev.at(0, 0));
    for (NiblackVariant variant : {NiblackVariant::SAUVOLA, NiblackVariant::WOLF_JOLION}) {
        for (bool down : {true, false}) {
            ThresholdNiblackFamily alg(width, 0.3f, down, variant);
            Gray<U8> found, zeros(input.width, input.height);
            ImageMiscOps::fill(zeros, (U8)0);
            alg.process(input, found);
            check_identical(zeros, found, "variant=" + to_string((int)variant) + " down=" + to_string(down));
        }
    }
}

/// BoofCV's mean filter throws when the region's radius is 0
TEST_F(ThresholdNiblackFamilyTest, zero_radius) {
    Gray<F32> input(20, 15);
    Gray<U8> output;
    ThresholdNiblackFamily alg(ConfigLength::fixed(1), 0.3f, true, NiblackVariant::NIBLACK);
    ASSERT_THROW(alg.process(input, output), std::invalid_argument);
}

class ThresholdNickTest : public boofcv::BoofCPPTest {};

/// Both directions
TEST_F(ThresholdNickTest, reference) {
    Gray<F32> parent;
    Gray<F32> input = input_image(parent, rng);
    const ConfigLength width = ConfigLength::fixed(7);
    for (bool down : {true, false}) {
        ThresholdNick alg(width, -0.2f, down);
        Gray<U8> found;
        alg.process(input, found);
        check_identical(nick_reference(input, width, -0.2f, down), found, "down=" + to_string(down));
    }
}

namespace {
    /// BoofCV's ThresholdLocalOtsu, computed pixel by pixel. Each pixel's region is centered on it, then moved inside
    /// the image, and its histogram is computed from scratch
    Gray<U8> local_otsu_reference( const Gray<U8>& input, const ConfigLength& region_width, bool otsu2,
                                   double tuning, double scale, bool down ) {
        int32_t width = region_width.computeI(std::min(input.width, input.height));
        width = std::min<int32_t>(width, (int32_t)std::min(input.width, input.height));
        const int32_t x0 = width/2, y0 = width/2;
        const int32_t last_x = (int32_t)input.width - width, last_y = (int32_t)input.height - width;
        Gray<U8> output(input.width, input.height);
        GrowArray<uint32_t> histogram(256);
        for (int32_t y = 0; y < (int32_t)input.height; y++) {
            for (int32_t x = 0; x < (int32_t)input.width; x++) {
                const int32_t cx = std::clamp(x - x0, 0, last_x), cy = std::clamp(y - y0, 0, last_y);
                std::fill(histogram.data, histogram.data + histogram.size, 0);
                for (int32_t i = 0; i < width; i++)
                    for (int32_t j = 0; j < width; j++)
                        histogram.data[input.at(cx + j, cy + i)]++;
                ComputeOtsu otsu(otsu2, tuning, down, scale);
                otsu.compute(histogram, width*width);
                output.at(x, y) = (input.at(x, y) <= otsu.threshold) == down ? 1 : 0;
            }
        }
        return output;
    }

    /// A 33x25 sub-image with random values
    Gray<U8> otsu_input( Gray<U8>& parent, std::mt19937& rng ) {
        parent.reshape(37, 30);
        Gray<U8> input = parent.makeSubimage(2, 3, 35, 28);
        ImageMiscOps::fill_uniform(input, (U8)0, (U8)255, rng);
        return input;
    }
}

class ThresholdLocalOtsuTest : public boofcv::BoofCPPTest {};

/// Both Otsu variants and directions. Tuning and scale are ComputeOtsu's, so one case shows they're passed to it
TEST_F(ThresholdLocalOtsuTest, reference) {
    Gray<U8> parent;
    Gray<U8> input = otsu_input(parent, rng);
    const ConfigLength region = ConfigLength::fixed(7);
    for (bool otsu2 : {false, true}) {
        for (bool down : {true, false}) {
            ThresholdLocalOtsu alg(otsu2, region, 0, 1.0, down);
            Gray<U8> found;
            alg.process(input, found);
            check_identical(local_otsu_reference(input, region, otsu2, 0, 1.0, down), found,
                            "otsu2=" + to_string(otsu2) + " down=" + to_string(down));
        }
    }
    ThresholdLocalOtsu alg(false, region, 0.5, 0.9, true);
    Gray<U8> found;
    alg.process(input, found);
    check_identical(local_otsu_reference(input, region, false, 0.5, 0.9, true), found, "tuning and scale");
}

/// Regions as wide as the image's shorter side, wider, and 0 wide, which has empty histograms
TEST_F(ThresholdLocalOtsuTest, region_sizes) {
    Gray<U8> parent;
    Gray<U8> input = otsu_input(parent, rng);
    for (uint32_t width : {25u, 40u, 0u}) {
        const ConfigLength region = ConfigLength::fixed(width);
        ThresholdLocalOtsu alg(false, region, 0, 1.0, true);
        Gray<U8> found;
        alg.process(input, found);
        check_identical(local_otsu_reference(input, region, false, 0, 1.0, true), found, "width=" + to_string(width));
    }
}
