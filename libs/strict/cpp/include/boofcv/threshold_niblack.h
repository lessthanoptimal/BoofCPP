#ifndef BOOFCPP_THRESHOLD_NIBLACK_H
#define BOOFCPP_THRESHOLD_NIBLACK_H

#include <cmath>
#include "boofcv/binary_ops.h"
#include "boofcv/image_blur.h"
#include "boofcv/image_statistics.h"
#include "boofcv/pixel_math.h"

namespace boofcv {

    /// Single threaded functions of ThresholdNiblackFamily and ThresholdNick. LocalStatistics_MT has the concurrent
    /// ones
    struct LocalStatistics {
        /// BlurImageOps::mean() with the same radius along x and y
        static void mean( const Gray<F32>& input, Gray<F32>& output, uint32_t radius, Gray<F32>& storage ) {
            BlurImageOps::mean(input, output, radius, radius, storage);
        }

        static void pow2( const Gray<F32>& input, Gray<F32>& output ) {
            PixelMath::pow2(input, output);
        }

        static F32 max( const Gray<F32>& input ) { return ImageStatistics::max(input); }

        static F32 min( const Gray<F32>& input ) { return ImageStatistics::min(input); }

        /// Calls block(y0, y1) on the rows of an image with 'height' rows. 'cost' is the operations per row
        template<class Block>
        static void rows( uint32_t height, uint64_t cost, Block block ) {
            (void)cost;
            block(0, height);
        }

        /// Local mean of the input and of its square, over the square region of ThresholdOps::local_radius().
        /// Returns the region's radius
        template<class Parts>
        static uint32_t means( const Gray<F32>& input, const ConfigLength& width, Gray<F32>& mean, Gray<F32>& pow2,
                               Gray<F32>& pow2_mean, Gray<F32>& storage ) {
            const uint32_t radius = ThresholdOps::local_radius(input, width);
            Parts::mean(input, mean, radius, storage);
            Parts::pow2(input, pow2);
            Parts::mean(pow2, pow2_mean, radius, storage);
            return radius;
        }

        /// output(x,y) = f(a(x,y), b(x,y)). 'a' and 'b' have the same shape
        template<class Parts, class O, class F>
        static void map( const Gray<F32>& a, const Gray<F32>& b, Gray<O>& output, F f ) {
            output.reshape(a.width, a.height);
            Parts::rows(a.height, 4*(uint64_t)a.width, [&]( uint32_t y0, uint32_t y1 ) {
                for (uint32_t y = y0; y < y1; y++) {
                    const F32* row_a = a.data + a.offset + y*a.stride;
                    const F32* row_b = b.data + b.offset + y*b.stride;
                    O* out = output.data + output.offset + y*output.stride;
                    for (uint32_t x = 0; x < a.width; x++)
                        out[x] = f(row_a[x], row_b[x]);
                }
            });
        }

        /// Thresholds each pixel with threshold(a(x,y), b(x,y)):
        ///
        ///     down:  output(x,y) = input(x,y) <= threshold
        ///     up:    output(x,y) = input(x,y) >= threshold
        ///
        /// 'a' and 'b' have the input's shape
        template<class Parts, class Threshold>
        static void threshold( const Gray<F32>& input, const Gray<F32>& a, const Gray<F32>& b, bool down,
                               Gray<U8>& output, Threshold threshold ) {
            output.reshape(input.width, input.height);
            // A local, since U8 stores could alias input.width and keep the loops from being vectorized
            const uint32_t width = input.width;
            Parts::rows(input.height, 8*(uint64_t)width, [&]( uint32_t y0, uint32_t y1 ) {
                for (uint32_t y = y0; y < y1; y++) {
                    const F32* in = input.data + input.offset + y*input.stride;
                    const F32* row_a = a.data + a.offset + y*a.stride;
                    const F32* row_b = b.data + b.offset + y*b.stride;
                    U8* out = output.data + output.offset + y*output.stride;
                    if (down) {
                        for (uint32_t x = 0; x < width; x++)
                            out[x] = in[x] <= threshold(row_a[x], row_b[x]) ? 1 : 0;
                    } else {
                        for (uint32_t x = 0; x < width; x++)
                            out[x] = in[x] >= threshold(row_a[x], row_b[x]) ? 1 : 0;
                    }
                }
            });
        }
    };

    /// The variants of ThresholdNiblackFamily, in the order of BoofCV's ThresholdNiblackFamily.Variant
    enum class NiblackVariant { NIBLACK, SAUVOLA, WOLF_JOLION };

    /// BoofCV's ThresholdNiblackFamily. Thresholds each pixel with the mean and standard deviation of the region
    /// around it:
    ///
    ///     mean = local mean of the input,  stdev = sqrt(local mean of input^2 - mean^2)
    ///     Niblack:      threshold = mean + k*stdev
    ///     Sauvola:      threshold = mean*(1 + k*(stdev/max(stdev) - 1))
    ///     Wolf-Jolion:  threshold = mean + k*(stdev/max(stdev) - 1)*(mean - min(input))
    ///
    /// A negative difference under the square root gives a NaN stdev
    class ThresholdNiblackFamily : public InputToBinary<Gray<F32>> {
    public:
        ConfigLength width;
        float k;
        bool down;
        NiblackVariant variant;

        ThresholdNiblackFamily( const ConfigLength& width, float k, bool down, NiblackVariant variant ) :
                width(width), k(k), down(down), variant(variant) {}

        void process( const Gray<F32>& input, Gray<U8>& output ) override {
            process_with<LocalStatistics>(input, output);
        }

        /// process() with the functions of Parts, LocalStatistics or LocalStatistics_MT
        template<class Parts>
        void process_with( const Gray<F32>& input, Gray<U8>& output ) {
            LocalStatistics::means<Parts>(input, width, mean, pow2, pow2_mean, storage);
            LocalStatistics::map<Parts>(pow2_mean, mean, stdev, []( F32 p, F32 m ) {
                return (F32)std::sqrt((double)(p - m*m));
            });

            const float k = this->k;
            switch (variant) {
                case NiblackVariant::NIBLACK:
                    LocalStatistics::threshold<Parts>(input, mean, stdev, down, output, [k]( F32 m, F32 s ) {
                        return m + k*s;
                    });
                    break;

                case NiblackVariant::SAUVOLA: {
                    const F32 max_stdev = Parts::max(stdev);
                    LocalStatistics::threshold<Parts>(input, mean, stdev, down, output, [k, max_stdev]( F32 m, F32 s ) {
                        return m*(1.0f + k*(s/max_stdev - 1.0f));
                    });
                } break;

                case NiblackVariant::WOLF_JOLION: {
                    const F32 max_stdev = Parts::max(stdev);
                    const F32 min_intensity = Parts::min(input);
                    LocalStatistics::threshold<Parts>(input, mean, stdev, down, output,
                                                      [k, max_stdev, min_intensity]( F32 m, F32 s ) {
                        return m + k*(s/max_stdev - 1.0f)*(m - min_intensity);
                    });
                } break;
            }
        }

    private:
        Gray<F32> mean, pow2, pow2_mean, stdev, storage;
    };

    /// BoofCV's ThresholdNick. Thresholds each pixel with the mean and the mean of the squares of the region around it:
    ///
    ///     threshold = mean + k*sqrt(mean of input^2 - mean^2/N), N = pixels in the region
    class ThresholdNick : public InputToBinary<Gray<F32>> {
    public:
        ConfigLength width;
        float k;
        bool down;

        ThresholdNick( const ConfigLength& width, float k, bool down ) : width(width), k(k), down(down) {}

        void process( const Gray<F32>& input, Gray<U8>& output ) override {
            process_with<LocalStatistics>(input, output);
        }

        /// process() with the functions of Parts, LocalStatistics or LocalStatistics_MT
        template<class Parts>
        void process_with( const Gray<F32>& input, Gray<U8>& output ) {
            const uint32_t side = 2*LocalStatistics::means<Parts>(input, width, mean, pow2, pow2_mean, storage) + 1;
            const F32 np = (F32)(int32_t)(side*side);
            const float k = this->k;
            LocalStatistics::threshold<Parts>(input, mean, pow2_mean, down, output, [k, np]( F32 m, F32 p ) {
                return m + k*(F32)std::sqrt((double)(p - (m*m/np)));
            });
        }

    private:
        Gray<F32> mean, pow2, pow2_mean, storage;
    };
}

#endif
