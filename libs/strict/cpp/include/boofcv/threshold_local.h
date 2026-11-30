#ifndef BOOFCPP_THRESHOLD_LOCAL_H
#define BOOFCPP_THRESHOLD_LOCAL_H

#include <cmath>
#include "boofcv/binary_ops.h"
#include "boofcv/image_blur.h"
#include "boofcv/image_statistics.h"
#include "boofcv/pixel_math.h"

namespace boofcv {

    /// Single threaded functions of the local thresholds, ThresholdNiblackFamily, ThresholdNick and
    /// ThresholdLocalOtsu. LocalStatistics_MT has the concurrent ones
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

    /// BoofCV's ThresholdLocalOtsu. Thresholds each pixel with Otsu's threshold of the histogram of the square region
    /// centered on it, a region that's moved inside the image near its border:
    ///
    ///     for each inner row, concurrently:  histogram of its first region, then slide it along the row
    ///     border: the regions along the top and right, then along the left and bottom
    ///
    /// An inner pixel is thresholded with its own region, a border pixel with the closest region inside the image
    class ThresholdLocalOtsu : public InputToBinary<Gray<U8>> {
    public:
        bool otsu2;
        ConfigLength region_width;
        double tuning;
        double scale;
        bool down;

        ThresholdLocalOtsu( bool otsu2, const ConfigLength& region_width, double tuning, double scale, bool down ) :
                otsu2(otsu2), region_width(region_width), tuning(tuning), scale(scale), down(down) {}

        void process( const Gray<U8>& input, Gray<U8>& output ) override {
            process_with<LocalStatistics>(input, output);
        }

        /// process() with the rows of LocalStatistics or LocalStatistics_MT
        template<class Parts>
        void process_with( const Gray<U8>& input, Gray<U8>& output ) {
            output.reshape(input.width, input.height);
            uint32_t width = (uint32_t)region_width.computeI(std::min(input.width, input.height));
            if (input.width < width || input.height < width)
                width = std::min(input.width, input.height);

            const uint32_t y0 = width/2, x0 = width/2;
            const uint32_t y1 = input.height - (width - y0);
            const uint32_t x1 = input.width - (width - x0);
            const uint32_t inner_width = x1 - x0;
            Parts::rows(y1 - y0, (uint64_t)inner_width*(2*width + 512), [&]( uint32_t r0, uint32_t r1 ) {
                Region region(*this, width);
                for (uint32_t y = y0 + r0; y < y0 + r1; y++) {
                    const U8* in = input.data + input.offset + y*input.stride + x0;
                    U8* out = output.data + output.offset + y*output.stride + x0;
                    region.compute_histogram(0, y - y0, input);
                    out[0] = region.threshold(in[0]);
                    for (uint32_t x = x0 + 1; x < x1; x++) {
                        region.update_x(x - x0, y - y0, input);
                        out[x - x0] = region.threshold(in[x - x0]);
                    }
                }
            });
            Region region(*this, width);
            apply_to_border(input, output, x0, y0, x1, y1, region);
        }

    private:
        /// Histogram of a region and its threshold. Bits of 'nonempty' mark the bins with pixels, so Otsu's threshold
        /// is computed with ComputeOtsuNonEmpty over those bins only, which gives the same threshold as over every bin
        class Region {
        public:
            Region( const ThresholdLocalOtsu& alg, uint32_t width ) :
                    otsu(alg.otsu2, alg.tuning, alg.down, alg.scale), width(width) {}

            /// 1 if the pixel passes the region's threshold
            U8 threshold( U8 value ) const {
                return (value <= otsu.threshold) == otsu.down ? 1 : 0;
            }

            /// Histogram of the region whose top-left corner is (x0, y0)
            void compute_histogram( uint32_t x0, uint32_t y0, const Gray<U8>& input ) {
                std::fill(histogram, histogram + 256, 0);
                for (uint32_t y = 0; y < width; y++) {
                    const U8* row = input.data + input.offset + (y0 + y)*input.stride + x0;
                    for (uint32_t x = 0; x < width; x++)
                        histogram[row[x]]++;
                }
                std::fill(nonempty, nonempty + 4, 0);
                for (uint32_t i = 0; i < 256; i++)
                    nonempty[i/64] |= (uint64_t)(histogram[i] != 0) << (i%64);
                compute_threshold();
            }

            /// Moves the region one pixel right, to top-left corner (x0, y0). Does nothing at x0 = 0
            void update_x( uint32_t x0, uint32_t y0, const Gray<U8>& input ) {
                if (x0 == 0)
                    return;
                const U8* column = input.data + input.offset + y0*input.stride + x0 - 1;
                for (uint32_t y = 0; y < width; y++, column += input.stride) {
                    remove(column[0]);
                    add(column[width]);
                }
                compute_threshold();
            }

            /// Moves the region one pixel down, to top-left corner (x0, y0). Does nothing at y0 = 0
            void update_y( uint32_t x0, uint32_t y0, const Gray<U8>& input ) {
                if (y0 == 0)
                    return;
                const U8* row = input.data + input.offset + (y0 - 1)*input.stride + x0;
                for (uint32_t x = 0; x < width; x++) {
                    remove(row[x]);
                    add(row[x + width*input.stride]);
                }
                compute_threshold();
            }

            /// Thresholds the pixels in [x0, x1) x [y0, y1) with the region's threshold
            void apply( uint32_t x0, uint32_t y0, uint32_t x1, uint32_t y1, const Gray<U8>& input,
                        Gray<U8>& output ) const {
                for (uint32_t y = y0; y < y1; y++) {
                    const U8* in = input.data + input.offset + y*input.stride;
                    U8* out = output.data + output.offset + y*output.stride;
                    for (uint32_t x = x0; x < x1; x++)
                        out[x] = threshold(in[x]);
                }
            }

        private:
            uint32_t histogram[256];
            uint64_t nonempty[4];
            uint32_t bins[256], counts[256];
            ComputeOtsuNonEmpty otsu;
            uint32_t width;

            void add( U8 value ) {
                if (histogram[value]++ == 0)
                    nonempty[value/64] |= (uint64_t)1 << (value%64);
            }

            void remove( U8 value ) {
                if (--histogram[value] == 0)
                    nonempty[value/64] &= ~((uint64_t)1 << (value%64));
            }

            void compute_threshold() {
                uint32_t n = 0;
                for (uint32_t word = 0; word < 4; word++) {
                    for (uint64_t bits = nonempty[word]; bits != 0; bits &= bits - 1) {
                        const uint32_t bin = word*64 + (uint32_t)__builtin_ctzll(bits);
                        bins[n] = bin;
                        counts[n++] = histogram[bin];
                    }
                }
                otsu.compute(bins, counts, n, width*width);
            }
        };

        /// BoofCV's ThresholdLocalOtsu.applyToBorder(). (x0, y0) and (x1, y1) bound the inner pixels' region corners
        static void apply_to_border( const Gray<U8>& input, Gray<U8>& output, uint32_t x0, uint32_t y0, uint32_t x1,
                                     uint32_t y1, Region& region ) {
            // top-left corner
            region.compute_histogram(0, 0, input);
            region.apply(0, 0, x0 + 1, y0 + 1, input, output);
            // top-middle
            for (uint32_t x = x0 + 1; x < x1; x++) {
                region.update_x(x - x0, 0, input);
                region.apply(x, 0, x + 1, y0, input, output);
            }
            // top-right
            region.update_x(x1 - x0, 0, input);
            region.apply(x1, 0, input.width, y0 + 1, input, output);
            // middle-right
            for (uint32_t y = y0 + 1; y < y1; y++) {
                region.update_y(x1 - x0, y - y0, input);
                region.apply(x1, y, input.width, y + 1, input, output);
            }
            // bottom-right
            region.update_y(x1 - x0, y1 - y0, input);
            region.apply(x1, y1, input.width, input.height, input, output);

            // middle-left, starting over from the top-left
            region.compute_histogram(0, 0, input);
            for (uint32_t y = y0 + 1; y < y1; y++) {
                region.update_y(0, y - y0, input);
                region.apply(0, y, x0, y + 1, input, output);
            }
            // bottom-left
            region.update_y(0, y1 - y0, input);
            region.apply(0, y1, x0 + 1, input.height, input, output);
            // bottom-middle
            for (uint32_t x = x0 + 1; x < x1; x++) {
                region.update_x(x - x0, y1 - y0, input);
                region.apply(x, y1, x + 1, input.height, input, output);
            }
        }
    };
}

#endif
