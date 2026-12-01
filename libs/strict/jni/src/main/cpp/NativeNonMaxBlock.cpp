#include <jni.h>
#include <vector>
#include "boofcv/nonmax_block_two_pass_mt.h"
#include "boofcv/nonmax_suppression_mt.h"
#include "JNIBoofCPP.h"

using namespace boofcv;

namespace {
    /// Points as x, y pairs, the layout of BoofCV's PackedArrayPoint2D_I16
    typedef std::vector<int16_t> Points;

    /// NonMaxBlockTwoPass is used from this radius up, below it NonMaxBlock is faster
    constexpr jint TWO_PASS_RADIUS = 4;

    /// The single threaded and concurrent searches, and the points of the last search
    struct NativeNonMax {
        NonMaxBlock<Points> single{add, reset};
        NonMaxBlock_MT<Points> concurrent{add, reset};
        NonMaxBlockTwoPass<Points> two_pass{add, reset};
        NonMaxBlockTwoPass_MT<Points> two_pass_concurrent{add, reset};
        Points found_min, found_max;

        /// The search for a radius and the number of threads
        NonMaxBlock<Points>& search( jint radius ) {
            const bool threads = BoofConcurrency::max_threads() > 1;
            if (radius >= TWO_PASS_RADIUS)
                return threads ? two_pass_concurrent : two_pass;
            return threads ? concurrent : single;
        }

        static void add( Points& points, int32_t x, int32_t y ) {
            points.push_back((int16_t)x);
            points.push_back((int16_t)y);
        }

        static void reset( Points& points ) { points.clear(); }
    };
}

extern "C" {
JNIEXPORT jlong JNICALL Java_org_boofcpp_feature_NativeNonMaxBlock_nativeinit( JNIEnv* env, jclass ) {
    jlong ptr = 0;
    jni_call(env, [&] { ptr = (jlong)new NativeNonMax(); });
    return ptr;
}

JNIEXPORT void JNICALL Java_org_boofcpp_feature_NativeNonMaxBlock_nativedestroy( JNIEnv*, jclass, jlong ptr ) {
    delete (NativeNonMax*)ptr;
}

/// Searches 'jintensity' with the settings: NonMaxBlockTwoPass from TWO_PASS_RADIUS up, otherwise NonMaxBlock, the
/// concurrent search if BoofConcurrency::max_threads() > 1. 'jcounts' receives the number of minimums and maximums found
JNIEXPORT void JNICALL Java_org_boofcpp_feature_NativeNonMaxBlock_nativeprocess(
    JNIEnv* env, jclass, jlong ptr, jobject jintensity, jboolean strict, jboolean minimums, jboolean maximums,
    jint radius, jfloat threshold_min, jfloat threshold_max, jint border, jintArray jcounts ) {
    jni_call(env, [&] {
        if (radius < 0 || border < 0)
            throw std::invalid_argument("radius and border can't be negative");
        auto* native = (NativeNonMax*)ptr;
        NonMaxBlock<Points>& alg = native->search(radius);
        alg.strict = strict;
        alg.detect_minimums = minimums;
        alg.detect_maximums = maximums;
        alg.radius = (uint32_t)radius;
        alg.threshold_min = threshold_min;
        alg.threshold_max = threshold_max;
        alg.border = (uint32_t)border;
        {
            ImageAndInfo<Gray<F32>, JImageInfo> intensity = wrapCriticalGray<F32>(env, jintensity);
            CriticalArray data(env, intensity.info.jdata, JNI_ABORT);
            intensity.image.data = (F32*)data.data;
            alg.process(intensity.image, &native->found_min, &native->found_max);
        }
        const jint counts[2] = {(jint)(native->found_min.size()/2), (jint)(native->found_max.size()/2)};
        env->SetIntArrayRegion(jcounts, 0, 2, counts);
    });
}

/// Copies the x, y pairs of the last search's maximums, or minimums, into the start of 'jdst'
JNIEXPORT void JNICALL Java_org_boofcpp_feature_NativeNonMaxBlock_nativecopy(
    JNIEnv* env, jclass, jlong ptr, jboolean maximums, jshortArray jdst ) {
    jni_call(env, [&] {
        const Points& points = maximums ? ((NativeNonMax*)ptr)->found_max : ((NativeNonMax*)ptr)->found_min;
        if ((size_t)env->GetArrayLength(jdst) < points.size())
            throw std::invalid_argument("Array is too small for the points");
        env->SetShortArrayRegion(jdst, 0, (jsize)points.size(), (const jshort*)points.data());
    });
}
}
