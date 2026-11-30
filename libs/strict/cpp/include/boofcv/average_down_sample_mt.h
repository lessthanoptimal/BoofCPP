#ifndef BOOFCPP_AVERAGE_DOWN_SAMPLE_MT_H
#define BOOFCPP_AVERAGE_DOWN_SAMPLE_MT_H

#include <algorithm>
#include "boofcv/average_down_sample.h"
#include "boofcv/concurrency.h"

namespace boofcv {

    /// AverageDownSampleOps with the output rows split into blocks, which threads take until none are left:
    ///
    ///     for each block of output rows, concurrently:  AverageDownSampleOps' code on the block's rows
    ///
    /// Each output pixel is computed the same way, so the results are identical to AverageDownSampleOps for any number
    /// of threads
    class AverageDownSampleOps_MT {
    public:
        template<class E>
        using middle_type = AverageDownSampleOps::middle_type<E>;

        /// AverageDownSampleOps::down() of square regions. A block of output rows is down sampled from the input rows
        /// its regions cover
        template<class E>
        static void down( const Gray<E>& input, uint32_t width, Gray<E>& output ) {
            if (width == 0)
                throw std::invalid_argument("width must be more than zero");
            output.reshape(AverageDownSampleOps::down_sample_size(input.width, width),
                           AverageDownSampleOps::down_sample_size(input.height, width));
            BoofConcurrency::loop_blocks(0, output.height)
                    .element_cost(std::max<uint64_t>(1, (uint64_t)width*input.width))
                    .single([&] { AverageDownSampleOps::down(input, width, output); })
                    .run([&]( uint32_t y0, uint32_t y1 ) {
                        Gray<E> in = input.makeSubimage(0, y0*width, input.width,
                                                        std::min(input.height, y1*width));
                        Gray<E> out = output.makeSubimage(0, y0, output.width, y1);
                        AverageDownSampleOps::down(in, width, out);
                    });
        }

        /// AverageDownSampleOps::down() of regions with the size of the output
        template<class E>
        static void down( const Gray<E>& input, bool centered, Gray<E>& output, Gray<middle_type<E>>& middle ) {
            middle.reshape(output.width, input.height);
            horizontal(input, centered, middle);
            vertical(middle, centered, output);
        }

        /// AverageDownSampleOps::horizontal()
        template<class E>
        static void horizontal( const Gray<E>& input, bool centered, Gray<middle_type<E>>& output ) {
            // An image without rows has no blocks, but is checked all the same
            if (output.height == 0)
                return AverageDownSampleOps::horizontal(input, centered, output);
            BoofConcurrency::loop_blocks(0, output.height)
                    .element_cost(std::max<uint64_t>(1, input.width))
                    .single([&] { AverageDownSampleOps::horizontal(input, centered, output); })
                    .run([&]( uint32_t y0, uint32_t y1 ) {
                        AverageDownSampleOps::horizontal_rows(input, centered, output, y0, y1);
                    });
        }

        /// AverageDownSampleOps::vertical()
        template<class F, class E>
        static void vertical( const Gray<F>& input, bool centered, Gray<E>& output ) {
            if (output.height == 0)
                return AverageDownSampleOps::vertical(input, centered, output);
            const uint64_t rows_per_output = std::max<uint64_t>(1, input.height/output.height + 1);
            BoofConcurrency::loop_blocks(0, output.height)
                    .element_cost(std::max<uint64_t>(1, rows_per_output*output.width))
                    .single([&] { AverageDownSampleOps::vertical(input, centered, output); })
                    .run([&]( uint32_t y0, uint32_t y1 ) {
                        AverageDownSampleOps::vertical_rows(input, centered, output, y0, y1);
                    });
        }
    };
}

#endif
