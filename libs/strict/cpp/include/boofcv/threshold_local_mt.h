#ifndef BOOFCPP_THRESHOLD_LOCAL_MT_H
#define BOOFCPP_THRESHOLD_LOCAL_MT_H

#include <algorithm>
#include <mutex>
#include "boofcv/concurrency.h"
#include "boofcv/image_blur_mt.h"
#include "boofcv/pixel_math_mt.h"
#include "boofcv/threshold_local.h"

namespace boofcv {

    /// LocalStatistics' functions with the rows split into blocks, which threads take until none are left. Every pixel
    /// is computed the same way, and min() and max() start each block from the image's first pixel as the single
    /// threaded scan does, so ThresholdNiblackFamily, ThresholdNick and ThresholdLocalOtsu give the same results for
    /// any number of threads
    struct LocalStatistics_MT {
        static void mean( const Gray<F32>& input, Gray<F32>& output, uint32_t radius, Gray<F32>& storage ) {
            BlurImageOps_MT::mean(input, output, radius, radius, storage);
        }

        static void pow2( const Gray<F32>& input, Gray<F32>& output ) {
            PixelMath_MT::pow2(input, output);
        }

        static F32 max( const Gray<F32>& input ) {
            return select(input, []( F32 v, F32 output ) { return v > output; });
        }

        static F32 min( const Gray<F32>& input ) {
            return select(input, []( F32 v, F32 output ) { return v < output; });
        }

        /// LocalStatistics::rows() with the rows split into blocks
        template<class Block>
        static void rows( uint32_t height, uint64_t cost, Block block ) {
            BoofConcurrency::loop_blocks(0, height)
                    .element_cost(std::max<uint64_t>(1, cost))
                    .single([&] { block(0, height); })
                    .run([&]( uint32_t y0, uint32_t y1 ) { block(y0, y1); });
        }

    private:
        /// ImageStatistics' scan for the pixel that replaces every other. Each block starts from the first pixel, so a
        /// NaN there is the result, and NaN anywhere else is skipped, as in the single threaded scan
        template<class Replace>
        static F32 select( const Gray<F32>& input, Replace replace ) {
            const F32 initial = input.data[input.offset];
            F32 output = initial;
            std::mutex mutex;
            rows(input.height, input.width, [&]( uint32_t y0, uint32_t y1 ) {
                F32 found = initial;
                for (uint32_t y = y0; y < y1; y++) {
                    const F32* row = input.data + input.offset + y*input.stride;
                    for (uint32_t x = 0; x < input.width; x++) {
                        if (replace(row[x], found))
                            found = row[x];
                    }
                }
                std::lock_guard<std::mutex> lock(mutex);
                if (replace(found, output))
                    output = found;
            });
            return output;
        }
    };
}

#endif
