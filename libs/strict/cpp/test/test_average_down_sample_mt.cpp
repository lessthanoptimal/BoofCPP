#include "gtest/gtest.h"
#include <string>
#include "testing_concurrency.h"
#include "boofcv/average_down_sample_mt.h"
#include "boofcv/image_misc_ops.h"

using namespace std;
using namespace boofcv;

/// AverageDownSampleOps_MT must be identical to AverageDownSampleOps for any number of threads
class AverageDownSampleOps_MTTest : public boofcv::ConcurrentTest {
protected:
    /// Square regions of each code path: width 2, integer or float widths 3 to 8, wider float regions. The input's
    /// size leaves partial regions along the right and bottom
    template<class E>
    void check_down( uint32_t width, uint32_t height ) {
        Gray<E> parent;
        Gray<E> input = subimage(parent, width, height);
        ImageMiscOps::fill_uniform(input, (E)0, (E)100, rng);
        for (uint32_t region : {2u, 3u, 5u, 11u}) {
            Gray<E> expected, found;
            AverageDownSampleOps::down(input, region, expected);
            AverageDownSampleOps_MT::down(input, region, found);
            check_identical(expected, found, "size " + to_string(width) + "x" + to_string(height) + " region " +
                                             to_string(region));
        }
    }

    /// Regions with the size of the output, centered or not, which covers horizontal() and vertical()
    template<class E>
    void check_general( uint32_t width, uint32_t height ) {
        typedef AverageDownSampleOps::middle_type<E> F;
        Gray<E> parent;
        Gray<E> input = subimage(parent, width, height);
        ImageMiscOps::fill_uniform(input, (E)0, (E)100, rng);
        for (bool centered : {false, true}) {
            Gray<E> expected(width*2/3, height*3/5), found(width*2/3, height*3/5);
            Gray<F> middle;
            AverageDownSampleOps::down(input, centered, expected, middle);
            AverageDownSampleOps_MT::down(input, centered, found, middle);
            check_identical(expected, found, "size " + to_string(width) + "x" + to_string(height) + " centered " +
                                             to_string(centered));
        }
    }

    template<class E>
    void check_all() {
        for_each_setting([&] {
            for (auto size : {make_pair(13u, 31u), make_pair(41u, 23u)}) {
                check_down<E>(size.first, size.second);
                check_general<E>(size.first, size.second);
            }
        });
        check_blocks_out_of_order([&]( uint32_t scale ) { check_down<E>(64*scale, 32*scale); });
        check_blocks_out_of_order([&]( uint32_t scale ) { check_general<E>(64*scale, 32*scale); });
    }
};

TEST_F(AverageDownSampleOps_MTTest, U8) { check_all<U8>(); }
TEST_F(AverageDownSampleOps_MTTest, F32) { check_all<F32>(); }
