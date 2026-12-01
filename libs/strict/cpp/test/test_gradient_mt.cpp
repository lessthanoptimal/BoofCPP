#include "gtest/gtest.h"
#include "testing_concurrency.h"
#include "boofcv/gradient_mt.h"
#include "boofcv/image_misc_ops.h"

#include <memory>
#include <string>

using namespace std;
using namespace boofcv;

/// Gradient3x3_MT and Gradient1D_MT must be identical to the single threaded code for any number of threads
class Gradient_MTTest : public boofcv::ConcurrentTest {
protected:
    /// Sub-image inputs and outputs. Without a border, the border pixels of the output must be left alone
    template<class Single, class MT, class E, class R>
    void check_matches_single_threaded( uint32_t width, uint32_t height, bool with_border ) {
        Gray<E> parent;
        Gray<E> input = subimage(parent, width, height);
        ImageMiscOps::fill_uniform(input, (E)0, (E)100, rng);
        shared_ptr<ImageBorder<E>> border = with_border ? FactoryImageBorder::create_SB<E>(REFLECT) : nullptr;
        Gray<R> parents[4];
        Gray<R> expectedX = subimage(parents[0], width, height), expectedY = subimage(parents[1], width, height);
        Gray<R> foundX = subimage(parents[2], width, height), foundY = subimage(parents[3], width, height);
        for (Gray<R>* image : {&expectedX, &expectedY, &foundX, &foundY})
            ImageMiscOps::fill(*image, (R)13);
        Single::process(input, expectedX, expectedY, border.get());
        MT::process(input, foundX, foundY, border.get());
        const string what = to_string(width) + "x" + to_string(height) + " border " + to_string(with_border);
        check_identical(expectedX, foundX, "x " + what);
        check_identical(expectedY, foundY, "y " + what);
    }

    /// Images with few rows, and an image with several blocks. Then blocks that finish out of order
    template<class Single, class MT, class E, class R>
    void check_all() {
        for (bool with_border : {false, true}) {
            for_each_setting([&] {
                for (auto size : {make_pair(2u, 2u), make_pair(5u, 2u), make_pair(30u, 3u), make_pair(41u, 23u)})
                    check_matches_single_threaded<Single, MT, E, R>(size.first, size.second, with_border);
            });
            check_blocks_out_of_order([&]( uint32_t scale ) {
                check_matches_single_threaded<Single, MT, E, R>(64*scale, 32*scale, with_border);
            });
        }
    }
};

/// The kernels only differ in arithmetic, which test_gradient checks
TEST_F(Gradient_MTTest, gradient_3x3) {
    check_all<GradientSobel, GradientSobel_MT, U8, S16>();
    check_all<GradientSobel, GradientSobel_MT, F32, F32>();
}

/// Two0 and Three have different offsets and widths
TEST_F(Gradient_MTTest, gradient_1d) {
    check_all<GradientTwo0, GradientTwo0_MT, U8, S16>();
    check_all<GradientThree, GradientThree_MT, F32, F32>();
}
