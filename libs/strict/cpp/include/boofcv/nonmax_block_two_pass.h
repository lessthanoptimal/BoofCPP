#ifndef BOOFCPP_NONMAX_BLOCK_TWO_PASS_H
#define BOOFCPP_NONMAX_BLOCK_TWO_PASS_H

#include <algorithm>
#include <limits>
#include <vector>
#include "boofcv/nonmax_suppression.h"

namespace boofcv {

    /// NonMaxBlock's search in two passes. The idea is that it does the first pass where it finds the local extreme's
    /// value in each block without branches and saves the results in a local 2D workspace. This is more SIMD friendly.
    /// The second pass is where all the branches are, and it uses information from the first pass to cull the search.
    /// It's faster than NonMaxBlock only for larger radii.
    ///
    ///     for each block:  find the largest and/or smallest value
    ///     for each block whose extreme passes the threshold, a row of blocks at a time:
    ///         peaks = its pixels equal to the extreme. Strict: none if there's more than one
    ///         for each peak, for each block its window reaches other than its own:
    ///             skipped if the block's extreme can't beat the peak, otherwise its pixels inside the window are checked
    ///         op_add(storage, x, y) of each peak nothing beats
    ///
    /// A window that reaches into the border is checked pixel by pixel
    template<class Storage>
    class NonMaxBlockTwoPass : public NonMaxBlock<Storage> {
    public:
        using NonMaxBlock<Storage>::NonMaxBlock;

        void process( const Gray<F32>& intensity, Storage* local_min, Storage* local_max ) override {
            this->start(local_min, local_max);
            search_and_add(intensity, local_min, local_max);
        }

    protected:
        /// Buffers of one thread
        struct Pass {
            /// Extreme of each column over a row of blocks
            std::vector<float> column_min, column_max;
            /// Pixels equal to a block's extreme, as x, y pairs
            std::vector<uint32_t> found;
        };

        /// Both passes over every row of blocks, adding the points found to the storage
        void search_and_add( const Gray<F32>& intensity, Storage* local_min, Storage* local_max ) {
            const uint32_t rows = resize_blocks(intensity);
            resize(intensity, pass);
            find_extremes(intensity, 0, rows, pass);
            for (uint32_t row = 0; row < rows; row++) {
                search_row(intensity, row, pass, [&]( int32_t x, int32_t y ) { this->op_add(*local_min, x, y); },
                           [&]( int32_t x, int32_t y ) { this->op_add(*local_max, x, y); });
            }
        }

        /// Resizes the extremes of the blocks for an image. Returns the number of rows of blocks
        uint32_t resize_blocks( const Gray<F32>& img ) {
            const uint32_t rows = this->block_rows(img);
            const uint32_t step = this->radius + 1;
            cols = rows == 0 ? 0 : (img.width - 2*this->border + step - 1)/step;
            block_min.resize((size_t)cols*rows);
            block_max.resize((size_t)cols*rows);
            return rows;
        }

        /// Resizes a thread's buffers for an image
        void resize( const Gray<F32>& img, Pass& work ) const {
            const size_t step = this->radius + 1;
            work.column_min.resize(img.width);
            work.column_max.resize(img.width);
            work.found.resize(2*step*step);
        }

        /// The first pass: extremes of the blocks in rows [r0, r1) of blocks
        void find_extremes( const Gray<F32>& img, uint32_t r0, uint32_t r1, Pass& work ) {
            this->with_extremes([&]( auto minimums, auto maximums ) {
                extremes<decltype(minimums)::value, decltype(maximums)::value>(img, r0, r1, work);
            });
        }

        /// The second pass over row 'row' of blocks, calling add_min(x, y) and add_max(x, y) on the points found
        template<class AddMin, class AddMax>
        void search_row( const Gray<F32>& img, uint32_t row, Pass& work, AddMin add_min, AddMax add_max ) const {
            for (uint32_t bx = 0; bx < cols; bx++) {
                if (this->detect_maximums)
                    block_peaks<true>(img, bx, row, work, add_max);
                if (this->detect_minimums)
                    block_peaks<false>(img, bx, row, work, add_min);
            }
        }

    private:
        static constexpr float FLOAT_MAX = std::numeric_limits<float>::max();

        /// Extremes of the blocks in rows [r0, r1) of blocks. Each column's extreme over a row of blocks, then each
        /// block's from its columns, so that the image is read without branches
        template<bool MIN, bool MAX>
        void extremes( const Gray<F32>& img, uint32_t r0, uint32_t r1, Pass& work ) {
            const uint32_t step = this->radius + 1, border = this->border;
            const uint32_t end_x = img.width - border, end_y = img.height - border;
            const float inf = std::numeric_limits<float>::infinity();
            float* column_min = work.column_min.data();
            float* column_max = work.column_max.data();
            for (uint32_t by = r0; by < r1; by++) {
                const uint32_t y0 = border + by*step, y1 = std::min(y0 + step, end_y);
                for (uint32_t x = border; x < end_x; x++) {
                    if (MIN) column_min[x] = inf;
                    if (MAX) column_max[x] = -inf;
                }
                for (uint32_t y = y0; y < y1; y++) {
                    const F32* row = img.data + img.offset + y*img.stride;
                    for (uint32_t x = border; x < end_x; x++) {
                        const float v = row[x];
                        if (MIN) column_min[x] = v < column_min[x] ? v : column_min[x];
                        if (MAX) column_max[x] = v > column_max[x] ? v : column_max[x];
                    }
                }
                for (uint32_t bx = 0; bx < cols; bx++) {
                    const uint32_t x0 = border + bx*step, x1 = std::min(x0 + step, end_x);
                    float smallest = inf, largest = -inf;
                    for (uint32_t x = x0; x < x1; x++) {
                        if (MIN) smallest = column_min[x] < smallest ? column_min[x] : smallest;
                        if (MAX) largest = column_max[x] > largest ? column_max[x] : largest;
                    }
                    block_min[(size_t)by*cols + bx] = smallest;
                    block_max[(size_t)by*cols + bx] = largest;
                }
            }
        }

        /// Calls add(x, y) on the peaks of block (bx, by) that nothing beats. MAX is true for maximums
        template<bool MAX, class Add>
        void block_peaks( const Gray<F32>& img, uint32_t bx, uint32_t by, Pass& work, Add& add ) const {
            const float value = (MAX ? block_max : block_min)[(size_t)by*cols + bx];
            const bool passes = MAX ? value >= this->threshold_max && value != FLOAT_MAX
                                    : value <= this->threshold_min && value != -FLOAT_MAX;
            if (!passes)
                return;
            const uint32_t step = this->radius + 1, border = this->border;
            const uint32_t x0 = border + bx*step, x1 = std::min(x0 + step, img.width - border);
            const uint32_t y0 = border + by*step, y1 = std::min(y0 + step, img.height - border);
            uint32_t* found = work.found.data();
            size_t num_found = 0;
            for (uint32_t y = y0; y < y1; y++) {
                const F32* row = img.data + img.offset + y*img.stride;
                for (uint32_t x = x0; x < x1; x++) {
                    if (row[x] == value) {
                        found[num_found++] = x;
                        found[num_found++] = y;
                    }
                }
            }
            // A second pixel equal to the extreme beats the first, the only one the strict rule considers
            if (this->strict && num_found > 2)
                return;
            for (size_t i = 0; i < num_found; i += 2) {
                if (is_block_peak<MAX>(img, found[i], found[i + 1], value, bx, by))
                    add((int32_t)found[i], (int32_t)found[i + 1]);
            }
        }

        /// True if no pixel within 'radius' of (cx, cy) outside its block (bx, by) beats 'value', its pixel's value.
        /// Pixels of its own block can't: none is beyond the block's extreme, and the strict rule's ties were rejected
        template<bool MAX>
        bool is_block_peak( const Gray<F32>& img, uint32_t cx, uint32_t cy, float value, uint32_t bx,
                            uint32_t by ) const {
            const uint32_t radius = this->radius, border = this->border, step = radius + 1;
            const bool strict = this->strict;
            auto beats = [value, strict]( float v ) {
                if (strict)
                    return MAX ? v >= value : v <= value;
                return MAX ? v > value : v < value;
            };
            const uint32_t wx0 = cx >= radius ? cx - radius : 0, wy0 = cy >= radius ? cy - radius : 0;
            const uint32_t wx1 = std::min(cx + radius, img.width - 1), wy1 = std::min(cy + radius, img.height - 1);
            if (wx0 < border || wy0 < border || wx1 >= img.width - border || wy1 >= img.height - border)
                return this->is_peak(img, cx, cy, beats);
            const std::vector<float>& extreme = MAX ? block_max : block_min;
            for (uint32_t nby = (wy0 - border)/step; nby <= (wy1 - border)/step; nby++) {
                for (uint32_t nbx = (wx0 - border)/step; nbx <= (wx1 - border)/step; nbx++) {
                    if ((nbx == bx && nby == by) || !beats(extreme[(size_t)nby*cols + nbx]))
                        continue;
                    const uint32_t x0 = std::max(wx0, border + nbx*step), x1 = std::min(wx1, border + nbx*step + radius);
                    const uint32_t y0 = std::max(wy0, border + nby*step), y1 = std::min(wy1, border + nby*step + radius);
                    for (uint32_t y = y0; y <= y1; y++) {
                        const F32* row = img.data + img.offset + y*img.stride;
                        for (uint32_t x = x0; x <= x1; x++) {
                            if (beats(row[x]))
                                return false;
                        }
                    }
                }
            }
            return true;
        }

        /// Number of columns of blocks, and the extremes of each block, a row of blocks at a time
        uint32_t cols = 0;
        std::vector<float> block_min, block_max;
        Pass pass;
    };
}

#endif
