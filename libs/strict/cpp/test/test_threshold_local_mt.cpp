#include "gtest/gtest.h"
#include <limits>
#include <string>
#include "testing_concurrency.h"
#include "boofcv/image_misc_ops.h"
#include "boofcv/threshold_local_mt.h"

using namespace std;
using namespace boofcv;

/// ThresholdNiblackFamily, ThresholdNick and ThresholdLocalOtsu with LocalStatistics_MT must be identical to LocalStatistics for any number
/// of threads
class LocalStatistics_MTTest : public boofcv::ConcurrentTest {
protected:
    /// Every variant and Nick, on a sub-image with a flat region, whose variances can be negative, and local Otsu
    void check_matches_single_threaded( uint32_t width, uint32_t height ) {
        Gray<F32> parent;
        Gray<F32> input = subimage(parent, width, height);
        ImageMiscOps::fill_uniform(input, 0.0f, 255.0f, rng);
        Gray<F32> flat = input.makeSubimage(0, 0, width/2, height/2);
        ImageMiscOps::fill(flat, 0.1f);
        const string name = "size " + to_string(width) + "x" + to_string(height);
        const ConfigLength region = ConfigLength::fixed(3);
        Gray<U8> expected, found;
        for (NiblackVariant variant : {NiblackVariant::NIBLACK, NiblackVariant::SAUVOLA, NiblackVariant::WOLF_JOLION}) {
            ThresholdNiblackFamily alg(region, 0.3f, true, variant);
            alg.process_with<LocalStatistics>(input, expected);
            alg.process_with<LocalStatistics_MT>(input, found);
            check_identical(expected, found, name + " variant " + to_string((int)variant));
        }
        ThresholdNick nick(region, -0.2f, true);
        nick.process_with<LocalStatistics>(input, expected);
        nick.process_with<LocalStatistics_MT>(input, found);
        check_identical(expected, found, name + " nick");

        Gray<U8> parent_u8;
        Gray<U8> input_u8 = subimage(parent_u8, width, height);
        ImageMiscOps::fill_uniform(input_u8, (U8)0, (U8)255, rng);
        ThresholdLocalOtsu otsu(false, ConfigLength::fixed(5), 0, 1.0, true);
        otsu.process_with<LocalStatistics>(input_u8, expected);
        otsu.process_with<LocalStatistics_MT>(input_u8, found);
        check_identical(expected, found, name + " local otsu");
    }
};

TEST_F(LocalStatistics_MTTest, filters) {
    for_each_setting([&] {
        for (auto size : {make_pair(3u, 30u), make_pair(30u, 3u), make_pair(41u, 23u)})
            check_matches_single_threaded(size.first, size.second);
    });
    check_blocks_out_of_order([&]( uint32_t scale ) { check_matches_single_threaded(64*scale, 32*scale); });
}

/// NaN at the first pixel is the result, as in the single threaded scan, and NaN elsewhere is skipped
TEST_F(LocalStatistics_MTTest, min_max_nan) {
    const F32 nan = std::numeric_limits<F32>::quiet_NaN();
    for_each_setting([&] {
        Gray<F32> parent;
        Gray<F32> input = subimage(parent, 20, 30);
        ImageMiscOps::fill_uniform(input, 0.0f, 255.0f, rng);
        input.at(5, 20) = nan;
        ASSERT_EQ(ImageStatistics::max(input), LocalStatistics_MT::max(input));
        ASSERT_EQ(ImageStatistics::min(input), LocalStatistics_MT::min(input));
        input.at(0, 0) = nan;
        ASSERT_TRUE(std::isnan(LocalStatistics_MT::max(input)));
        ASSERT_TRUE(std::isnan(LocalStatistics_MT::min(input)));
    });
}
