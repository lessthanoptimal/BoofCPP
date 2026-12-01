#ifndef BOOFCPP_NONMAX_SUPPRESSION_H
#define BOOFCPP_NONMAX_SUPPRESSION_H

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <functional>
#include <limits>
#include <type_traits>
#include <stdexcept>
#include <vector>
#include "boofcv/base_types.h"
#include "boofcv/image_types.h"

namespace boofcv {

    /// BoofCV's NonMaxBlock with its block searches. Finds the local maximums and/or minimums of an intensity image:
    ///
    ///     for each block of (radius + 1) x (radius + 1) pixels inside the border, a row of blocks at a time:
    ///         peak = the block's largest pixel above threshold_max (smallest below threshold_min for minimums)
    ///         if no other pixel within 'radius' of the peak beats it:  op_add(storage, x, y)
    ///
    /// Strict: a peak is a pixel greater than threshold_max, or equal to it, and the first of its block's pixels with
    /// that value. Any pixel within 'radius' that's at least as large rejects it.
    /// Relaxed: every pixel of the block equal to the block's largest value, which is at least threshold_max, is a
    /// peak. Only a larger pixel within 'radius' rejects it.
    /// Pixels equal to the largest float can't be maximums and pixels equal to its negative can't be minimums.
    ///
    /// Found points are passed to op_add(storage, x, y) in the order they're found, after op_reset(storage). 'Storage'
    /// is any type the caller wants to fill, e.g. a std::vector
    template<class Storage>
    class NonMaxBlock {
    public:
        /// Adds a found point to the storage
        std::function<void(Storage&, int32_t, int32_t)> op_add;
        /// Removes every point from the storage
        std::function<void(Storage&)> op_reset;

        /// Strict or relaxed rule, see the class documentation
        bool strict = true;
        bool detect_minimums = false;
        bool detect_maximums = true;
        /// Distance from a peak that its neighbors are compared within
        uint32_t radius = 1;
        /// Minimums must be at most this and maximums at least this
        float threshold_min = 0;
        float threshold_max = 0;
        /// Pixels this close to the image's edge aren't searched. The neighbors of a peak can be
        uint32_t border = 0;

        NonMaxBlock( std::function<void(Storage&, int32_t, int32_t)> op_add, std::function<void(Storage&)> op_reset ) :
                op_add(std::move(op_add)), op_reset(std::move(op_reset)) {}

        virtual ~NonMaxBlock() = default;

        /// Finds the local minimums and/or maximums of 'intensity'. The storage of a type that isn't detected can be
        /// null. Throws std::invalid_argument if a detected type's storage is null
        virtual void process( const Gray<F32>& intensity, Storage* local_min, Storage* local_max ) {
            start(local_min, local_max);
            search_and_add(intensity, local_min, local_max);
        }

    protected:
        /// Peaks of the block being searched by the relaxed rule, as x, y pairs. One for each thread
        struct Workspace {
            std::vector<uint32_t> found_min, found_max;
        };
        /// Checks and resets the storage before a search
        void start( Storage* local_min, Storage* local_max ) {
            if ((detect_minimums && local_min == nullptr) || (detect_maximums && local_max == nullptr))
                throw std::invalid_argument("Storage of a detected type is null");
            if (local_min != nullptr)
                op_reset(*local_min);
            if (local_max != nullptr)
                op_reset(*local_max);
        }

        /// Searches every row of blocks, adding the points found to the storage
        void search_and_add( const Gray<F32>& intensity, Storage* local_min, Storage* local_max ) {
            for (uint32_t row = 0; row < block_rows(intensity); row++) {
                search_row(intensity, row, workspace, [&]( int32_t x, int32_t y ) { op_add(*local_min, x, y); },
                           [&]( int32_t x, int32_t y ) { op_add(*local_max, x, y); });
            }
        }

        /// Number of rows of blocks inside the border
        uint32_t block_rows( const Gray<F32>& intensity ) const {
            if (intensity.height <= 2*border || intensity.width <= 2*border)
                return 0;
            const uint32_t step = radius + 1;
            return (intensity.height - 2*border + step - 1)/step;
        }

        /// Searches each block of row 'row' of blocks, calling add_min(x, y) and add_max(x, y) on the points found
        template<class AddMin, class AddMax>
        void search_row( const Gray<F32>& img, uint32_t row, Workspace& work, AddMin add_min, AddMax add_max ) const {
            const uint32_t step = radius + 1;
            const uint32_t end_x = img.width - border, end_y = img.height - border;
            const uint32_t y0 = border + row*step;
            const uint32_t y1 = std::min(y0 + step, end_y);
            with_extremes([&]( auto minimums, auto maximums ) {
                constexpr bool MIN = decltype(minimums)::value, MAX = decltype(maximums)::value;
                // Only pixels that pass the threshold can be a strict search's peaks
                const float max_start = std::nextafter(threshold_max, -std::numeric_limits<float>::infinity());
                const float min_start = std::nextafter(threshold_min, std::numeric_limits<float>::infinity());
                for (uint32_t x0 = border; x0 < end_x; x0 += step) {
                    const uint32_t x1 = std::min(x0 + step, end_x);
                    if (strict)
                        search_strict<MIN, MAX>(img, x0, y0, x1, y1, min_start, max_start, add_min, add_max);
                    else
                        search_relaxed<MIN, MAX>(img, x0, y0, x1, y1, work, add_min, add_max);
                }
            });
        }

        /// Calls f(minimums, maximums) with std::true_type or std::false_type for each type detected, so that searches
        /// know it at compile time. Doesn't call it if neither is
        template<class F>
        void with_extremes( F f ) const {
            if (detect_minimums && detect_maximums)
                f(std::true_type{}, std::true_type{});
            else if (detect_minimums)
                f(std::true_type{}, std::false_type{});
            else if (detect_maximums)
                f(std::false_type{}, std::true_type{});
        }

    private:
        static constexpr float FLOAT_MAX = std::numeric_limits<float>::max();

        /// BoofCV's NonMaxBlockSearchStrict, for the block [x0, x1) x [y0, y1)
        template<bool MIN, bool MAX, class AddMin, class AddMax>
        void search_strict( const Gray<F32>& img, uint32_t x0, uint32_t y0, uint32_t x1, uint32_t y1, float min_start,
                            float max_start, AddMin& add_min, AddMax& add_max ) const {
            uint32_t max_x = 0, max_y = 0, min_x = 0, min_y = 0;
            float max_value = max_start, min_value = min_start;
            for (uint32_t y = y0; y < y1; y++) {
                const F32* row = img.data + img.offset + y*img.stride;
                for (uint32_t x = x0; x < x1; x++) {
                    const float v = row[x];
                    if (MAX && v > max_value) {
                        max_value = v;
                        max_x = x;
                        max_y = y;
                    }
                    if (MIN && v < min_value) {
                        min_value = v;
                        min_x = x;
                        min_y = y;
                    }
                }
            }
            if (MAX && max_value >= threshold_max && max_value != FLOAT_MAX &&
                is_peak(img, max_x, max_y, [max_value]( float v ) { return v >= max_value; }))
                add_max((int32_t)max_x, (int32_t)max_y);
            if (MIN && min_value <= threshold_min && min_value != -FLOAT_MAX &&
                is_peak(img, min_x, min_y, [min_value]( float v ) { return v <= min_value; }))
                add_min((int32_t)min_x, (int32_t)min_y);
        }

        /// BoofCV's NonMaxBlockSearchRelaxed, for the block [x0, x1) x [y0, y1)
        template<bool MIN, bool MAX, class AddMin, class AddMax>
        void search_relaxed( const Gray<F32>& img, uint32_t x0, uint32_t y0, uint32_t x1, uint32_t y1, Workspace& work,
                             AddMin& add_min, AddMax& add_max ) const {
            // Every pixel equal to the block's extreme, as x, y pairs. A block has at most (radius + 1)^2 pixels
            const size_t capacity = 2*(size_t)(radius + 1)*(radius + 1);
            if (work.found_min.size() < capacity) {
                work.found_min.resize(capacity);
                work.found_max.resize(capacity);
            }
            uint32_t* min_found = work.found_min.data();
            uint32_t* max_found = work.found_max.data();
            size_t num_min = 0, num_max = 0;
            float max_value = threshold_max, min_value = threshold_min;
            for (uint32_t y = y0; y < y1; y++) {
                const F32* row = img.data + img.offset + y*img.stride;
                for (uint32_t x = x0; x < x1; x++) {
                    const float v = row[x];
                    if (MIN) {
                        if (v < min_value) {
                            min_value = v;
                            num_min = 0;
                        }
                        if (v == min_value) {
                            min_found[num_min++] = x;
                            min_found[num_min++] = y;
                        }
                    }
                    if (MAX) {
                        if (v > max_value) {
                            max_value = v;
                            num_max = 0;
                        }
                        if (v == max_value) {
                            max_found[num_max++] = x;
                            max_found[num_max++] = y;
                        }
                    }
                }
            }
            if (MIN && min_value != -FLOAT_MAX) {
                for (size_t i = 0; i < num_min; i += 2) {
                    if (is_peak(img, min_found[i], min_found[i + 1], [min_value]( float v ) { return v < min_value; }))
                        add_min((int32_t)min_found[i], (int32_t)min_found[i + 1]);
                }
            }
            if (MAX && max_value != FLOAT_MAX) {
                for (size_t i = 0; i < num_max; i += 2) {
                    if (is_peak(img, max_found[i], max_found[i + 1], [max_value]( float v ) { return v > max_value; }))
                        add_max((int32_t)max_found[i], (int32_t)max_found[i + 1]);
                }
            }
        }

    protected:
        /// True if no other pixel within 'radius' of (cx, cy) inside the image 'beats' it
        template<class Beats>
        bool is_peak( const Gray<F32>& img, uint32_t cx, uint32_t cy, Beats beats ) const {
            const uint32_t x0 = cx >= radius ? cx - radius : 0, y0 = cy >= radius ? cy - radius : 0;
            const uint32_t x1 = std::min(cx + radius, img.width - 1), y1 = std::min(cy + radius, img.height - 1);
            for (uint32_t y = y0; y <= y1; y++) {
                const F32* row = img.data + img.offset + y*img.stride;
                for (uint32_t x = x0; x <= x1; x++) {
                    if ((x != cx || y != cy) && beats(row[x]))
                        return false;
                }
            }
            return true;
        }

    private:
        Workspace workspace;
    };
}

#endif
