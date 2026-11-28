// Overhead of BoofConcurrency's thread pool on short calls, optionally next to oneTBB and OpenMP. MANUAL below is
// its documentation, which --help prints
#include "boofcv/concurrency.h"
#ifdef BOOFCPP_HAVE_TBB
#include <oneapi/tbb/blocked_range.h>
#include <oneapi/tbb/parallel_for.h>
#include <oneapi/tbb/partitioner.h>
#include <oneapi/tbb/task_arena.h>
#endif
#ifdef BOOFCPP_HAVE_OPENMP
#include <omp.h>
#endif
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <functional>
#include <memory>
#include <sstream>
#include <string>
#include <thread>
#include <vector>

#if defined(__unix__) || defined(__APPLE__)
#include <sys/resource.h>
static double process_cpu_us() {
    rusage u{};
    getrusage(RUSAGE_SELF, &u);
    return (u.ru_utime.tv_sec + u.ru_stime.tv_sec)*1e6 + u.ru_utime.tv_usec + u.ru_stime.tv_usec;
}
#else
static double process_cpu_us() { return 0; }
#endif

using namespace boofcv;
using Clock = std::chrono::steady_clock;

static const char* MANUAL = R"(concurrency: overhead of BoofConcurrency's thread pool on short calls, optionally
next to oneTBB and OpenMP

Workload: one call does 'work' microseconds of CPU work in total, over a range of 'work' elements that spin
for 1 us each. By default the range is split into blocks of work/(2*threads) elements, which the threads claim one
at a time (Fixed schedule for BoofConcurrency, simple_partitioner for TBB, schedule(dynamic, 1) for OpenMP). With
--schedule guided, the library sizes the blocks (Guided for BoofConcurrency, auto_partitioner for TBB,
schedule(guided) for OpenMP). --skew S makes the last quarter of the range S times as costly per element as the
rest, for the same total work, to show how a schedule copes with uneven work. The blocks touch no memory, so only
the pool's cost of starting, splitting and finishing a call is measured. Every combination of --threads and --work
is run.

Metrics, in microseconds:
  ideal   work/threads, the time with no overhead
  b2b     median time of a call when calls run back to back, as in a loop or JMH. Workers are still awake
  paused  median time of a call that follows a sleep of --pause us, as when an application does other work between
          calls. Workers may have gone to sleep
  cpu     CPU time the process used per paused call, minus 'work': what waking, spinning and waiting cost. First
          round only
b2b and paused are printed once per round, so the spread between rounds shows the noise.

--phases prints, instead, where a paused call's time goes (medians, us after the call starts): when the caller
started its first block, when the 1st, 2nd, ... worker started its first block, when the last block ended, and when
the call returned.

Options:
  --lib boof|tbb|omp   library, default boof. tbb and omp only if CMake found them
  --threads 1,2,4      thread counts, default 1, 2, 4, ... and the hardware threads
  --work 10,100        microseconds of work per call, default 10,30,100,300
  --rounds N           rounds of b2b and paused, default 3
  --pause US           sleep before each paused call, default 200
  --schedule fixed|guided  how the range is split, default fixed
  --skew S             the last quarter of the range costs S times as much per element, default 1
  --spin US            BoofConcurrency::set_spin_us(), default 50. OpenMP's is set by OMP_WAIT_POLICY=active|passive
  --phases             print where a paused call's time goes instead of the metrics
  --help               print this
)";


static void spin_us( double us ) {
    const auto until = Clock::now() + std::chrono::duration<double, std::micro>(us);
    while (Clock::now() < until) {}
}

static double median( std::vector<double> v ) {
    if (v.empty())
        return -1;
    std::sort(v.begin(), v.end());
    return v[v.size()/2];
}

/// Runs one call of 'work' elements on 'threads' threads with one of the libraries. 'block' is called for each block
class Library {
public:
    std::string name;
    uint32_t threads = 1;
    bool guided = false;
#ifdef BOOFCPP_HAVE_TBB
    std::unique_ptr<tbb::task_arena> arena;
#endif

    void set_threads( uint32_t count ) {
        threads = count;
        if (name == "boof")
            BoofConcurrency::set_max_threads(count);
#ifdef BOOFCPP_HAVE_OPENMP
        else if (name == "omp")
            omp_set_num_threads((int)count);
#endif
#ifdef BOOFCPP_HAVE_TBB
        else if (name == "tbb") {
            arena = std::make_unique<tbb::task_arena>((int)count);
            arena->initialize();
        }
#endif
    }

    void run( uint32_t work, const std::function<void(uint32_t, uint32_t)>& block ) {
        const uint32_t size = std::max<uint32_t>(1, work/(2*threads));
        if (name == "boof") {
            if (guided)
                BoofConcurrency::loop_blocks(0, work).schedule(Schedule::Guided()).run(block);
            else
                BoofConcurrency::loop_blocks(0, work).schedule(Schedule::Fixed().block_size(size)).run(block);
        }
#ifdef BOOFCPP_HAVE_OPENMP
        else if (name == "omp") {
            if (guided) {
#pragma omp parallel for schedule(guided)
                for (int i = 0; i < (int)work; i++)
                    block(i, i + 1);
            } else {
                const int blocks = (int)((work + size - 1)/size);
#pragma omp parallel for schedule(dynamic, 1)
                for (int b = 0; b < blocks; b++)
                    block(b*size, std::min<uint32_t>(work, (b + 1)*size));
            }
        }
#endif
#ifdef BOOFCPP_HAVE_TBB
        else if (name == "tbb") {
            arena->execute([&] {
                auto body = [&]( const tbb::blocked_range<uint32_t>& r ) { block(r.begin(), r.end()); };
                if (guided)
                    tbb::parallel_for(tbb::blocked_range<uint32_t>(0, work), body, tbb::auto_partitioner());
                else
                    tbb::parallel_for(tbb::blocked_range<uint32_t>(0, work, size), body, tbb::simple_partitioner());
            });
        }
#endif
    }
};

/// Microseconds of work in elements [i0, i1) of a range of 'work' elements whose last quarter costs 'skew' times as
/// much per element, for 'work' us in total
static double work_us( uint32_t i0, uint32_t i1, uint32_t work, double skew ) {
    const uint32_t heavy = work - work/4;   // first element of the last quarter
    const double light = work/((double)heavy + skew*(work - heavy));
    const uint32_t split = std::min(std::max(i0, heavy), i1);
    return light*((split - i0) + skew*(i1 - split));
}

static void sleep_us( int us ) {
    if (us > 0)
        std::this_thread::sleep_for(std::chrono::microseconds(us));
}

/// Median us per call over 'calls' calls. If 'cpu' isn't null, it's set to the CPU us per call minus the work
static double time_calls( Library& lib, uint32_t work, double skew, int pause, int calls, double* cpu ) {
    auto spin_block = [&]( uint32_t i0, uint32_t i1 ) { spin_us(work_us(i0, i1, work, skew)); };
    std::vector<double> times;
    const double cpu0 = process_cpu_us();
    for (int i = 0; i < calls; i++) {
        sleep_us(pause);
        const auto t0 = Clock::now();
        lib.run(work, spin_block);
        times.push_back(std::chrono::duration<double, std::micro>(Clock::now() - t0).count());
    }
    if (cpu)
        *cpu = (process_cpu_us() - cpu0)/calls - work;
    return median(times);
}

/// Prints where a paused call's time goes
static void print_phases( Library& lib, uint32_t work, double skew, int pause ) {
    static thread_local int index = -1;   // 0 is the caller, workers get 1, 2, ... when they first run a block
    static std::atomic<int> next_index{1};
    index = 0;
    const int calls = 1000;
    std::vector<double> caller, last_end, returned;
    std::vector<std::vector<double>> nth(lib.threads);
    for (int call = 0; call < calls; call++) {
        std::vector<std::atomic<int64_t>> first(1024);
        for (auto& f : first)
            f = INT64_MAX;
        std::atomic<int64_t> end{0};
        sleep_us(pause);
        const auto t0 = Clock::now();
        auto ns = [&] { return std::chrono::duration_cast<std::chrono::nanoseconds>(Clock::now() - t0).count(); };
        lib.run(work, [&]( uint32_t i0, uint32_t i1 ) {
            if (index < 0)
                index = next_index++;
            int64_t t = ns(), old = first.at(index).load();
            while (t < old && !first[index].compare_exchange_weak(old, t)) {}
            spin_us(work_us(i0, i1, work, skew));
            t = ns();
            old = end.load();
            while (t > old && !end.compare_exchange_weak(old, t)) {}
        });
        const double r = ns()/1e3;
        std::vector<double> workers;
        for (size_t i = 1; i < first.size(); i++)
            if (first[i] != INT64_MAX)
                workers.push_back(first[i]/1e3);
        std::sort(workers.begin(), workers.end());
        for (size_t i = 0; i < workers.size() && i < nth.size(); i++)
            nth[i].push_back(workers[i]);
        if (first[0] != INT64_MAX)
            caller.push_back(first[0]/1e3);
        last_end.push_back(end/1e3);
        returned.push_back(r);
    }
    std::printf("%7u %6u  caller %6.1f  last end %6.1f  return %6.1f  workers", lib.threads, work, median(caller),
                median(last_end), median(returned));
    for (const auto& w : nth)
        if (w.size() > calls/2)   // only workers that ran a block in most calls
            std::printf(" %5.1f", median(w));
    std::printf("\n");
}

static std::vector<uint32_t> parse_list( const char* text ) {
    std::vector<uint32_t> values;
    std::stringstream ss(text);
    std::string item;
    while (std::getline(ss, item, ','))
        values.push_back((uint32_t)std::atoi(item.c_str()));
    return values;
}

int main( int argc, char** argv ) {
    Library lib;
    lib.name = "boof";
    std::vector<uint32_t> threads, works = {10, 30, 100, 300};
    int rounds = 3, pause = 200;
    bool phases = false;
    double skew = 1;
    for (int i = 1; i < argc; i++) {
        const bool has_value = i + 1 < argc;
        if (!std::strcmp(argv[i], "--lib") && has_value) lib.name = argv[++i];
        else if (!std::strcmp(argv[i], "--threads") && has_value) threads = parse_list(argv[++i]);
        else if (!std::strcmp(argv[i], "--work") && has_value) works = parse_list(argv[++i]);
        else if (!std::strcmp(argv[i], "--rounds") && has_value) rounds = std::atoi(argv[++i]);
        else if (!std::strcmp(argv[i], "--pause") && has_value) pause = std::atoi(argv[++i]);
        else if (!std::strcmp(argv[i], "--skew") && has_value) skew = std::atof(argv[++i]);
        else if (!std::strcmp(argv[i], "--schedule") && has_value) {
            const char* schedule = argv[++i];
            if (std::strcmp(schedule, "fixed") != 0 && std::strcmp(schedule, "guided") != 0) {
                std::fprintf(stderr, "Unknown schedule %s. --help prints the manual\n", schedule);
                return 1;
            }
            lib.guided = !std::strcmp(schedule, "guided");
        } else if (!std::strcmp(argv[i], "--spin") && has_value) BoofConcurrency::set_spin_us(std::atoi(argv[++i]));
        else if (!std::strcmp(argv[i], "--phases")) phases = true;
        else if (!std::strcmp(argv[i], "--help")) {
            std::printf("%s", MANUAL);
            return 0;
        } else {
            std::fprintf(stderr, "Unknown argument %s. --help prints the manual\n", argv[i]);
            return 1;
        }
    }
    bool known = lib.name == "boof";
#ifdef BOOFCPP_HAVE_TBB
    known = known || lib.name == "tbb";
#endif
#ifdef BOOFCPP_HAVE_OPENMP
    known = known || lib.name == "omp";
#endif
    if (!known) {
        std::fprintf(stderr, "Library %s isn't known or wasn't found when building\n", lib.name.c_str());
        return 1;
    }
    if (threads.empty()) {
        const uint32_t hardware = BoofConcurrency::hardware_threads();
        for (uint32_t t = 1; t < hardware; t *= 2)
            threads.push_back(t);
        threads.push_back(hardware);
    }

    std::printf("%s, %u hardware threads", lib.name.c_str(), BoofConcurrency::hardware_threads());
    if (lib.name == "boof")
        std::printf(", spin %u us", BoofConcurrency::spin_us());
    std::printf(", %s schedule", lib.guided ? "guided" : "fixed");
    if (skew != 1)
        std::printf(", skew %g", skew);
    std::printf(", pause %d us. Times in us; --help explains them\n", pause);
    if (phases)
        std::printf("%7s %6s\n", "threads", "work");
    else
        std::printf("%7s %6s %7s  %-*s %-*s %8s\n", "threads", "work", "ideal", 8*rounds, "b2b", 8*rounds, "paused",
                    "cpu");
    for (uint32_t t : threads) {
        lib.set_threads(t);
        time_calls(lib, 100, 1, 0, 200, nullptr);   // starts the workers
        for (uint32_t work : works) {
            if (phases) {
                print_phases(lib, work, skew, pause);
                continue;
            }
            std::string b2b, paused;
            double cpu = 0;
            char buf[32];
            for (int r = 0; r < rounds; r++) {
                std::snprintf(buf, sizeof(buf), "%8.1f", time_calls(lib, work, skew, 0, 3000, nullptr));
                b2b += buf;
                std::snprintf(buf, sizeof(buf), "%8.1f",
                              time_calls(lib, work, skew, pause, 1000, r == 0 ? &cpu : nullptr));
                paused += buf;
            }
            std::printf("%7u %6u %7.1f  %s %s %8.1f\n", t, work, (double)work/t, b2b.c_str(), paused.c_str(), cpu);
        }
    }
}
