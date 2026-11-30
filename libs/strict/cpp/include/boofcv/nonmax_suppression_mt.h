#ifndef BOOFCPP_NONMAX_SUPPRESSION_MT_H
#define BOOFCPP_NONMAX_SUPPRESSION_MT_H

#include <algorithm>
#include <vector>
#include "boofcv/concurrency.h"
#include "boofcv/nonmax_suppression.h"

namespace boofcv {

    /// NonMaxBlock with the rows of blocks split into blocks, which threads take until none are left:
    ///
    ///     for each block of rows of blocks, concurrently:  NonMaxBlock's search, keeping each row's points
    ///     op_add() of every row's points, in the order of the rows
    ///
    /// The points and their order are the same as NonMaxBlock's for any number of threads
    template<class Storage>
    class NonMaxBlock_MT : public NonMaxBlock<Storage> {
    public:
        using NonMaxBlock<Storage>::NonMaxBlock;

        void process( const Gray<F32>& intensity, Storage* local_min, Storage* local_max ) override {
            this->start(local_min, local_max);
            const uint32_t rows = this->block_rows(intensity);
            // x, y of the points each row of blocks found
            row_min.resize(rows);
            row_max.resize(rows);
            bool single = false;
            BoofConcurrency::loop_blocks(0, rows)
                    .element_cost(std::max<uint64_t>(1, 2*(uint64_t)intensity.width*(this->radius + 1)))
                    .single([&] {
                        single = true;
                        this->search_and_add(intensity, local_min, local_max);
                    })
                    .run([&]( uint32_t r0, uint32_t r1 ) {
                        typename NonMaxBlock<Storage>::Workspace work;
                        for (uint32_t r = r0; r < r1; r++) {
                            std::vector<int32_t>& mins = row_min[r];
                            std::vector<int32_t>& maxs = row_max[r];
                            mins.clear();
                            maxs.clear();
                            this->search_row(intensity, r, work,
                                             [&]( int32_t x, int32_t y ) { mins.push_back(x); mins.push_back(y); },
                                             [&]( int32_t x, int32_t y ) { maxs.push_back(x); maxs.push_back(y); });
                        }
                    });
            if (single)
                return;
            for (uint32_t r = 0; r < rows; r++) {
                for (size_t i = 0; i < row_min[r].size(); i += 2)
                    this->op_add(*local_min, row_min[r][i], row_min[r][i + 1]);
                for (size_t i = 0; i < row_max[r].size(); i += 2)
                    this->op_add(*local_max, row_max[r][i], row_max[r][i + 1]);
            }
        }

    private:
        std::vector<std::vector<int32_t>> row_min, row_max;
    };
}

#endif
