#ifndef BOOFCPP_GRADIENT_H
#define BOOFCPP_GRADIENT_H

#include <cstdint>
#include <stdexcept>
#include <type_traits>
#include <vector>

#include "boofcv/image_types.h"
#include "boofcv/image_border.h"

namespace boofcv {

    /// Image gradient from a 3x3 kernel along x and its transpose along y, both computed in one pass. 'Kernel' gives
    /// the arithmetic of the inner image and the weights of the border, see KernelAB and PrewittKernel.
    /// Integer images give S16 derivatives, F32 images F32 derivatives.
    ///
    ///     for each row:
    ///         first and last rows:  the three rows around it are copied with one pixel on each side, read through
    ///                               the border, and every pixel is a border pixel
    ///         other rows:  border pixel, Kernel::inner_row(), border pixel
    ///
    /// A border pixel adds the kernel's non-zero terms in row-major order to a sum starting at 0. Skipping the zero
    /// terms leaves float sums unchanged, since a sum starting at +0 is never -0
    template<class Kernel>
    class Gradient3x3 {
    public:
        /// Computes both derivatives
        ///
        /// @param border How pixels outside the image are read. If null the image border isn't modified.
        template<class E, class R>
        static void process( const Gray<E>& input, Gray<R>& derivX, Gray<R>& derivY, ImageBorder<E>* border ) {
            reshape(input, derivX, derivY, border);
            std::vector<E> work;
            rows(input, derivX, derivY, border, 0, input.height, work);
        }

        /// Reshapes the derivatives and gives the border the image
        template<class E, class R>
        static void reshape( const Gray<E>& input, Gray<R>& derivX, Gray<R>& derivY, ImageBorder<E>* border ) {
            derivX.reshape(input.width, input.height);
            derivY.reshape(input.width, input.height);
            if (border != nullptr)
                border->setImage(input);
        }

        /// Rows y0 <= y < y1 of the derivatives. The border must have the image. 'work' holds the copied rows of
        /// the first and last rows and is resized as needed
        template<class E, class R>
        static void rows( const Gray<E>& input, Gray<R>& derivX, Gray<R>& derivY, const ImageBorder<E>* border,
                          uint32_t y0, uint32_t y1, std::vector<E>& work ) {
            const int32_t width = input.width, height = input.height;
            for (int32_t y = y0; y < (int32_t)y1; y++) {
                R* outX = &derivX.data[derivX.offset + y*derivX.stride];
                R* outY = &derivY.data[derivY.offset + y*derivY.stride];
                if (y == 0 || y == height - 1) {
                    if (border != nullptr)
                        border_row(*border, y, outX, outY, work);
                    continue;
                }
                const E* row = &input.data[input.offset + y*input.stride];
                if (border != nullptr)
                    border_pixel(*border, 0, y, outX[0], outY[0]);
                Kernel::inner_row(row - input.stride, row, row + input.stride, outX, outY, 1, width - 1);
                if (border != nullptr && width > 1)
                    border_pixel(*border, width - 1, y, outX[width - 1], outY[width - 1]);
            }
        }

    private:
        /// Every pixel of row y, from copies of the rows around it
        template<class E, class R>
        static void border_row( const ImageBorder<E>& border, int32_t y, R* outX, R* outY, std::vector<E>& work ) {
            const int32_t width = border.image->width;
            work.resize(3*(width + 2));
            const E* rows[3];
            for (int32_t i = 0; i < 3; i++) {
                E* copy = &work[i*(width + 2)];
                grow_row(border, y + i - 1, -1, width + 1, copy);
                rows[i] = copy + 1;
            }
            for (int32_t x = 0; x < width; x++)
                border_sums(rows[0], rows[1], rows[2], x, outX[x], outY[x]);
        }

        /// Pixel (x, y) of a row inside the image, from the 8 pixels around it
        template<class E, class R>
        static void border_pixel( const ImageBorder<E>& border, int32_t x, int32_t y, R& outX, R& outY ) {
            E a[3], b[3], c[3];
            for (int32_t i = 0; i < 3; i++) {
                a[i] = border.get(x + i - 1, y - 1);
                c[i] = border.get(x + i - 1, y + 1);
            }
            b[0] = border.get(x - 1, y);
            b[2] = border.get(x + 1, y);
            border_sums(a + 1, b + 1, c + 1, 0, outX, outY);
        }

        /// Border pixel at column x of rows a, b, c. The x kernel is [-s 0 s; -m 0 m; -s 0 s], the y kernel its
        /// transpose
        template<class E, class R>
        static void border_sums( const E* a, const E* b, const E* c, int32_t x, R& outX, R& outY ) {
            typedef typename TypeInfo<E>::signed_type K;
            const K s = Kernel::template side<K>();
            const K m = Kernel::template middle<K>();
            K sumX = 0;
            sumX += a[x - 1]*-s;
            sumX += a[x + 1]*s;
            sumX += b[x - 1]*-m;
            sumX += b[x + 1]*m;
            sumX += c[x - 1]*-s;
            sumX += c[x + 1]*s;
            K sumY = 0;
            sumY += a[x - 1]*-s;
            sumY += a[x]*-m;
            sumY += a[x + 1]*-s;
            sumY += c[x - 1]*s;
            sumY += c[x]*m;
            sumY += c[x + 1]*s;
            outX = (R)sumX;
            outY = (R)sumY;
        }
    };

    /// Kernels [-A 0 A; -B 0 B; -A 0 A] along x and their transpose along y. 'Weights' has side() = A and
    /// middle() = B. The inner image of a row, with a, b and c the rows above, at and below it:
    ///
    ///     v = (a33 - a11)*A,  w = (a31 - a13)*A
    ///     x = (a23 - a21)*B + v - w,  y = (a32 - a12)*B + v + w
    template<class Weights>
    struct KernelAB {
        /// Pixels x0 <= x < x1 of a row
        template<class E, class R>
        static void inner_row( const E* a, const E* b, const E* c, R* outX, R* outY, int32_t x0, int32_t x1 ) {
            typedef typename TypeInfo<E>::signed_type K;
            const K A = Weights::template side<K>();
            const K B = Weights::template middle<K>();
            for (int32_t x = x0; x < x1; x++) {
                const K v = ((K)c[x + 1] - (K)a[x - 1])*A;
                const K w = ((K)c[x - 1] - (K)a[x + 1])*A;
                outY[x] = (R)(((K)c[x] - (K)a[x])*B + v + w);
                outX[x] = (R)(((K)b[x + 1] - (K)b[x - 1])*B + v - w);
            }
        }
    };

    /// Sobel kernels: A = 1 and B = 2, divided by 8 for floats
    struct SobelKernel : KernelAB<SobelKernel> {
        template<class K> static K side() { return std::is_floating_point<K>::value ? (K)0.125f : (K)1; }
        template<class K> static K middle() { return std::is_floating_point<K>::value ? (K)0.25f : (K)2; }
    };

    /// Scharr kernels: A = 3 and B = 10, divided by 32 for floats
    struct ScharrKernel : KernelAB<ScharrKernel> {
        template<class K> static K side() { return std::is_floating_point<K>::value ? (K)0.09375f : (K)3; }
        template<class K> static K middle() { return std::is_floating_point<K>::value ? (K)0.3125f : (K)10; }
    };

    /// Prewitt kernels: [-1 0 1; -1 0 1; -1 0 1] along x and its transpose along y. Floats are multiplied by 1/6
    struct PrewittKernel {
        template<class K> static K side() { return std::is_floating_point<K>::value ? (K)(1.0f/6.0f) : (K)1; }
        template<class K> static K middle() { return side<K>(); }

        /// Pixels x0 <= x < x1 of a row, with a, b and c the rows above, at and below it:
        ///
        ///     w = a33 - a11,  v = a31 - a13
        ///     x = (a23 + w - v - a21)*d,  y = (a32 + w + v - a12)*d
        ///
        /// with d = 1/6 for floats and no d for integers
        template<class E, class R>
        static void inner_row( const E* a, const E* b, const E* c, R* outX, R* outY, int32_t x0, int32_t x1 ) {
            for (int32_t x = x0; x < x1; x++) {
                if constexpr (std::is_floating_point<E>::value) {
                    const float d = 1.0f/6.0f;
                    const E w = c[x + 1] - a[x - 1];
                    const E v = c[x - 1] - a[x + 1];
                    outY[x] = (c[x] + w + v - a[x])*d;
                    outX[x] = (b[x + 1] + w - v - b[x - 1])*d;
                } else {
                    const int32_t w = (int32_t)c[x + 1] - (int32_t)a[x - 1];
                    const int32_t v = (int32_t)c[x - 1] - (int32_t)a[x + 1];
                    outY[x] = (R)((int32_t)c[x] + w + v - (int32_t)a[x]);
                    outX[x] = (R)((int32_t)b[x + 1] + w - v - (int32_t)b[x - 1]);
                }
            }
        }
    };

    /// Sobel gradient, see Gradient3x3 and SobelKernel
    typedef Gradient3x3<SobelKernel> GradientSobel;

    /// Scharr gradient, see Gradient3x3 and ScharrKernel
    typedef Gradient3x3<ScharrKernel> GradientScharr;

    /// Prewitt gradient, see Gradient3x3 and PrewittKernel
    typedef Gradient3x3<PrewittKernel> GradientPrewitt;
    /// Image gradient from a 1D kernel, along x for derivX and along y for derivY. The kernel has Kernel::WIDTH
    /// elements and its center at Kernel::OFFSET, so Q = WIDTH - OFFSET - 1 elements follow it. Integer images give
    /// integer derivatives, F32 images F32 derivatives.
    ///
    ///     inner rows OFFSET <= y < height-Q:  Kernel::inner() on columns OFFSET <= x < width-Q
    ///     with a border:
    ///         derivX on rows 0, 1, height-2, height-1:  Kernel::strip() on columns OFFSET <= x < width-Q
    ///         derivX on the other columns:  sum through the border
    ///         derivY on columns 0, 1, width-2, width-1 of inner rows:  Kernel::strip()
    ///         derivY on the other rows:  sum through the border, from copies of the rows it reads
    ///
    /// Without a border the pixels outside the inner rows and columns aren't modified. A sum through the border adds
    /// every kernel term in order to a sum starting at 0. Kernel::strip() can sum in another order, which can change
    /// the sign of a zero
    template<class Kernel>
    class Gradient1D {
    public:
        static constexpr int32_t OFFSET = Kernel::OFFSET;
        static constexpr int32_t Q = Kernel::WIDTH - Kernel::OFFSET - 1;

        /// Computes both derivatives
        ///
        /// @param border How pixels outside the image are read. If null the image border isn't modified. With a
        ///               border, images less than 2 pixels wide or tall throw std::invalid_argument
        template<class E, class R>
        static void process( const Gray<E>& input, Gray<R>& derivX, Gray<R>& derivY, ImageBorder<E>* border ) {
            prepare(input, derivX, derivY, border);
            std::vector<E> work;
            rows(input, derivX, derivY, border, 0, input.height, work);
        }

        /// Checks the size, reshapes the derivatives and gives the border the image
        template<class E, class R>
        static void prepare( const Gray<E>& input, Gray<R>& derivX, Gray<R>& derivY, ImageBorder<E>* border ) {
            if (border != nullptr && (input.width < 2 || input.height < 2))
                throw std::invalid_argument("With a border the image must be at least 2x2");
            derivX.reshape(input.width, input.height);
            derivY.reshape(input.width, input.height);
            if (border != nullptr)
                border->setImage(input);
        }

        /// Rows y0 <= y < y1 of the derivatives, after prepare(). 'work' holds the copied rows of derivY's border
        /// rows and is resized as needed
        template<class E, class R>
        static void rows( const Gray<E>& input, Gray<R>& derivX, Gray<R>& derivY, const ImageBorder<E>* border,
                          uint32_t y0, uint32_t y1, std::vector<E>& work ) {
            const int32_t width = input.width, height = input.height, stride = input.stride;
            for (int32_t y = y0; y < (int32_t)y1; y++) {
                const E* row = &input.data[input.offset + y*stride];
                R* outX = &derivX.data[derivX.offset + y*derivX.stride];
                R* outY = &derivY.data[derivY.offset + y*derivY.stride];
                const bool inner_row = y >= OFFSET && y < height - Q;
                if (inner_row)
                    Kernel::inner(row, stride, outX, outY, OFFSET, width - Q);
                if (border == nullptr)
                    continue;

                if (y < 2 || y >= height - 2) {
                    for (int32_t x = OFFSET; x < width - Q; x++)
                        outX[x] = (R)Kernel::strip(row + x - OFFSET, 1);
                }
                for (int32_t x = 0; x < OFFSET; x++)
                    outX[x] = (R)border_sum_x(*border, x, y);
                for (int32_t x = width - Q; x < width; x++)
                    outX[x] = (R)border_sum_x(*border, x, y);

                if (inner_row) {
                    for (int32_t x : {0, 1, width - 2, width - 1})
                        outY[x] = (R)Kernel::strip(row + x - OFFSET*stride, stride);
                } else {
                    border_row_y(*border, y, outY, work);
                }
            }
        }

    private:
        template<class E>
        static typename TypeInfo<E>::signed_type border_sum_x( const ImageBorder<E>& border, int32_t x, int32_t y ) {
            typedef typename TypeInfo<E>::signed_type K;
            K total = 0;
            for (int32_t k = 0; k < Kernel::WIDTH; k++)
                total += border.get(x + k - OFFSET, y)*Kernel::template weight<K>(k);
            return total;
        }

        /// derivY of row y, from copies of the rows it reads
        template<class E, class R>
        static void border_row_y( const ImageBorder<E>& border, int32_t y, R* outY, std::vector<E>& work ) {
            typedef typename TypeInfo<E>::signed_type K;
            const int32_t width = border.image->width;
            work.resize(Kernel::WIDTH*width);
            for (int32_t k = 0; k < Kernel::WIDTH; k++)
                grow_row(border, y + k - OFFSET, 0, width, &work[k*width]);
            for (int32_t x = 0; x < width; x++) {
                K total = 0;
                for (int32_t k = 0; k < Kernel::WIDTH; k++)
                    total += work[k*width + x]*Kernel::template weight<K>(k);
                outY[x] = (R)total;
            }
        }
    };

    /// Kernel [-1 1] with its center on the first element. Strips sum from 0
    struct Two0Kernel {
        static constexpr int32_t OFFSET = 0, WIDTH = 2;

        template<class K> static K weight( int32_t k ) { return k == 0 ? (K)-1 : (K)1; }

        template<class E>
        static typename TypeInfo<E>::signed_type strip( const E* p, int32_t step ) {
            typename TypeInfo<E>::signed_type total = 0;
            total += p[0]*-1;
            total += p[step];
            return total;
        }

        /// Columns x0 <= x < x1 of a row:  x = a[x+1] - a[x],  y = a[x+stride] - a[x]
        template<class E, class R>
        static void inner( const E* row, int32_t stride, R* outX, R* outY, int32_t x0, int32_t x1 ) {
            typedef typename TypeInfo<E>::signed_type K;
            for (int32_t x = x0; x < x1; x++) {
                const K v = row[x];
                outX[x] = (R)(row[x + 1] - v);
                outY[x] = (R)(row[x + stride] - v);
            }
        }
    };

    /// Kernel [-1 1] with its center on the second element. Strips sum from 0
    struct Two1Kernel {
        static constexpr int32_t OFFSET = 1, WIDTH = 2;

        template<class K> static K weight( int32_t k ) { return Two0Kernel::weight<K>(k); }

        template<class E>
        static typename TypeInfo<E>::signed_type strip( const E* p, int32_t step ) {
            return Two0Kernel::strip(p, step);
        }

        /// Columns x0 <= x < x1 of a row:  x = a[x] - a[x-1],  y = a[x] - a[x-stride]
        template<class E, class R>
        static void inner( const E* row, int32_t stride, R* outX, R* outY, int32_t x0, int32_t x1 ) {
            typedef typename TypeInfo<E>::signed_type K;
            for (int32_t x = x0; x < x1; x++) {
                const K v = row[x];
                outX[x] = (R)(v - row[x - 1]);
                outY[x] = (R)(v - row[x - stride]);
            }
        }
    };

    /// Kernel [-1 0 1], halved for floats. Strips sum from the first term, the zero term included
    struct ThreeKernel {
        static constexpr int32_t OFFSET = 1, WIDTH = 3;

        template<class K> static K weight( int32_t k ) {
            const K w = std::is_floating_point<K>::value ? (K)0.5f : (K)1;
            return k == 0 ? -w : (k == 1 ? (K)0 : w);
        }

        template<class E>
        static typename TypeInfo<E>::signed_type strip( const E* p, int32_t step ) {
            typedef typename TypeInfo<E>::signed_type K;
            K total = p[0]*weight<K>(0);
            total += p[step]*weight<K>(1);
            total += p[2*step]*weight<K>(2);
            return total;
        }

        /// Columns x0 <= x < x1 of a row:  x = (a[x+1] - a[x-1])*h,  y = (a[x+stride] - a[x-stride])*h, with h = 1/2
        /// for floats and no h for integers
        template<class E, class R>
        static void inner( const E* row, int32_t stride, R* outX, R* outY, int32_t x0, int32_t x1 ) {
            typedef typename TypeInfo<E>::signed_type K;
            for (int32_t x = x0; x < x1; x++) {
                if constexpr (std::is_floating_point<E>::value) {
                    outX[x] = (row[x + 1] - row[x - 1])*0.5f;
                    outY[x] = (row[x + stride] - row[x - stride])*0.5f;
                } else {
                    outX[x] = (R)((K)row[x + 1] - (K)row[x - 1]);
                    outY[x] = (R)((K)row[x + stride] - (K)row[x - stride]);
                }
            }
        }
    };

    typedef Gradient1D<Two0Kernel> GradientTwo0;
    typedef Gradient1D<Two1Kernel> GradientTwo1;
    typedef Gradient1D<ThreeKernel> GradientThree;
}

#endif
