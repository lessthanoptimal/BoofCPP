#include "gtest/gtest.h"
#include <limits>
#include <vector>
#include "testing_utils.h"
#include "boofcv/image_misc_ops.h"
#include "boofcv/nonmax_suppression.h"

using namespace std;
using namespace boofcv;

namespace {
    typedef vector<int32_t> Points;

    NonMaxBlock<Points> create( bool strict, bool minimums, bool maximums ) {
        NonMaxBlock<Points> alg([]( Points& p, int32_t x, int32_t y ) { p.push_back(x); p.push_back(y); },
                                []( Points& p ) { p.clear(); });
        alg.strict = strict;
        alg.detect_minimums = minimums;
        alg.detect_maximums = maximums;
        return alg;
    }

    /// A 12x10 sub-image of 'value' with the given pixels changed
    Gray<F32> image( Gray<F32>& parent, float value, const vector<pair<pair<uint32_t, uint32_t>, float>>& pixels ) {
        parent.reshape(15, 13);
        Gray<F32> img = parent.makeSubimage(2, 1, 14, 11);
        ImageMiscOps::fill(img, value);
        for (const auto& p : pixels)
            img.at(p.first.first, p.first.second) = p.second;
        return img;
    }
}

class NonMaxBlockTest : public boofcv::BoofCPPTest {};

/// One peak is found by both rules, and a minimum the same way
TEST_F(NonMaxBlockTest, single_peak) {
    Gray<F32> parent;
    Gray<F32> img = image(parent, 0, {{{5, 4}, 3.0f}, {{8, 7}, -2.0f}});
    for (bool strict : {true, false}) {
        NonMaxBlock<Points> alg = create(strict, true, true);
        alg.threshold_max = 1;
        alg.threshold_min = -1;
        Points mins = {9, 9}, maxs;
        alg.process(img, &mins, &maxs);
        EXPECT_EQ((Points{5, 4}), maxs) << strict;
        EXPECT_EQ((Points{8, 7}), mins) << strict;
    }
}

/// Two equal neighbors above the threshold: the strict rule rejects both, the relaxed rule accepts both
TEST_F(NonMaxBlockTest, ties) {
    Gray<F32> parent;
    Gray<F32> img = image(parent, 0, {{{5, 4}, 3.0f}, {{6, 4}, 3.0f}});
    Points maxs;
    NonMaxBlock<Points> strict = create(true, false, true);
    strict.threshold_max = 1;
    strict.process(img, nullptr, &maxs);
    EXPECT_TRUE(maxs.empty());
    NonMaxBlock<Points> relaxed = create(false, false, true);
    relaxed.threshold_max = 1;
    relaxed.process(img, nullptr, &maxs);
    EXPECT_EQ((Points{5, 4, 6, 4}), maxs);
}

/// A peak equal to the threshold passes, the largest float never does
TEST_F(NonMaxBlockTest, threshold_and_largest_float) {
    Gray<F32> parent;
    Gray<F32> img = image(parent, 0, {{{2, 2}, 3.0f}, {{8, 6}, numeric_limits<float>::max()}});
    for (bool strict : {true, false}) {
        NonMaxBlock<Points> alg = create(strict, false, true);
        alg.threshold_max = 3;
        Points maxs;
        alg.process(img, nullptr, &maxs);
        EXPECT_EQ((Points{2, 2}), maxs) << strict;
    }
}

/// Pixels in the border aren't searched, but are compared as neighbors
TEST_F(NonMaxBlockTest, border) {
    Gray<F32> parent;
    Gray<F32> img = image(parent, 0, {{{1, 4}, 3.0f}, {{2, 5}, 2.0f}, {{6, 5}, 1.0f}});
    NonMaxBlock<Points> alg = create(true, false, true);
    alg.border = 2;
    alg.threshold_max = 0.5f;
    Points maxs;
    alg.process(img, nullptr, &maxs);
    EXPECT_EQ((Points{6, 5}), maxs);
    alg.border = 6;
    alg.process(img, nullptr, &maxs);
    EXPECT_TRUE(maxs.empty());
}

/// Storage of a detected type can't be null
TEST_F(NonMaxBlockTest, null_storage) {
    Gray<F32> img(10, 8);
    Points maxs;
    NonMaxBlock<Points> alg = create(true, true, true);
    EXPECT_THROW(alg.process(img, nullptr, &maxs), std::invalid_argument);
}
