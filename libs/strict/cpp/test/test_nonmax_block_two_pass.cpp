#include "gtest/gtest.h"
#include <cmath>
#include <string>
#include <vector>
#include "testing_utils.h"
#include "boofcv/image_misc_ops.h"
#include "boofcv/nonmax_block_two_pass.h"

using namespace std;
using namespace boofcv;

/// NonMaxBlockTwoPass must find the same points in the same order as NonMaxBlock
class NonMaxBlockTwoPassTest : public boofcv::BoofCPPTest {
protected:
    typedef vector<int32_t> Points;

    /// Every rule and type, with blocks that don't fit the image evenly. Rounded values give ties and pixels equal to
    /// the thresholds, and unrounded ones peaks that pass
    void check_matches_block( uint32_t radius, uint32_t border, bool rounded ) {
        Gray<F32> parent(45, 30);
        Gray<F32> img = parent.makeSubimage(2, 3, 43, 26);
        ImageMiscOps::fill_uniform(img, -10.0f, 10.0f, rng);
        if (rounded) {
            for (uint32_t i = 0; i < parent.total_pixels(); i++)
                parent.data[i] = std::round(parent.data[i]);
        }
        auto add = []( Points& p, int32_t x, int32_t y ) { p.push_back(x); p.push_back(y); };
        auto reset = []( Points& p ) { p.clear(); };
        for (bool strict : {true, false}) {
            for (int type = 0; type < 3; type++) {
                NonMaxBlock<Points> expected(add, reset);
                NonMaxBlockTwoPass<Points> found(add, reset);
                for (NonMaxBlock<Points>* alg : {&expected, (NonMaxBlock<Points>*)&found}) {
                    alg->strict = strict;
                    alg->detect_minimums = type != 1;
                    alg->detect_maximums = type != 0;
                    alg->radius = radius;
                    alg->border = border;
                    alg->threshold_min = -3;
                    alg->threshold_max = 3;
                }
                Points min0, max0, min1, max1;
                expected.process(img, &min0, &max0);
                found.process(img, &min1, &max1);
                const string name = "radius " + to_string(radius) + " border " + to_string(border) + " rounded " +
                                    to_string(rounded) + " strict " + to_string(strict) + " type " + to_string(type);
                EXPECT_EQ(min0, min1) << name;
                EXPECT_EQ(max0, max1) << name;
            }
        }
    }
};

TEST_F(NonMaxBlockTwoPassTest, matches_block) {
    for (uint32_t radius : {1u, 2u, 4u}) {
        for (uint32_t border : {0u, 3u}) {
            for (bool rounded : {true, false})
                check_matches_block(radius, border, rounded);
        }
    }
}

/// A neighboring block's larger pixel only matters inside the peak's window
TEST_F(NonMaxBlockTwoPassTest, neighbor_outside_window) {
    Gray<F32> img(12, 9);
    ImageMiscOps::fill(img, 0.0f);
    // Blocks of 3x3 pixels. The peak is in block (1, 1) and the larger pixel in block (2, 1), one pixel too far
    img.at(4, 4) = 5;
    img.at(7, 4) = 6;
    vector<int32_t> maxs;
    NonMaxBlockTwoPass<vector<int32_t>> alg([]( vector<int32_t>& p, int32_t x, int32_t y ) {
        p.push_back(x);
        p.push_back(y);
    }, []( vector<int32_t>& p ) { p.clear(); });
    alg.radius = 2;
    alg.threshold_max = 1;
    alg.process(img, nullptr, &maxs);
    EXPECT_EQ((vector<int32_t>{4, 4, 7, 4}), maxs);
    img.at(6, 4) = 6;
    alg.process(img, nullptr, &maxs);
    EXPECT_EQ((vector<int32_t>{}), maxs);
}

/// Storage of a detected type can't be null
TEST_F(NonMaxBlockTwoPassTest, null_storage) {
    Gray<F32> img(10, 8);
    vector<int32_t> maxs;
    NonMaxBlockTwoPass<vector<int32_t>> alg([]( vector<int32_t>&, int32_t, int32_t ) {},
                                            []( vector<int32_t>& ) {});
    alg.detect_minimums = true;
    EXPECT_THROW(alg.process(img, nullptr, &maxs), std::invalid_argument);
}
