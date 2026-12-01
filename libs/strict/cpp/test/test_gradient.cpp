#include "gtest/gtest.h"
#include "boofcv/gradient.h"
#include "boofcv/convolve_naive.h"
#include "boofcv/image_misc_ops.h"
#include "testing_concurrency.h"

#include <memory>
#include <stdexcept>
#include <string>

using namespace std;
using namespace boofcv;

/// Inner image arithmetic of each kernel written per pixel, with a11 the pixel above and to the left
/// Kernels [-A 0 A; -B 0 B; -A 0 A], Sobel or Scharr
template<int A, int B>
struct ReferenceAB {
    /// Floats are divided by 8 for Sobel, 32 for Scharr
    static constexpr float scale = 1.0f/(2*(2*A + B));

    template<class E> static Kernel2D<typename TypeInfo<E>::signed_type> kernel_x() {
        typedef typename TypeInfo<E>::signed_type K;
        const K a = is_floating_point<E>::value ? (K)(A*scale) : (K)A, b = is_floating_point<E>::value ? (K)(B*scale) : (K)B;
        return {1, {{-a, 0, a}, {-b, 0, b}, {-a, 0, a}}};
    }
    template<class E> static Kernel2D<typename TypeInfo<E>::signed_type> kernel_y() {
        typedef typename TypeInfo<E>::signed_type K;
        const K a = is_floating_point<E>::value ? (K)(A*scale) : (K)A, b = is_floating_point<E>::value ? (K)(B*scale) : (K)B;
        return {1, {{-a, -b, -a}, {0, 0, 0}, {a, b, a}}};
    }
    template<class K> static void inner( K a11, K a12, K a13, K a21, K a23, K a31, K a32, K a33, K& x, K& y ) {
        const K a = is_floating_point<K>::value ? (K)(A*scale) : (K)A, b = is_floating_point<K>::value ? (K)(B*scale) : (K)B;
        K v = (a33 - a11)*a, w = (a31 - a13)*a;
        y = (a32 - a12)*b + v + w;
        x = (a23 - a21)*b + v - w;
    }
};

struct PrewittReference {
    template<class E> static Kernel2D<typename TypeInfo<E>::signed_type> kernel_x() {
        if constexpr (is_floating_point<E>::value) {
            const float d = 1.0f/6.0f;
            return {1, {{-d, 0, d}, {-d, 0, d}, {-d, 0, d}}};
        } else {
            return {1, {{-1, 0, 1}, {-1, 0, 1}, {-1, 0, 1}}};
        }
    }
    template<class E> static Kernel2D<typename TypeInfo<E>::signed_type> kernel_y() {
        if constexpr (is_floating_point<E>::value) {
            const float d = 1.0f/6.0f;
            return {1, {{-d, -d, -d}, {0, 0, 0}, {d, d, d}}};
        } else {
            return {1, {{-1, -1, -1}, {0, 0, 0}, {1, 1, 1}}};
        }
    }
    template<class K> static void inner( K a11, K a12, K a13, K a21, K a23, K a31, K a32, K a33, K& x, K& y ) {
        K w = a33 - a11, v = a31 - a13;
        y = a32 + w + v - a12;
        x = a23 + w - v - a21;
        if constexpr (is_floating_point<K>::value) {
            y *= 1.0f/6.0f;
            x *= 1.0f/6.0f;
        }
    }
};

/// Random pixels. 40% of the F32 pixels are +0 or -0, so sums of zeros, whose sign depends on the order of the sum,
/// are common
template<class E>
void fill_input( Gray<E>& input, mt19937& rng ) {
    if constexpr (is_floating_point<E>::value) {
        ImageMiscOps::fill_uniform(input, (E)-100, (E)100, rng);
        for (uint32_t y = 0; y < input.height; y++)
            for (uint32_t x = 0; x < input.width; x++) {
                const uint32_t r = rng() % 10;
                if (r < 4)
                    input.at(x, y) = r < 2 ? 0.0f : -0.0f;
            }
    } else {
        ImageMiscOps::fill_uniform(input, (E)(is_signed<E>::value ? -1000 : 0),
                                   (E)(is_signed<E>::value ? 1000 : 255), rng);
    }
}

class GradientTest : public boofcv::ConcurrentTest {
protected:
    /// Border pixels are the naive convolution with the kernels, which sums every term in row-major order. Inner
    /// pixels are Reference::inner(). Without a border, the border pixels are left alone
    template<class Gradient, class Reference, class E, class R>
    void check( uint32_t width, uint32_t height, bool with_border ) {
        typedef typename TypeInfo<E>::signed_type K;
        Gray<E> parent;
        Gray<E> input = subimage(parent, width, height);
        fill_input(input, rng);
        shared_ptr<ImageBorder<E>> border = with_border ? FactoryImageBorder::create_SB<E>(REFLECT) : nullptr;

        Gray<R> expectedX(width, height), expectedY(width, height);
        ImageMiscOps::fill(expectedX, (R)13);
        ImageMiscOps::fill(expectedY, (R)13);
        if (border) {
            border->setImage(input);
            ConvolveNaive::convolve(Reference::template kernel_x<E>(), *border, expectedX);
            ConvolveNaive::convolve(Reference::template kernel_y<E>(), *border, expectedY);
        }
        for (uint32_t y = 1; y + 1 < height; y++) {
            for (uint32_t x = 1; x + 1 < width; x++) {
                auto p = [&]( int dx, int dy ) { return (K)input.at(x + dx, y + dy); };
                K gx, gy;
                Reference::inner(p(-1, -1), p(0, -1), p(1, -1), p(-1, 0), p(1, 0), p(-1, 1), p(0, 1), p(1, 1), gx, gy);
                expectedX.at(x, y) = (R)gx;
                expectedY.at(x, y) = (R)gy;
            }
        }

        Gray<R> parentX, parentY;
        Gray<R> foundX = subimage(parentX, width, height);
        Gray<R> foundY = subimage(parentY, width, height);
        ImageMiscOps::fill(foundX, (R)13);
        ImageMiscOps::fill(foundY, (R)13);
        Gradient::process(input, foundX, foundY, border.get());
        const string what = to_string(width) + "x" + to_string(height) + " border " + to_string(with_border);
        check_identical(expectedX, foundX, "x " + what);
        check_identical(expectedY, foundY, "y " + what);
    }

    /// Images without an inner image, a single inner pixel and a larger one
    template<class Gradient, class Reference>
    void check_all() {
        for (bool with_border : {false, true}) {
            for (auto size : {make_pair(1u, 1u), make_pair(2u, 2u), make_pair(1u, 5u), make_pair(5u, 1u),
                              make_pair(3u, 3u), make_pair(17u, 11u)}) {
                check<Gradient, Reference, U8, S16>(size.first, size.second, with_border);
                check<Gradient, Reference, S16, S16>(size.first, size.second, with_border);
                check<Gradient, Reference, F32, F32>(size.first, size.second, with_border);
            }
        }
    }
};

/// The 1D gradients: kernel, inner arithmetic and the order of a strip's sum
struct Two0Reference {
    template<class K> static Kernel1D<K> kernel() { return {0, {-1, 1}}; }
    static constexpr bool strip_from_zero = true;
    /// p(i) is the pixel i steps along the derivative's axis
    template<class K, class P> static K inner( P p ) { return p(1) - p(0); }
};

struct Two1Reference {
    template<class K> static Kernel1D<K> kernel() { return {1, {-1, 1}}; }
    static constexpr bool strip_from_zero = true;
    template<class K, class P> static K inner( P p ) { return p(0) - p(-1); }
};

struct ThreeReference {
    template<class K> static Kernel1D<K> kernel() {
        if constexpr (is_floating_point<K>::value) return {1, {-0.5f, 0, 0.5f}};
        else return {1, {-1, 0, 1}};
    }
    static constexpr bool strip_from_zero = false;
    template<class K, class P> static K inner( P p ) {
        if constexpr (is_floating_point<K>::value) return (p(1) - p(-1))*0.5f;
        else return p(1) - p(-1);
    }
};

class Gradient1DTest : public boofcv::ConcurrentTest {
protected:
    /// With a border: derivX on rows 0, 1, h-2, h-1 and derivY on columns 0, 1, w-2, w-1 of inner rows are strips,
    /// summed in Reference's order. Other pixels outside the inner image are the naive convolution through the
    /// border. Without a border, they're left alone
    template<class Gradient, class Reference, class E, class R>
    void check( uint32_t width, uint32_t height, bool with_border, bool zero_pattern = false ) {
        typedef typename TypeInfo<E>::signed_type K;
        const Kernel1D<K> kernel = Reference::template kernel<K>();
        const int32_t O = kernel.offset, Q = kernel.width - kernel.offset - 1;
        const int32_t w = width, h = height;
        Gray<E> parent;
        Gray<E> input = subimage(parent, width, height);
        fill_input(input, rng);
        // Along both axes +0, +0, -0 repeating. Every strip pixel then has inputs where the order of its sum changes
        // the sign of the zero
        if (zero_pattern) {
            for (uint32_t y = 0; y < height; y++)
                for (uint32_t x = 0; x < width; x++)
                    input.at(x, y) = (x + y)%3 == 2 ? -0.0f : 0.0f;
        }
        shared_ptr<ImageBorder<E>> border = with_border ? FactoryImageBorder::create_SB<E>(REFLECT) : nullptr;

        Gray<R> expectedX(width, height), expectedY(width, height);
        ImageMiscOps::fill(expectedX, (R)13);
        ImageMiscOps::fill(expectedY, (R)13);
        if (border) {
            border->setImage(input);
            ConvolveNaive::horizontal(kernel, *border, expectedX);
            ConvolveNaive::vertical(kernel, *border, expectedY);
        }
        // the sum of a strip at (x, y) along (sx, sy)
        auto strip = [&]( int32_t x, int32_t y, int32_t sx, int32_t sy ) {
            auto p = [&]( int32_t k ) { return (K)input.at(x + (k - O)*sx, y + (k - O)*sy); };
            K total = Reference::strip_from_zero ? 0 : p(0)*kernel.at(0);
            for (int32_t k = Reference::strip_from_zero ? 0 : 1; k < (int32_t)kernel.width; k++)
                total += p(k)*kernel.at(k);
            return (R)total;
        };
        for (int32_t y = 0; y < h; y++) {
            for (int32_t x = 0; x < w; x++) {
                const bool inner_x = x >= O && x < w - Q, inner_y = y >= O && y < h - Q;
                if (inner_x && inner_y) {
                    expectedX.at(x, y) = (R)Reference::template inner<K>([&]( int32_t i ) { return (K)input.at(x + i, y); });
                    expectedY.at(x, y) = (R)Reference::template inner<K>([&]( int32_t i ) { return (K)input.at(x, y + i); });
                }
                if (!border)
                    continue;
                if (inner_x && (y < 2 || y >= h - 2))
                    expectedX.at(x, y) = strip(x, y, 1, 0);
                if (inner_y && (x < 2 || x >= w - 2))
                    expectedY.at(x, y) = strip(x, y, 0, 1);
            }
        }

        Gray<R> parentX, parentY;
        Gray<R> foundX = subimage(parentX, width, height);
        Gray<R> foundY = subimage(parentY, width, height);
        ImageMiscOps::fill(foundX, (R)13);
        ImageMiscOps::fill(foundY, (R)13);
        Gradient::process(input, foundX, foundY, border.get());
        const string what = to_string(width) + "x" + to_string(height) + " border " + to_string(with_border);
        check_identical(expectedX, foundX, "x " + what);
        check_identical(expectedY, foundY, "y " + what);
    }

    /// Images where the strips overlap or cover the image, and a larger one. Without a border any size works
    template<class Gradient, class Reference>
    void check_all() {
        for (bool with_border : {false, true}) {
            for (auto size : {make_pair(2u, 2u), make_pair(3u, 3u), make_pair(2u, 7u), make_pair(7u, 2u),
                              make_pair(17u, 11u)}) {
                check<Gradient, Reference, U8, S16>(size.first, size.second, with_border);
                check<Gradient, Reference, S16, S16>(size.first, size.second, with_border);
                check<Gradient, Reference, F32, F32>(size.first, size.second, with_border);
            }
        }
        check<Gradient, Reference, U8, S16>(1, 1, false);
        check<Gradient, Reference, F32, F32>(1, 5, false);
        check<Gradient, Reference, F32, F32>(17, 11, true, true);
    }

    /// With a border, images less than 2 pixels wide or tall throw
    template<class Gradient>
    void check_too_small() {
        auto border = FactoryImageBorder::create_SB<U8>(REFLECT);
        Gray<S16> dx, dy;
        for (auto size : {make_pair(1u, 5u), make_pair(5u, 1u)}) {
            Gray<U8> input(size.first, size.second);
            EXPECT_THROW(Gradient::process(input, dx, dy, border.get()), invalid_argument);
            EXPECT_NO_THROW(Gradient::process(input, dx, dy, (ImageBorder<U8>*)nullptr));
        }
    }
};

TEST_F(Gradient1DTest, two0) {
    check_all<GradientTwo0, Two0Reference>();
    check_too_small<GradientTwo0>();
}

TEST_F(Gradient1DTest, two1) {
    check_all<GradientTwo1, Two1Reference>();
}

/// Also the integer output of U8 with S32
TEST_F(Gradient1DTest, three) {
    check_all<GradientThree, ThreeReference>();
    check<GradientThree, ThreeReference, U8, S32>(17, 11, true);
}

TEST_F(GradientTest, sobel) {
    check_all<GradientSobel, ReferenceAB<1, 2>>();
}

TEST_F(GradientTest, scharr) {
    check_all<GradientScharr, ReferenceAB<3, 10>>();
}

TEST_F(GradientTest, prewitt) {
    check_all<GradientPrewitt, PrewittReference>();
}
