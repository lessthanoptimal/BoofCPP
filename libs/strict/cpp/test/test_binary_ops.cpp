#include "gtest/gtest.h"
#include <cmath>
#include <random>
#include <vector>
#include "testing_utils.h"
#include "boofcv/binary_ops.h"
#include "variant_strict.h"
#include "shared/threshold_checks.h"

using namespace std;
using namespace boofcv;

// TODO Add subimage test for all functions
void set3x3( Gray<U8>& image, int* values ) {
    image.reshape(3,3);

    for( int i = 0; i < 9; i++ ) {
        image.data[i] = (U8)values[i];
    }
}

class BinaryImageOpsTest : public boofcv::BoofCPPTest {};

TEST_F(BinaryImageOpsTest, logicAnd) {
    Gray<U8> image0(5,6);
    Gray<U8> image1(5,6);
    Gray<U8> output;

    image0.at(0,0)=1;
    image0.at(1,1)=1;
    image0.at(2,2)=0;

    image1.at(0,0)=0;
    image1.at(1,1)=1;
    image1.at(2,2)=1;

    BinaryImageOps::logicAnd(image0,image1,output);

    EXPECT_EQ(0,output.at(0,0));
    EXPECT_EQ(1,output.at(1,1));
    EXPECT_EQ(0,output.at(0,1));
    EXPECT_EQ(0,output.at(2,2));
}


TEST_F(BinaryImageOpsTest, logicOr) {
    Gray<U8> image0(5,6);
    Gray<U8> image1(5,6);
    Gray<U8> output;

    image0.at(0,0)=1;
    image0.at(1,1)=1;
    image0.at(2,2)=0;

    image1.at(0,0)=0;
    image1.at(1,1)=1;
    image1.at(2,2)=1;

    BinaryImageOps::logicOr(image0,image1,output);

    EXPECT_EQ(1,output.at(0,0));
    EXPECT_EQ(1,output.at(1,1));
    EXPECT_EQ(0,output.at(0,1));
    EXPECT_EQ(1,output.at(2,2));
}


TEST_F(BinaryImageOpsTest, erode4) {
    Gray<U8> img,out;

    int case0[] = {0,0,0, 0,1,0, 0,0,0};
    int case1[] = {0,1,0, 1,1,1, 0,1,0};
    int case2[] = {0,0,0, 1,1,1, 0,1,0};
    int case3[] = {0,1,0, 0,1,1, 0,1,0};
    int case4[] = {0,1,0, 1,1,0, 0,1,0};
    int case5[] = {0,1,0, 1,1,1, 0,0,0};
    int case6[] = {1,1,1, 1,1,1, 1,1,1};

    set3x3(img,case0); BinaryImageOps::erode4(img,out); EXPECT_EQ(0,out.at(1,1));
    set3x3(img,case1); BinaryImageOps::erode4(img,out); EXPECT_EQ(1,out.at(1,1));
    set3x3(img,case2); BinaryImageOps::erode4(img,out); EXPECT_EQ(0,out.at(1,1));
    set3x3(img,case3); BinaryImageOps::erode4(img,out); EXPECT_EQ(0,out.at(1,1));
    set3x3(img,case4); BinaryImageOps::erode4(img,out); EXPECT_EQ(0,out.at(1,1));
    set3x3(img,case5); BinaryImageOps::erode4(img,out); EXPECT_EQ(0,out.at(1,1));
    set3x3(img,case6); BinaryImageOps::erode4(img,out); EXPECT_EQ(1,out.at(1,1));
}


TEST_F(BinaryImageOpsTest, dilate4) {
    Gray<U8> img,out;

    int case0[] = {0,0,0, 0,1,0, 0,0,0};
    int case1[] = {0,1,0, 0,0,0, 0,0,0};
    int case2[] = {0,0,0, 1,0,0, 0,0,0};
    int case3[] = {0,0,0, 0,0,1, 0,0,0};
    int case4[] = {0,0,0, 0,0,0, 0,1,0};
    int case5[] = {1,0,0, 0,0,0, 0,0,0};
    int case6[] = {0,0,0, 0,0,0, 1,0,0};

    set3x3(img,case0); BinaryImageOps::dilate4(img,out); EXPECT_EQ(1,out.at(1,1));
    set3x3(img,case1); BinaryImageOps::dilate4(img,out); EXPECT_EQ(1,out.at(1,1));
    set3x3(img,case2); BinaryImageOps::dilate4(img,out); EXPECT_EQ(1,out.at(1,1));
    set3x3(img,case3); BinaryImageOps::dilate4(img,out); EXPECT_EQ(1,out.at(1,1));
    set3x3(img,case4); BinaryImageOps::dilate4(img,out); EXPECT_EQ(1,out.at(1,1));
    set3x3(img,case5); BinaryImageOps::dilate4(img,out); EXPECT_EQ(0,out.at(1,1));
    set3x3(img,case6); BinaryImageOps::dilate4(img,out); EXPECT_EQ(0,out.at(1,1));
}

class ThresholdOpsTest : public boofcv::BoofCPPTest {};

TEST_F(ThresholdOpsTest, threshold) {
    Gray<U8> img(4,5);
    Gray<U8> out(4,5);

    img.at(1,2) = 200;
    img.at(2,2) = 150;
    img.at(2,1) = 100;
    img.at(0,1) = 100;

    ThresholdOps::threshold(img,(U8)100,true,out);

    for( uint32_t y = 0; y < 5; y++ ) {
        for( uint32_t x = 0; x < 4; x++ ) {
            if( img.at(x,y) <= 100 ) {
                EXPECT_EQ(1,out.at(x,y));
            } else {
                EXPECT_EQ(0,out.at(x,y));
            }
        }
    }

    ThresholdOps::threshold(img,(U8)100,false,out);

    for( uint32_t y = 0; y < 5; y++ ) {
        for( uint32_t x = 0; x < 4; x++ ) {
            if( img.at(x,y) > 100 ) {
                EXPECT_EQ(1,out.at(x,y));
            } else {
                EXPECT_EQ(0,out.at(x,y));
            }
        }
    }
}

/**
 * A threshold wider than the pixel type must not wrap around. Matches Java where an int threshold is used
 */
TEST_F(ThresholdOpsTest, threshold_outside_range) {
    Gray<U8> img(4,5);
    Gray<U8> out(4,5);
    img.at(1,2) = 255;
    img.at(2,2) = 150;

    ThresholdOps::threshold(img,(int32_t)300,true,out);
    for( uint32_t i = 0; i < out.total_pixels(); i++ ) EXPECT_EQ(1,out.data[i]);
    ThresholdOps::threshold(img,(int32_t)300,false,out);
    for( uint32_t i = 0; i < out.total_pixels(); i++ ) EXPECT_EQ(0,out.data[i]);
    ThresholdOps::threshold(img,(int32_t)-1,true,out);
    for( uint32_t i = 0; i < out.total_pixels(); i++ ) EXPECT_EQ(0,out.data[i]);
    ThresholdOps::threshold(img,(int32_t)-1,false,out);
    for( uint32_t i = 0; i < out.total_pixels(); i++ ) EXPECT_EQ(1,out.data[i]);
}

/// threshold_local() on sub-images, with pixels at and next to their thresholds. Row 0 is near its down threshold and
/// row 1 near its up one, so a wrong inequality, or scaling the wrong side of it, changes the output
template<class E>
void check_threshold_local() {
    Gray<E> input_parent(5, 6), local_parent(5, 6);
    Gray<U8> output_parent(5, 6);
    Gray<E> input = input_parent.makeSubimage(1, 2, 4, 4);
    Gray<E> local = local_parent.makeSubimage(1, 2, 4, 4);
    Gray<U8> output = output_parent.makeSubimage(1, 2, 4, 4);
    const E input_values[2][3] = {{4, 5, 6}, {8, 10, 12}};
    const E local_values[2] = {10, 5};
    for (uint32_t y = 0; y < 2; y++) {
        for (uint32_t x = 0; x < 3; x++) {
            input.at(x, y) = input_values[y][x];
            local.at(x, y) = local_values[y];
        }
    }

    // down: input <= local*scale, up: input*scale > local
    const U8 expected_down[2][3] = {{1, 1, 0}, {0, 0, 0}};
    const U8 expected_up[2][3] = {{0, 0, 0}, {0, 0, 1}};
    for (bool down : {true, false}) {
        ThresholdOps::threshold_local(input, local, 0.5f, down, output);
        for (uint32_t y = 0; y < 2; y++) {
            for (uint32_t x = 0; x < 3; x++) {
                const U8 expected = down ? expected_down[y][x] : expected_up[y][x];
                EXPECT_EQ(expected, output.at(x, y)) << x << " " << y << " down " << down;
            }
        }
    }
}

TEST_F(ThresholdOpsTest, threshold_local_U8) { check_threshold_local<U8>(); }
TEST_F(ThresholdOpsTest, threshold_local_F32) { check_threshold_local<F32>(); }

/// Integer images: the threshold is cast to int as Java does, so NaN is 0 and values beyond int saturate. F64 keeps the
/// threshold's precision
TEST_F(ThresholdOpsTest, threshold_double_java_cast) {
    Gray<S32> img(5, 1);
    const S32 values[] = {std::numeric_limits<S32>::min(), -1, 0, 1, std::numeric_limits<S32>::max()};
    for (uint32_t x = 0; x < 5; x++) img.at(x, 0) = values[x];
    Gray<U8> found;
    for (double t : {std::numeric_limits<double>::quiet_NaN(), 1e20, -1e20, 0.5, -0.5, 2147483647.0}) {
        for (bool down : {true, false}) {
            ThresholdOps::threshold_double(img, t, down, found);
            const int64_t ti = java_int(t);
            for (uint32_t x = 0; x < 5; x++)
                ASSERT_EQ(down ? values[x] <= ti : values[x] > ti, found.at(x, 0)) << "t=" << t << " down=" << down;
        }
    }

    Gray<F64> f64(1, 1);
    f64.at(0, 0) = 0.1000000001;
    ThresholdOps::threshold_double(f64, 0.1, true, found);
    ASSERT_EQ(0, found.at(0, 0));
}

class GlobalOtsuBinaryFilterTest : public boofcv::BoofCPPTest {};

TEST_F(GlobalOtsuBinaryFilterTest, scale) { threshold_checks::global_otsu_scale(); }
TEST_F(GlobalOtsuBinaryFilterTest, min_value_offset) { threshold_checks::global_otsu_min_value_offset(); }

class GlobalFixedBinaryFilterTest : public boofcv::BoofCPPTest {};

TEST_F(GlobalFixedBinaryFilterTest, double_threshold) { threshold_checks::global_fixed_double_threshold(); }

class LocalMeanBinaryFilterTest : public boofcv::BoofCPPTest {};

TEST_F(LocalMeanBinaryFilterTest, naive) { threshold_checks::local_mean_naive(rng); }
TEST_F(LocalMeanBinaryFilterTest, zero_radius_U8) { threshold_checks::local_mean_zero_radius<U8>(); }
TEST_F(LocalMeanBinaryFilterTest, zero_radius_F32) { threshold_checks::local_mean_zero_radius<F32>(); }
TEST_F(LocalMeanBinaryFilterTest, zero_radius_U16) { threshold_checks::local_mean_zero_radius<U16>(); }

namespace {
    /// localGaussian() is the threshold of each pixel with the Gaussian blur of the image, of a sub-image
    template<class E>
    void check_local_gaussian( std::mt19937& rng ) {
        using K = typename TypeInfo<E>::signed_type;
        Gray<E> parent(40, 35);
        ImageMiscOps::fill_uniform(parent, (E)0, (E)200, rng);
        Gray<E> input = parent.makeSubimage(3, 2, 33, 30);
        const Kernel1D<K> kernel(2, {(K)1, (K)3, (K)5, (K)3, (K)1});
        Gray<E> blurred, storage, storage1, storage2;
        BlurImageOps::gaussian(input, blurred, kernel, kernel, storage);
        for (bool down : {true, false}) {
            Gray<U8> expected(input.width, input.height), found;
            ThresholdOps::threshold_local(input, blurred, 0.95f, down, expected);
            LocalGaussianBinaryFilter<E> alg(ConfigLength::fixed(5), 0.95f, down);
            alg.method.kernel = kernel;
            alg.process(input, found);
            check_identical(expected, found, "down=" + std::to_string(down));
        }
    }
}

class LocalGaussianBinaryFilterTest : public boofcv::BoofCPPTest {};

TEST_F(LocalGaussianBinaryFilterTest, threshold_of_blur_U8) { check_local_gaussian<U8>(rng); }
TEST_F(LocalGaussianBinaryFilterTest, threshold_of_blur_U16) { check_local_gaussian<U16>(rng); }
TEST_F(LocalGaussianBinaryFilterTest, threshold_of_blur_F32) { check_local_gaussian<F32>(rng); }

TEST_F(ThresholdOpsTest, computeOtsu) {
    // This is intentionally omitted and is handled by comparing it to Java
    // a port of the java unit test would be complex
}

class ComputeOtsuTest : public boofcv::BoofCPPTest {};

TEST_F(ComputeOtsuTest, ComputeOtsu) {
    // Test of the class ComputeOtsu is intentionally omitted. Done by comparing results to Java
}

class JavaIntTest : public boofcv::BoofCPPTest {};

TEST_F(JavaIntTest, like_java) {
    using limits = std::numeric_limits<int32_t>;
    EXPECT_EQ(2, java_int(2.9));
    EXPECT_EQ(-2, java_int(-2.9));
    EXPECT_EQ(0, java_int(std::numeric_limits<double>::quiet_NaN()));
    EXPECT_EQ(limits::max(), java_int(1e20));
    EXPECT_EQ(limits::max(), java_int(limits::max() + 0.5));
    EXPECT_EQ(limits::min(), java_int(-1e20));
    EXPECT_EQ(limits::min(), java_int(limits::min() - 0.5));
}

class ComputeOtsuNonEmptyTest : public boofcv::BoofCPPTest {};

/// Same results as ComputeOtsu on random histograms, sparse and dense, symmetric ones, whose variances tie, and two
/// adjacent bins, whose means are closest
TEST_F(ComputeOtsuNonEmptyTest, same_as_ComputeOtsu) {
    std::uniform_real_distribution<double> uniform(0, 1);
    for (int kind = 0; kind < 5; kind++) {
        for (int trial = 0; trial < 20; trial++) {
            GrowArray<uint32_t> histogram(256);
            std::fill(histogram.data, histogram.data + 256, 0);
            if (kind < 3) {
                const double fill = kind == 0 ? 0.02 : kind == 1 ? 0.3 : 1.0;
                for (uint32_t i = 0; i < 256; i++)
                    histogram[i] = uniform(rng) < fill ? rng()%1000 : 0;
            } else if (kind == 3) {
                for (uint32_t i = 0; i < 128; i++)
                    histogram[i] = histogram[255 - i] = uniform(rng) < 0.3 ? 1 + rng()%3 : 0;
            } else {
                const uint32_t bin = rng()%255;
                histogram[bin] = 1 + rng()%1000;
                histogram[bin + 1] = 1 + rng()%1000;
            }
            std::vector<uint32_t> bins, counts;
            uint32_t total = 0;
            for (uint32_t i = 0; i < 256; i++) {
                total += histogram[i];
                if (histogram[i] != 0) {
                    bins.push_back(i);
                    counts.push_back(histogram[i]);
                }
            }
            for (bool otsu2 : {true, false})
                for (double tuning : {0.0, 0.5, 2.0})
                    for (bool down : {true, false})
                        for (double scale : {0.95, 1.0, 1.5}) {
                            ComputeOtsu expected(otsu2, tuning, down, scale);
                            ComputeOtsuNonEmpty found(otsu2, tuning, down, scale);
                            expected.compute(histogram, total);
                            found.compute(bins.data(), counts.data(), (uint32_t)bins.size(), total);
                            ASSERT_EQ(expected.threshold, found.threshold) << "kind " << kind;
                            ASSERT_EQ(expected.variance, found.variance) << "kind " << kind;
                        }
        }
    }
}

namespace {
    /// BoofCV's GThresholdImageOps.computeEntropy(histogram, length, totalPixels), line by line
    uint32_t entropy_reference( const GrowArray<uint32_t>& histogram, uint32_t total ) {
        const uint32_t length = histogram.size;
        std::vector<double> p(length);
        for (uint32_t i = 0; i < length; i++) {
            uint32_t h = histogram.data[i];
            if (h == 0) {
                p[i] = 0;
            } else {
                p[i] = h/(double)total;
                p[i] *= std::log(p[i]);
            }
        }
        double best_score = 0;
        uint32_t best_index = 0;
        uint32_t count_f = 0;
        for (uint32_t i = 0; i < length; i++) {
            count_f += histogram.data[i];
            double sum_f = count_f/(double)total;
            if (sum_f == 0 || sum_f == 1.0)
                continue;
            double sum_b = 1.0 - sum_f;
            double ha = 0;
            for (uint32_t j = 0; j <= i; j++)
                ha += p[j];
            ha /= sum_f;
            double hb = 0;
            for (uint32_t j = i + 1; j < length; j++)
                hb += p[j];
            hb /= sum_b;
            double entropy = std::log(sum_f) + std::log(sum_b) - ha - hb;
            if (entropy > best_score) {
                best_score = entropy;
                best_index = i;
            }
        }
        return best_index;
    }
}

class ComputeEntropyTest : public boofcv::BoofCPPTest {};

/// Same threshold as BoofCV's loop over every bin, on random histograms, sparse and dense, and with every pixel in
/// one bin
TEST_F(ComputeEntropyTest, same_as_every_bin) {
    for (uint32_t length : {1u, 2u, 10u, 256u, 1000u}) {
        for (double fill : {0.0, 0.02, 0.3, 1.0}) {
            for (int trial = 0; trial < 20; trial++) {
                GrowArray<uint32_t> histogram(length);
                uint32_t total = 0;
                for (uint32_t i = 0; i < length; i++) {
                    histogram[i] = std::uniform_real_distribution<double>(0, 1)(rng) < fill ? rng()%1000 : 0;
                    total += histogram[i];
                }
                ASSERT_EQ(entropy_reference(histogram, total), ThresholdOps::computeEntropy(histogram, total));
            }
        }
        GrowArray<uint32_t> one(length);
        for (uint32_t i = 0; i < length; i++)
            one[i] = 0;
        one[length/2] = 50;
        ASSERT_EQ(entropy_reference(one, 50), ThresholdOps::computeEntropy(one, 50));
    }
}

class GlobalEntropyBinaryFilterTest : public boofcv::BoofCPPTest {};

/// The entropy threshold, a histogram index, offset by min_value and scaled. The rest of GlobalBinaryFilter is
/// tested through GlobalOtsuBinaryFilter
TEST_F(GlobalEntropyBinaryFilterTest, offset_and_scale) {
    Gray<U8> img(20, 10);
    for (uint32_t i = 0; i < img.total_pixels(); i++) img.data[i] = static_cast<U8>(20 + (i*37)%181);
    Gray<U8> found, expected;
    double entropy = ThresholdOps::computeEntropy(img, 20, 200) + 20.0;
    for (double scale : {1.0, 0.8}) {
        for (bool down : {true, false}) {
            GlobalEntropyBinaryFilter<U8> alg(20, 200, down, scale);
            alg.process(img, found);
            ThresholdOps::threshold_double(img, entropy*(down ? scale : 1.0/scale), down, expected);
            check_identical(expected, found, "scale=" + std::to_string(scale) + " down=" + std::to_string(down));
        }
    }
}
