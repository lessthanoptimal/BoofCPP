#include <jni.h>
#include <stdexcept>
#include "boofcv/binary_ops_mt.h"
#include "JNIBoofCPP.h"
#include "ThresholdJNI.h"

using namespace boofcv;

namespace {
    /// GlobalBinaryFilter<T, M> as a template of T, for the ThresholdJNI functions
    template<class M>
    struct GlobalFilter {
        template<class T>
        using type = GlobalBinaryFilter<T, M>;
    };

    /// Calls f((M*)nullptr), where M is the method numbered 'method' by NativeGlobalBinaryFilter.Method
    template<class F>
    void with_method( jint method, F f ) {
        switch (method) {
            case 0: f((GlobalOtsu*)nullptr); break;
            case 1: f((GlobalEntropy*)nullptr); break;
            default: throw std::invalid_argument("Unknown method");
        }
    }
}

extern "C" {
JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeGlobalBinaryFilter_nativeinit(
    JNIEnv* env, jobject obj, jint method, jdouble minValue, jdouble maxValue, jdouble scale, jboolean down ) {
    jni_call(env, [&] {
        with_method(method, [&]( auto* tag ) {
            using M = std::remove_pointer_t<decltype(tag)>;
            threshold_create<GlobalFilter<M>::template type, GlobalThresholdTypes>(
                    env, obj, (double)minValue, (double)maxValue, (bool)down, (double)scale);
        });
    });
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeGlobalBinaryFilter_nativedestroy(
    JNIEnv* env, jobject obj, jint method ) {
    jni_call(env, [&] {
        with_method(method, [&]( auto* tag ) {
            using M = std::remove_pointer_t<decltype(tag)>;
            threshold_destroy<GlobalFilter<M>::template type, GlobalThresholdTypes>(env, obj);
        });
    });
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeGlobalBinaryFilter_nativeprocess(
    JNIEnv* env, jobject obj, jint method, jobject jinput, jobject joutput ) {
    jni_call(env, [&] {
        with_method(method, [&]( auto* tag ) {
            using M = std::remove_pointer_t<decltype(tag)>;
            threshold_process_with<GlobalFilter<M>::template type, ThresholdOps_MT, GlobalThresholdTypes>(
                    env, obj, jinput, joutput);
        });
    });
}
}
