#include <algorithm>
#include <cmath>
#include <stdexcept>
#include <vector>

#include "boofcv/binary_ops.h"
#include "boofcv/sanity_checks.h"

using namespace boofcv;

void boofcv::BinaryImageOps::logicAnd(const Gray<U8>& inputA , const Gray<U8>& inputB , Gray<U8>& output )
{
    checkSameShape(inputA, inputB);
    output.reshape(inputA.width,inputA.height);

    for( uint32_t y = 0; y < inputA.height; y++ ) {
        uint32_t indexA = inputA.offset + y*inputA.stride;
        uint32_t indexB = inputB.offset + y*inputB.stride;
        uint32_t indexOut = output.offset + y*output.stride;

        int end = indexA + inputA.width;
        for( ; indexA < end; indexA++,indexB++,indexOut++) {
            output.data[indexOut] = static_cast<U8>(inputA.data[indexA] && inputB.data[indexB]);
        }
    }
}

void boofcv::BinaryImageOps::logicOr(const Gray<U8>& inputA , const Gray<U8>& inputB , Gray<U8>& output )
{
    checkSameShape(inputA, inputB);
    output.reshape(inputA.width,inputA.height);

    for( uint32_t y = 0; y < inputA.height; y++ ) {
        uint32_t indexA = inputA.offset + y*inputA.stride;
        uint32_t indexB = inputB.offset + y*inputB.stride;
        uint32_t indexOut = output.offset + y*output.stride;

        uint32_t end = indexA + inputA.width;
        for( ; indexA < end; indexA++,indexB++,indexOut++) {
            output.data[indexOut] = static_cast<U8>(inputA.data[indexA] || inputB.data[indexB]);
        }
    }
}

void boofcv::BinaryImageOps::erode4(const Gray<U8>& input, Gray<U8>& output) {
    output.reshape(input.width,input.height);

    const int h = input.height - 1;
    const int w = input.width - 2;

    for (uint32_t y = 1; y < h; y++) {
        uint32_t indexIn = input.offset + y * input.stride + 1;
        uint32_t indexOut = output.offset + y * output.stride + 1;

        const uint32_t end = indexIn + w;

        for (; indexIn < end; indexIn++, indexOut++) {
            if ((input.data[indexIn] + input.data[indexIn - 1] + input.data[indexIn + 1] +
                 input.data[indexIn - input.stride] + input.data[indexIn + input.stride]) == 5)
                output.data[indexOut] = 1;
            else
                output.data[indexOut] = 0;
        }
    }
}

void boofcv::BinaryImageOps::dilate4(const Gray<U8>& input, Gray<U8>& output) {
    output.reshape(input.width,input.height);

    const int h = input.height - 1;
    const int w = input.width - 2;

    for (uint32_t y = 1; y < h; y++) {
        uint32_t indexIn = input.offset + y * input.stride + 1;
        uint32_t indexOut = output.offset + y * output.stride + 1;

        const uint32_t end = indexIn + w;

        for (; indexIn < end; indexIn++, indexOut++) {
            if ((input.data[indexIn] +
                 input.data[indexIn - 1] + input.data[indexIn + 1] +
                 input.data[indexIn - input.stride] + input.data[indexIn + input.stride]) > 0)
                output.data[indexOut] = 1;
            else
                output.data[indexOut] = 0;
        }
    }
}

namespace {
    /// Otsu's last step: penalizes regions with little texture by 'tuning', then scales the threshold.
    /// The int casts saturate where a C++ cast would be undefined. That only happens for an absurd tuning
    /// or scale, whose binary image is useless either way
    void otsu_tune_and_scale( double& threshold, double& variance, double tuning, bool down, double scale ) {
        variance += 0.001; // avoid divide by zero
        // multiply by threshold twice in an effort to have the image's scaling not effect the tuning parameter
        const int32_t adjustment = boofcv::java_int(tuning*threshold*tuning*threshold/variance + 0.5);
        threshold += down ? -(double)adjustment : (double)adjustment;
        threshold = boofcv::java_int(scale*std::max(threshold, 0.0) + 0.5);
    }
}

boofcv::ComputeOtsu::ComputeOtsu(bool useOtsu2, double tuning, bool down, double scale) {
    this->useOtsu2 = useOtsu2;
    this->tuning = tuning;
    this->down = down;
    this->scale = scale;
}

boofcv::ComputeOtsu::ComputeOtsu( bool useOtsu2 , bool down ) : ComputeOtsu(useOtsu2,0,down,1.0) {
}

void boofcv::ComputeOtsu::compute(const GrowArray<uint32_t>&histogram , uint32_t totalPixels) {
    if( useOtsu2 ) {
        computeOtsu2(histogram,totalPixels);
    } else {
        computeOtsu(histogram,totalPixels);
    }

    otsu_tune_and_scale(threshold, variance, tuning, down, scale);
}

void boofcv::ComputeOtsu::computeOtsu(const GrowArray<uint32_t>& histogram , uint32_t totalPixels ) {
    double dlength = histogram.size;
    double sum = 0;
    for (uint32_t i = 0; i < histogram.size; i++)
        sum += (i / dlength) * histogram[i];

    double sumB = 0;
    uint32_t wB = 0;

    variance = 0;
    threshold = 0;

    uint32_t i;
    for (i = 0; i < histogram.size; i++) {
        wB += histogram[i];               // Weight Background
        if (wB == 0) continue;

        uint32_t wF = totalPixels - wB;        // Weight Foreground
        if (wF == 0) break;

        double f = i / dlength;
        sumB += f * histogram[i];

        double mB = sumB / wB;            // Mean Background
        double mF = (sum - sumB) / wF;    // Mean Foreground

        // Calculate Between Class Variance
        double varBetween = (double) wB * (double) wF * (mB - mF) * (mB - mF);

        // Check if new maximum found
        if (varBetween > variance) {
            variance = varBetween;
            threshold = i;
        }
    }
}

void boofcv::ComputeOtsu::computeOtsu2(const GrowArray<uint32_t>&histogram , uint32_t totalPixels ) {
    double dlength = histogram.size;
    double sum = 0;
    for (int i = 0; i < histogram.size; i++)
        sum += (i / dlength) * histogram[i];

    double sumB = 0;
    uint32_t wB = 0;

    variance = 0;
    threshold = 0;

    double selectedMB=0;
    double selectedMF=0;

    uint32_t i;
    for (i = 0; i < histogram.size; i++) {
        wB += histogram[i];               // Weight Background
        if (wB == 0) continue;

        uint32_t wF = totalPixels - wB;        // Weight Foreground
        if (wF == 0) break;

        double f = i / dlength;
        sumB += f * histogram[i];

        double mB = sumB / wB;            // Mean Background
        double mF = (sum - sumB) / wF;    // Mean Foreground

        // Calculate Between Class Variance
        double varBetween = (double) wB * (double) wF * (mB - mF) * (mB - mF);

        // Check if new maximum found
        if (varBetween > variance) {
            variance = varBetween;
            selectedMB = mB;
            selectedMF = mF;
        }
    }

    // select a threshold which maximizes the distance between the two distributions. In pathological
    // cases there's a dead zone where all the values are equally good and it would select a value with a low index
    // arbitrarily. Then if you scaled the threshold it would reject everything
    threshold = histogram.size*(selectedMB+selectedMF)/2.0;
}

namespace boofcv {
    uint32_t ThresholdOps::computeEntropy( const GrowArray<uint32_t>& histogram, uint32_t total_pixels ) {
        // p[i]*ln(p[i]) of each non-empty bin, as BoofCV computes it
        std::vector<uint32_t> bins;
        std::vector<double> p;
        for (uint32_t i = 0; i < histogram.size; i++) {
            if (histogram.data[i] == 0)
                continue;
            double pi = histogram.data[i]/(double)total_pixels;
            bins.push_back(i);
            p.push_back(pi*std::log(pi));
        }

        double best_score = 0;
        uint32_t best_index = 0;
        uint32_t count_f = 0;
        // BoofCV sums HA from the first bin for each threshold. Adding in the same order gives the same sums
        double sum_ha = 0;

        for (size_t k = 0; k < bins.size(); k++) {
            count_f += histogram.data[bins[k]];
            sum_ha += p[k];
            double sum_f = count_f/(double)total_pixels;
            if (sum_f == 0 || sum_f == 1.0)
                continue;
            double sum_b = 1.0 - sum_f;

            double ha = sum_ha/sum_f;
            double hb = 0;
            for (size_t j = k + 1; j < bins.size(); j++)
                hb += p[j];
            hb /= sum_b;

            double entropy = std::log(sum_f) + std::log(sum_b) - ha - hb;
            if (entropy > best_score) {
                best_score = entropy;
                best_index = bins[k];
            }
        }
        return best_index;
    }

    void ComputeOtsuNonEmpty::compute( const uint32_t* bins, const uint32_t* counts, uint32_t n,
                                       uint32_t totalPixels ) {
        // Signed, since SSE converts only signed 64-bit integers to double in one instruction
        int64_t wB = 0, sB = 0;
        for (uint32_t j = 0; j < n; j++) {
            wB += counts[j];
            sB += (int64_t)bins[j]*counts[j];
            weights[j] = (double)wB;
            sums[j] = (double)sB;
        }
        // ComputeOtsu stops at the bin whose foreground weight is 0, which can only be the last
        const uint32_t m = n > 0 && weights[n - 1] == (double)totalPixels ? n - 1 : n;

        // ComputeOtsu's arithmetic for each bin, from the exact sums
        const double dlength = 256.0;
        const double sum = (double)sB/dlength;
        const double total = totalPixels;
        const double* __restrict w = weights;
        const double* __restrict s = sums;
        double* __restrict v = variances;
        for (uint32_t j = 0; j < m; j++) {
            const double wF = total - w[j];
            const double sumB = s[j]/dlength;
            const double mB = sumB/w[j];          // Mean Background
            const double mF = (sum - sumB)/wF;    // Mean Foreground
            v[j] = w[j]*wF*(mB - mF)*(mB - mF);   // Between Class Variance
        }

        // The first bin with the largest variance, as ComputeOtsu's running maximum selects it
        variance = 0;
        uint32_t selected = m;
        for (uint32_t j = 0; j < m; j++) {
            if (v[j] > variance) {
                variance = v[j];
                selected = j;
            }
        }
        threshold = 0;
        if (selected < m) {
            if (useOtsu2) {
                const double sumB = s[selected]/dlength;
                const double mB = sumB/w[selected];
                const double mF = (sum - sumB)/(total - w[selected]);
                threshold = dlength*(mB + mF)/2.0;
            } else {
                threshold = bins[selected];
            }
        }

        otsu_tune_and_scale(threshold, variance, tuning, down, scale);
    }

    namespace {
        /// Horizontal means of R rows, rounded as in BlurImageOps::mean(). Prefix sums of each row are computed R rows
        /// at a time, so only their adds are serial and they overlap, then each window's sum is a difference of two
        /// prefix sums
        template<int R>
        void horizontal_means( const U8* const rows[], U8* const out[], uint32_t width, uint32_t radius,
                               std::vector<uint32_t>& prefix ) {
            const uint32_t stride = width + 1;
            prefix.resize(R*stride);
            uint32_t* p[R];
            uint32_t sum[R];
            for (int r = 0; r < R; r++) {
                p[r] = &prefix[r*stride];
                p[r][0] = 0;
                sum[r] = 0;
            }
            for (uint32_t x = 0; x < width; x++) {
                for (int r = 0; r < R; r++) {
                    sum[r] += rows[r][x];
                    p[r][x + 1] = sum[r];
                }
            }

            // Windows in [inner0, inner1) are inside the image
            const uint32_t inner0 = std::min(radius, width);
            const uint32_t inner1 = std::max(inner0, width > radius ? width - radius : 0);
            const MeanDivisor<U8> divisor(2*radius + 1);
            for (int r = 0; r < R; r++) {
                const uint32_t* prefix_r = p[r];
                U8* o = out[r];
                for (uint32_t x = 0; x < inner0; x++) {
                    const uint32_t upper = std::min(x + radius, width - 1) + 1;
                    o[x] = (U8)((prefix_r[upper] - prefix_r[0] + upper/2)/upper);
                }
                const uint32_t* upper = prefix_r + radius + 1;
                const uint32_t* lower = prefix_r - radius;
                if (divisor.uses_multiply32()) {
                    for (uint32_t x = inner0; x < inner1; x++)
                        o[x] = divisor.multiply32(upper[x] - lower[x]);
                } else {
                    for (uint32_t x = inner0; x < inner1; x++)
                        o[x] = divisor(upper[x] - lower[x]);
                }
                for (uint32_t x = inner1; x < width; x++) {
                    const uint32_t lower_x = x > radius ? x - radius : 0;
                    const uint32_t count = width - lower_x;
                    o[x] = (U8)((prefix_r[width] - prefix_r[lower_x] + count/2)/count);
                }
            }
        }
    }

    void ThresholdOps::localMean_U8( const Gray<U8>& input, Gray<U8>& output, const ConfigLength& width_config,
                                     float scale, bool down ) {
        output.reshape(input.width, input.height);
        const uint32_t radius = (uint32_t)width_config.computeI(std::min(input.width, input.height))/2;
        if (radius == 0)
            throw std::invalid_argument("Radius must be > 0");
        if (input.width == 0 || input.height == 0)
            return;
        localMean_U8_rows(input, output, radius, scale, down, 0, input.height);
    }

    void ThresholdOps::localMean_U8_rows( const Gray<U8>& input, Gray<U8>& output, uint32_t radius, float scale,
                                          bool down, uint32_t y0, uint32_t y1 ) {
        const uint32_t width = input.width, height = input.height;
        // A window larger than the image covers the same pixels
        const uint32_t radius_x = std::min(radius, width);
        const uint32_t radius_y = std::min(radius, height);

        // Horizontal means of the rows in the vertical window, ROWS rows at a time. 'slots' rows are enough for the
        // window, the row leaving it and the rows computed ahead
        constexpr uint32_t ROWS = 4;
        const uint32_t slots = 2*radius_y + 1 + ROWS;
        std::vector<U8> means(slots*width);
        std::vector<uint32_t> prefix;
        // Before row y0 the sums have the window's rows except the one row y0 adds, and the row it removes
        const uint32_t first = y0 > radius_y ? y0 - radius_y - 1 : 0;
        uint32_t computed = first;
        auto row_mean = [&]( uint32_t y ) { return &means[(y%slots)*width]; };
        auto compute_rows = [&]( uint32_t rows_needed ) {
            while (computed < rows_needed) {
                const uint32_t n = std::min(ROWS, height - computed);
                const U8* src[ROWS];
                U8* dst[ROWS];
                for (uint32_t r = 0; r < n; r++) {
                    src[r] = &input.data[input.offset + (computed + r)*input.stride];
                    dst[r] = row_mean(computed + r);
                }
                if (n == ROWS) {
                    horizontal_means<ROWS>(src, dst, width, radius_x, prefix);
                } else {
                    for (uint32_t r = 0; r < n; r++)
                        horizontal_means<1>(src + r, dst + r, width, radius_x, prefix);
                }
                computed += n;
            }
        };

        // Column sums of the horizontal means in the vertical window. Loops use their own copy of the width, which
        // isn't captured by the lambdas, so the compiler knows that stores to U8 pixels don't change it
        const uint32_t w = width;
        std::vector<uint32_t> totals(w, 0);
        uint32_t* sums = totals.data();
        const uint32_t last = std::min(height, y0 + radius_y);
        compute_rows(last);
        for (uint32_t y = first; y < last; y++) {
            const U8* m = row_mean(y);
            for (uint32_t x = 0; x < w; x++)
                sums[x] += m[x];
        }

        for (uint32_t y = y0; y < y1; y++) {
            const U8* add = nullptr;
            const U8* remove = nullptr;
            if (y + radius_y < height) {
                compute_rows(y + radius_y + 1);
                add = row_mean(y + radius_y);
            }
            if (y > radius_y)
                remove = row_mean(y - radius_y - 1);

            const MeanDivisor<U8> divisor(window_count(y, radius_y, height));
            const U8* in = &input.data[input.offset + y*input.stride];
            U8* out = &output.data[output.offset + y*output.stride];

            // The lambdas below capture by value, so stores to U8 pixels can't change what they read
            if (add && remove && divisor.uses_multiply32()) {
                // Window inside the image: update the sums, divide and threshold in one loop
                threshold_local_row(in, out, w, scale, down, [=]( uint32_t x ) {
                    const uint32_t total = sums[x] + (add[x] - remove[x]);
                    sums[x] = total;
                    return divisor.multiply32(total);
                });
                continue;
            }
            if (add && remove) {
                for (uint32_t x = 0; x < w; x++)
                    sums[x] += add[x] - remove[x];
            } else if (add) {
                for (uint32_t x = 0; x < w; x++)
                    sums[x] += add[x];
            } else if (remove) {
                for (uint32_t x = 0; x < w; x++)
                    sums[x] -= remove[x];
            }
            threshold_local_row(in, out, w, scale, down, [=]( uint32_t x ) { return divisor(sums[x]); });
        }
    }
}
