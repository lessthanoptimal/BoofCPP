#include "gtest/gtest.h"
#include <cmath>
#include <string>
#include <vector>
#include "testing_concurrency.h"
#include "boofcv/image_misc_ops.h"
#include "boofcv/nonmax_block_two_pass_mt.h"

using namespace std;
using namespace boofcv;

/// NonMaxBlockTwoPass_MT must find the same points in the same order as NonMaxBlockTwoPass for any number of threads
class NonMaxBlockTwoPass_MTTest : public boofcv::ConcurrentTest {
protected:
    typedef vector<int32_t> Points;

    /// Every rule and type, with values rounded so that some neighbors tie
    void check_matches_single_threaded( uint32_t width, uint32_t height ) {
        Gray<F32> parent;
        Gray<F32> img = subimage(parent, width, height);
        ImageMiscOps::fill_uniform(img, -10.0f, 10.0f, rng);
        for (uint32_t i = 0; i < img.total_pixels(); i++)
            img.data[i] = std::round(img.data[i]);
        auto add = []( Points& p, int32_t x, int32_t y ) { p.push_back(x); p.push_back(y); };
        auto reset = []( Points& p ) { p.clear(); };
        for (bool strict : {true, false}) {
            for (int type = 0; type < 3; type++) {
                NonMaxBlockTwoPass<Points> single(add, reset);
                NonMaxBlockTwoPass_MT<Points> concurrent(add, reset);
                for (NonMaxBlock<Points>* alg : {(NonMaxBlock<Points>*)&single, (NonMaxBlock<Points>*)&concurrent}) {
                    alg->strict = strict;
                    alg->detect_minimums = type != 1;
                    alg->detect_maximums = type != 0;
                    alg->radius = 2;
                    alg->border = 1;
                    alg->threshold_min = -3;
                    alg->threshold_max = 3;
                }
                Points min0, max0, min1, max1;
                single.process(img, &min0, &max0);
                concurrent.process(img, &min1, &max1);
                const string name = to_string(width) + "x" + to_string(height) + " strict " + to_string(strict) +
                                    " type " + to_string(type);
                EXPECT_EQ(min0, min1) << name;
                EXPECT_EQ(max0, max1) << name;
            }
        }
    }
};

TEST_F(NonMaxBlockTwoPass_MTTest, matches_single_threaded) {
    for_each_setting([&] {
        for (auto size : {make_pair(7u, 40u), make_pair(41u, 23u)})
            check_matches_single_threaded(size.first, size.second);
    });
    check_blocks_out_of_order([&]( uint32_t scale ) { check_matches_single_threaded(64*scale, 48*scale); });
}
