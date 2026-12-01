#ifndef BOOFCPP_GRADIENT_MT_H
#define BOOFCPP_GRADIENT_MT_H

#include "boofcv/gradient.h"
#include "boofcv/concurrency.h"

namespace boofcv {

    /// Gradient3x3 with the image split into blocks of rows, which threads take until none are left. Each block
    /// runs Gradient3x3::rows(), so the results are identical for any number of threads
    template<class Kernel>
    class Gradient3x3_MT {
    public:
        /// See Gradient3x3::process()
        template<class E, class R>
        static void process( const Gray<E>& input, Gray<R>& derivX, Gray<R>& derivY, ImageBorder<E>* border ) {
            typedef Gradient3x3<Kernel> Single;
            Single::reshape(input, derivX, derivY, border);
            // about 12 additions and multiplications per pixel for both derivatives
            BoofConcurrency::loop_blocks(0, input.height)
                    .element_cost((uint64_t)input.width*12)
                    .single([&] { Single::process(input, derivX, derivY, border); })
                    .run([&]( uint32_t y0, uint32_t y1 ) {
                        std::vector<E> work;
                        Single::rows(input, derivX, derivY, border, y0, y1, work);
                    });
        }
    };

    /// Gradient1D with the image split into blocks of rows, which threads take until none are left. Each block
    /// runs Gradient1D::rows(), so the results are identical for any number of threads
    template<class Kernel>
    class Gradient1D_MT {
    public:
        /// See Gradient1D::process()
        template<class E, class R>
        static void process( const Gray<E>& input, Gray<R>& derivX, Gray<R>& derivY, ImageBorder<E>* border ) {
            typedef Gradient1D<Kernel> Single;
            Single::prepare(input, derivX, derivY, border);
            // about 4 operations per pixel for both derivatives
            BoofConcurrency::loop_blocks(0, input.height)
                    .element_cost((uint64_t)input.width*4)
                    .single([&] { Single::process(input, derivX, derivY, border); })
                    .run([&]( uint32_t y0, uint32_t y1 ) {
                        std::vector<E> work;
                        Single::rows(input, derivX, derivY, border, y0, y1, work);
                    });
        }
    };

    typedef Gradient3x3_MT<SobelKernel> GradientSobel_MT;
    typedef Gradient3x3_MT<ScharrKernel> GradientScharr_MT;
    typedef Gradient3x3_MT<PrewittKernel> GradientPrewitt_MT;
    typedef Gradient1D_MT<Two0Kernel> GradientTwo0_MT;
    typedef Gradient1D_MT<Two1Kernel> GradientTwo1_MT;
    typedef Gradient1D_MT<ThreeKernel> GradientThree_MT;
}

#endif
