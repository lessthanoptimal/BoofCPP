#include "boofcv/concurrency.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <exception>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <utility>
#include <vector>

namespace boofcv {
namespace {
    /// The calling thread's ThreadLimit, 0 if it has none
    thread_local uint32_t thread_limit = 0;
    /// Number of concurrent blocks the calling thread is running, so a loop_blocks() inside one is single threaded
    thread_local uint32_t inside_block = 0;
    /// See BoofConcurrency::testing_out_of_order()
    thread_local uint64_t out_of_order_loops = 0;

    /// See BoofConcurrency::testing_loops()
    thread_local uint64_t testing_loops_run = 0;

    /// The blocks of one loop_blocks() call, in one or more parts. Each thread that works on it takes the next block
    /// of its own part, then of the other parts, until none are left
    struct Job {
        /// A range that threads take blocks from
        struct Part {
            alignas(64) std::atomic<uint64_t> next;   // start of the next block, on its own cache line
            uint64_t end;
        };

        const std::function<void(uint32_t, uint32_t)>* block;
        uint64_t size;                    // block size, or smallest block size with Guided
        uint64_t multiplier;              // Guided's multiplier(), 0 with Fixed
        uint32_t parts;
        alignas(64) std::atomic<uint32_t> drained;   // parts whose last block a thread has taken
        std::unique_ptr<Part[]> part;     // allocated by Pool for the most threads a job can have
        std::exception_ptr error;         // first exception a block threw. Guarded by Pool::mutex

        /// Splits [begin, end) into 'count' parts of nearly equal length
        void split( uint64_t begin, uint64_t end, uint32_t count ) {
            parts = count;
            drained = 0;
            for (uint32_t k = 0; k < count; k++) {
                part[k].next = begin + (end - begin)*k/count;
                part[k].end = begin + (end - begin)*(k + 1)/count;
            }
        }

        /// End of the block that starts at 'i0' in 'p'. [pool:guided-size]
        uint64_t block_end( const Part& p, uint64_t i0 ) const {
            if (multiplier == 0)
                return std::min(p.end, i0 + size);
            // The part's remaining range divided by multiplier, scaled by the fraction of parts not yet drained, so
            // once other threads are done with their parts the blocks of those left get smaller. Taking a block
            // writes no line that other threads share, except the last block of a part
            const uint64_t undrained = parts - drained.load(std::memory_order_relaxed);
            const uint64_t i1 = i0 + std::max(size, (p.end - i0)*undrained/(multiplier*parts));
            // The last block takes what's left, so no block is smaller than 'size'
            return i1 + size > p.end ? p.end : i1;
        }

        /// Runs blocks, starting with part 'home', until none are left. Returns the exception a block threw, which
        /// skips the remaining blocks
        std::exception_ptr run( uint32_t home ) {
            struct Inside {
                Inside() { inside_block++; }
                ~Inside() { inside_block--; }
            } inside;
            // [pool:steal]
            for (uint32_t k = 0; k < parts; k++) {
                Part& p = part[(home + k)%parts];
                uint64_t i0 = p.next.load();
                while (i0 < p.end) {
                    const uint64_t i1 = block_end(p, i0);
                    if (!p.next.compare_exchange_weak(i0, i1))
                        continue;   // another thread took it. i0 is now the next block's start
                    // [pool:guided-size]
                    if (multiplier != 0 && i1 == p.end)
                        drained.fetch_add(1, std::memory_order_relaxed);
                    try {
                        (*block)((uint32_t)i0, (uint32_t)i1);
                    } catch (...) {
                        for (uint32_t j = 0; j < parts; j++)
                            part[j].next = part[j].end;
                        return std::current_exception();
                    }
                    i0 = p.next.load();
                }
            }
            return nullptr;
        }
    };

    std::atomic<uint32_t>& spin_us_value() {
        static std::atomic<uint32_t> value{50};
        return value;
    }

    /// Tells the CPU this thread is spinning, so it gives its core to the other hardware thread and saves power
    inline void spin_pause() {
#if defined(__x86_64__) || defined(__i386__)
        __builtin_ia32_pause();
#elif defined(__aarch64__) || defined(__arm__)
        asm volatile("yield");
#endif
    }

    /// Waits up to spin_us() without sleeping until 'done' returns true. Returns done()
    template<typename Done>
    bool spin_until( Done done ) {
        const uint32_t us = spin_us_value().load();
        if (done() || us == 0)
            return done();
        const auto until = std::chrono::steady_clock::now() + std::chrono::microseconds(us);
        while (true) {
            for (int i = 0; i < 64; i++) {
                if (done())
                    return true;
                spin_pause();
            }
            if (std::chrono::steady_clock::now() >= until)
                return done();
        }
    }

    /// A job that idle workers can join. 'state' holds the number of open seats in its low 32 bits and the number of
    /// workers working on it in its high 32 bits, so a worker takes a seat and is counted in one step
    struct Slot {
        static constexpr uint64_t WORKER = 1ull << 32;
        static constexpr uint64_t SEATS = WORKER - 1;

        alignas(64) std::atomic<bool> owned{false};   // a caller is using it
        std::atomic<uint64_t> state{0};
        std::atomic<bool> caller_sleeps{false};
        Job job;
    };

    /// Where a worker sleeps. Each worker has its own, so waking workers never wait for each other
    struct Parking {
        std::atomic<bool> asleep{false};   // the worker sleeps and no one has woken it yet
        std::mutex mutex;
        std::condition_variable wake;
        bool woken = false;   // Guarded by mutex
    };

    /// Worker threads and the jobs they join. How it keeps calls fast and their data in cache. Search for a label to
    /// find where the code does it:
    /// - [pool:take-seat] Joining a call costs one compare-and-swap and no lock: Slot::state holds the open seats and
    ///   the workers on the job in one atomic
    /// - [pool:close-seats] A call doesn't wait for workers that never joined: the caller works on its job too, then
    ///   closes the seats and waits only for workers that took one
    /// - [pool:caller-wait], [pool:worker-spin] Calls that follow each other closely don't wait for threads to wake up:
    ///   idle workers, and a caller waiting for its workers, spin spin_us() before they sleep, see spin_until()
    /// - [pool:wake-first], [pool:wake-rest] Waking workers doesn't delay the caller: waking one took 20-30 us in a
    ///   12-thread VM, so the caller wakes one and that one wakes the others the job wants
    /// - [pool:missed-wake] A worker can't sleep through a call that started while it was going to sleep: it checks for
    ///   seats after marking itself asleep
    /// - [pool:home-part] Repeated calls over the same data find it in cache: Guided splits the range into a contiguous
    ///   part per thread, and a thread gets the same part every call (the caller part 0, worker i part
    ///   1 + i % (parts - 1)). Without parts, a 24 MB threshold at 16-32 threads was 2-8x slower on a Ryzen 5950X,
    ///   whose two L3 caches each hold one half of the cores
    /// - [pool:steal] Work still balances when threads join late or parts cost more: a thread that finishes its part
    ///   takes blocks from the others, starting with the next part
    /// - [pool:guided-size] Uneven work doesn't leave threads waiting on one large block: a Guided block shrinks with
    ///   what's left of its part and how many parts have blocks left, tracked by a counter written once per part. A
    ///   part's last block takes what's left, so none is smaller than the minimum. Counting the elements taken on every
    ///   block did the same, but made skewed work at 32 threads up to 1.7x slower on a 5950X
    /// - Calls from many threads at once don't block: a call offers its job in one of SLOTS Slots, and one that finds
    ///   none free runs single threaded, see LoopBlocks::run()
    /// - Waking workers at once doesn't queue them on one mutex: each sleeps on its own Parking, see wake()
    /// - Waking stays safe while resize() replaces the workers: Parking is allocated once for 'capacity' workers
    class Pool {
    public:
        static constexpr int SLOTS = 8;

        explicit Pool( uint32_t workers )
                : capacity(std::max<uint32_t>(64, 2*BoofConcurrency::hardware_threads())),
                  parking(new Parking[capacity]) {
            for (Slot& slot : slots)
                slot.job.part.reset(new Job::Part[capacity + 1]);
            resize(workers);
        }

        /// Replaces the workers with 'count' new ones, at most 'capacity'. Workers finish the job they're on first
        void resize( uint32_t count ) {
            count = std::min(count, capacity);
            std::lock_guard<std::mutex> resize_lock(resize_mutex);
            stop = true;
            for (uint32_t i = 0; i < (uint32_t)workers.size(); i++)
                signal(i);
            for (std::thread& worker : workers)
                worker.join();
            workers.clear();
            stop = false;
            for (uint32_t i = 0; i < count; i++)
                workers.emplace_back([this, i] { work(i); });
        }

        /// A free slot, owned by the caller until release(), or nullptr if every slot is in use
        Slot* acquire() {
            for (Slot& slot : slots) {
                bool expected = false;
                if (!slot.owned.load(std::memory_order_relaxed) && slot.owned.compare_exchange_strong(expected, true))
                    return &slot;
            }
            return nullptr;
        }

        /// Opens 'seats' seats on the slot's job, which must be set up, and runs it with the workers that join
        std::exception_ptr run( Slot& slot, uint32_t seats ) {
            slot.job.error = nullptr;
            slot.state = seats;
            // [pool:wake-first]
            wake(1);
            // [pool:home-part]
            std::exception_ptr error = slot.job.run(0);
            // [pool:close-seats] No blocks are left, so close the seats and wait for the workers that took one
            uint64_t s = slot.state.load();
            while (!slot.state.compare_exchange_weak(s, s & ~Slot::SEATS)) {}
            auto workers_done = [&] { return slot.state.load() == 0; };
            // [pool:caller-wait]
            if (!spin_until(workers_done)) {
                std::unique_lock<std::mutex> lock(mutex);
                slot.caller_sleeps = true;
                done.wait(lock, workers_done);
                slot.caller_sleeps = false;
            }
            std::lock_guard<std::mutex> lock(mutex);
            return error ? error : slot.job.error;
        }

        void release( Slot& slot ) { slot.owned.store(false, std::memory_order_release); }

        /// Most parts a job can be split into: one for each worker and the caller
        uint32_t max_parts() const { return capacity + 1; }

    private:
        std::mutex resize_mutex;            // one resize at a time
        std::mutex mutex;                   // for a sleeping caller and job errors
        std::condition_variable done;       // a sleeping caller waits here for its workers
        std::atomic<bool> stop{false};
        std::atomic<uint32_t> sleepers{0};   // workers marked asleep
        // Allocated once, so calls that wake workers can read it while resize() replaces the workers
        const uint32_t capacity;             // most workers
        std::unique_ptr<Parking[]> parking;
        std::vector<std::thread> workers;
        Slot slots[SLOTS];

        bool open_seats() const {
            for (const Slot& slot : slots)
                if ((slot.state.load() & Slot::SEATS) != 0)
                    return true;
            return false;
        }

        /// Wakes worker 'i'
        void signal( uint32_t i ) {
            Parking& p = parking[i];
            {
                std::lock_guard<std::mutex> lock(p.mutex);
                p.woken = true;
            }
            p.wake.notify_one();
        }

        /// Wakes up to 'count' sleeping workers
        void wake( uint32_t count ) {
            for (uint32_t i = 0; i < capacity && count > 0 && sleepers.load() > 0; i++) {
                if (parking[i].asleep.load() && parking[i].asleep.exchange(false)) {
                    sleepers--;
                    signal(i);
                    count--;
                }
            }
        }

        /// Takes an open seat for worker 'i' and works on its job until no blocks are left. Returns false if no seat
        /// was open
        bool join( uint32_t i ) {
            for (Slot& slot : slots) {
                uint64_t s = slot.state.load();
                while ((s & Slot::SEATS) != 0) {
                    // [pool:take-seat]
                    if (!slot.state.compare_exchange_weak(s, s - 1 + Slot::WORKER))
                        continue;
                    // [pool:wake-rest]
                    wake((uint32_t)(s & Slot::SEATS) - 1);
                    // [pool:home-part]
                    const uint32_t parts = slot.job.parts;
                    std::exception_ptr error = slot.job.run(parts > 1 ? 1 + i%(parts - 1) : 0);
                    if (error) {
                        std::lock_guard<std::mutex> lock(mutex);
                        if (!slot.job.error)
                            slot.job.error = error;
                    }
                    if (slot.state.fetch_sub(Slot::WORKER) == Slot::WORKER && slot.caller_sleeps.load()) {
                        { std::lock_guard<std::mutex> lock(mutex); }
                        done.notify_all();
                    }
                    return true;
                }
            }
            return false;
        }

        void work( uint32_t i ) {
            Parking& p = parking[i];
            while (!stop.load()) {
                // [pool:worker-spin]
                if (join(i) || spin_until([this] { return stop.load() || open_seats(); }))
                    continue;
                {
                    std::lock_guard<std::mutex> lock(p.mutex);
                    p.woken = false;
                }
                sleepers++;
                p.asleep = true;
                // [pool:missed-wake] Seats that opened before it was marked asleep may not have woken it
                if ((stop.load() || open_seats()) && p.asleep.exchange(false)) {
                    sleepers--;
                    continue;
                }
                std::unique_lock<std::mutex> lock(p.mutex);
                p.wake.wait(lock, [&] { return p.woken; });
                // resize() wakes every worker without unmarking it
                if (p.asleep.exchange(false))
                    sleepers--;
            }
        }
    };

    std::atomic<uint32_t>& max_threads_value() {
        static std::atomic<uint32_t> value{BoofConcurrency::hardware_threads()};
        return value;
    }

    /// The fields of BoofConcurrency::CostModel
    struct CostModelValues {
        std::atomic<uint64_t> operations_per_us, block_min_us, schedule_operations;
    };

    CostModelValues& cost_model_values() {
        static const BoofConcurrency::CostModel defaults;
        static CostModelValues values{{defaults.operations_per_us}, {defaults.block_min_us},
                                      {defaults.schedule_operations}};
        return values;
    }

    /// Created on first use, with one worker less than max_threads(), since the calling thread works too. Never
    /// destroyed, so exiting doesn't wait for the workers: Windows destroys a DLL's statics after it has ended the
    /// process's threads, and waiting for them then can hang
    Pool& pool() {
        static Pool* const instance = new Pool(max_threads_value().load() - 1);
        return *instance;
    }
}

namespace {
    std::atomic<uint32_t>& testing_blocks_value() {
        static std::atomic<uint32_t> value{0};
        return value;
    }
}

uint32_t BoofConcurrency::testing_blocks() {
    return testing_blocks_value().load();
}

void BoofConcurrency::set_testing_blocks( uint32_t blocks ) {
    testing_blocks_value() = blocks;
}

uint64_t BoofConcurrency::testing_out_of_order() {
    return out_of_order_loops;
}

uint64_t BoofConcurrency::testing_loops() {
    return testing_loops_run;
}

BoofConcurrency::CostModel BoofConcurrency::cost_model() {
    const CostModelValues& v = cost_model_values();
    CostModel model;
    model.operations_per_us = v.operations_per_us.load();
    model.block_min_us = v.block_min_us.load();
    model.schedule_operations = v.schedule_operations.load();
    return model;
}

void BoofConcurrency::set_cost_model( const CostModel& model ) {
    CostModelValues& v = cost_model_values();
    v.operations_per_us = model.operations_per_us;
    v.block_min_us = model.block_min_us;
    v.schedule_operations = model.schedule_operations;
}

uint32_t BoofConcurrency::spin_us() {
    return spin_us_value().load();
}

void BoofConcurrency::set_spin_us( uint32_t us ) {
    spin_us_value() = us;
}

uint32_t BoofConcurrency::hardware_threads() {
    return std::max(1u, std::thread::hardware_concurrency());
}

uint32_t BoofConcurrency::available_threads() {
    if (inside_block > 0)
        return 1;
    const uint32_t max = max_threads();
    return thread_limit > 0 ? std::min(max, thread_limit) : max;
}

BoofConcurrency::ThreadLimit::ThreadLimit( uint32_t threads ) : previous(thread_limit) {
    if (threads == 0)
        throw std::invalid_argument("Number of threads must be at least 1");
    thread_limit = previous > 0 ? std::min(previous, threads) : threads;
}

BoofConcurrency::ThreadLimit::~ThreadLimit() {
    thread_limit = previous;
}

uint32_t BoofConcurrency::max_threads() {
    return max_threads_value().load();
}

void BoofConcurrency::set_max_threads( uint32_t threads ) {
    if (threads == 0)
        throw std::invalid_argument("Number of threads must be at least 1");
    max_threads_value().store(threads);
    pool().resize(threads - 1);
}

namespace {
    uint32_t at_least_one( uint32_t value, const char* name ) {
        if (value == 0)
            throw std::invalid_argument(std::string(name) + " must be at least 1");
        return value;
    }
}

Schedule::Fixed& Schedule::Fixed::block_size( uint32_t size ) {
    if (sized_from_range_)
        throw std::invalid_argument("block_size can't be set with block_min or multiplier");
    block_size_ = at_least_one(size, "block_size");
    return *this;
}

Schedule::Fixed& Schedule::Fixed::block_min( uint32_t size ) {
    if (block_size_ > 0)
        throw std::invalid_argument("block_min can't be set with block_size");
    block_min_ = at_least_one(size, "block_min");
    sized_from_range_ = true;
    return *this;
}

Schedule::Fixed& Schedule::Fixed::multiplier( uint32_t blocks_per_thread ) {
    if (block_size_ > 0)
        throw std::invalid_argument("multiplier can't be set with block_size");
    multiplier_ = at_least_one(blocks_per_thread, "multiplier");
    sized_from_range_ = true;
    return *this;
}

Schedule::Guided& Schedule::Guided::block_min( uint32_t size ) {
    block_min_ = at_least_one(size, "block_min");
    return *this;
}

Schedule::Guided& Schedule::Guided::multiplier( uint32_t blocks_per_thread ) {
    multiplier_ = at_least_one(blocks_per_thread, "multiplier");
    return *this;
}

BoofConcurrency::LoopBlocks& BoofConcurrency::LoopBlocks::schedule( const Schedule::Fixed& fixed ) {
    guided_ = false;
    block_size_ = fixed.block_size_;
    block_min_ = fixed.block_min_;
    multiplier_ = fixed.multiplier_;
    return *this;
}

BoofConcurrency::LoopBlocks& BoofConcurrency::LoopBlocks::schedule( const Schedule::Guided& guided ) {
    guided_ = true;
    block_size_ = 0;
    block_min_ = guided.block_min_;
    multiplier_ = guided.multiplier_;
    return *this;
}

BoofConcurrency::LoopBlocks& BoofConcurrency::LoopBlocks::element_cost( uint64_t operations ) {
    if (operations == 0)
        throw std::invalid_argument("element_cost must be at least 1");
    element_cost_ = operations;
    return *this;
}

BoofConcurrency::LoopBlocks& BoofConcurrency::LoopBlocks::block_cost( uint64_t operations ) {
    block_cost_ = operations;
    return *this;
}

BoofConcurrency::LoopBlocks::Plan BoofConcurrency::LoopBlocks::plan() const {
    const uint64_t length = end_ > begin_ ? end_ - begin_ : 0;
    const uint32_t max = available_threads();
    const uint32_t forced = testing_blocks();
    if (block_size_ == 0 && forced > 0) {
        const uint64_t size = std::max<uint64_t>(1, (length + forced - 1)/forced);
        const auto threads = (uint32_t)std::max<uint64_t>(1, std::min<uint64_t>(max, (length + size - 1)/size));
        return {size, threads, false, true};
    }
    uint64_t size = block_size_;
    if (size == 0) {
        size = guided_ ? block_min_ : std::max<uint64_t>(block_min_, length/((uint64_t)max*multiplier_));
        if (element_cost_ > 0) {
            const CostModel model = cost_model();
            auto elements = [&]( uint64_t operations ) { return (operations + element_cost_ - 1)/element_cost_; };
            size = std::max({size, elements(model.block_min_us*model.operations_per_us),
                             elements(10*(block_cost_ + model.schedule_operations))});
        }
    }
    // A thread for each full block, so a part of a block isn't worth waking a thread
    const auto threads = (uint32_t)std::max<uint64_t>(1, std::min<uint64_t>(max, length/size));
    return {size, threads, guided_, false};
}

BoofConcurrency::LoopBlocks& BoofConcurrency::LoopBlocks::single( std::function<void()> single ) {
    single_ = std::move(single);
    return *this;
}

void BoofConcurrency::LoopBlocks::run( const std::function<void(uint32_t, uint32_t)>& block ) const {
    if (end_ <= begin_)
        return;
    const Plan plan = this->plan();
    if (plan.testing)
        testing_loops_run++;
    const uint64_t size = plan.size;
    const uint32_t threads = plan.threads;
    // A call that finds every slot in use, e.g. with many calling threads, runs single threaded
    Slot* slot = threads > 1 ? pool().acquire() : nullptr;
    if (!slot) {
        if (single_) {
            single_();
        } else if (plan.guided) {
            block(begin_, end_);
        } else {
            for (uint64_t i0 = begin_; i0 < end_; i0 += size)
                block((uint32_t)i0, (uint32_t)std::min<uint64_t>(end_, i0 + size));
        }
        return;
    }

    // With testing blocks, which are all 'size', the n-th block to finish must be block n for an in-order loop
    std::atomic<uint64_t> finished{0};
    std::atomic<bool> out_of_order{false};
    std::function<void(uint32_t, uint32_t)> recorded;
    if (plan.testing) {
        recorded = [&]( uint32_t i0, uint32_t i1 ) {
            block(i0, i1);
            if (finished++ != (i0 - begin_)/size)
                out_of_order = true;
        };
    }

    Job& job = slot->job;
    job.block = plan.testing ? &recorded : &block;
    job.size = size;
    job.multiplier = plan.guided ? multiplier_ : 0;
    job.split(begin_, end_, plan.guided ? std::min(threads, pool().max_parts()) : 1);
    std::exception_ptr error = pool().run(*slot, threads - 1);
    pool().release(*slot);
    if (out_of_order)
        out_of_order_loops++;
    if (error)
        std::rethrow_exception(error);
}
}
