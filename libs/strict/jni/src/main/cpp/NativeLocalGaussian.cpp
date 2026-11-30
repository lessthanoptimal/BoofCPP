#include <jni.h>
#include <memory>
#include "boofcv/binary_ops_mt.h"
#include "JNIBoofCPP.h"
#include "KernelJNI.h"
#include "ThresholdJNI.h"

using namespace boofcv;

extern "C" {
JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalGaussian_nativeinit(
    JNIEnv* env, jobject obj, jobject jregionWidth, jdouble scale, jboolean down ) {
    jni_call(env, [&] {
        ConfigLength region_width = config_from_java<ConfigLength>(env, jregionWidth);
        threshold_create<LocalGaussianBinaryFilter, LocalThresholdTypes>(env, obj, region_width, (float)scale,
                                                                          (bool)down);
    });
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalGaussian_nativedestroy( JNIEnv* env, jobject obj ) {
    threshold_destroy<LocalGaussianBinaryFilter, LocalThresholdTypes>(env, obj);
}

/// 'jkernel' is BoofCV's Gaussian kernel for the input's radius: a Kernel1D_S32 for integer images, Kernel1D_F32 for F32
JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalGaussian_nativesetkernel(
    JNIEnv* env, jobject obj, jobject jkernel ) {
    jni_call(env, [&] {
        with_threshold_filter<LocalGaussianBinaryFilter, LocalThresholdTypes>(env, obj, [&]( auto* filter ) {
            using E = typename std::remove_pointer_t<decltype(filter)>::pixel_type;
            if constexpr (std::is_integral_v<E>)
                filter->method.kernel = *std::unique_ptr<Kernel1D<S32>>(extractKernel1D_S32(env, jkernel));
            else
                filter->method.kernel = *std::unique_ptr<Kernel1D<F32>>(extractKernel1D_F32(env, jkernel));
        });
    });
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalGaussian_nativeprocess(
    JNIEnv* env, jobject obj, jobject jinput, jobject joutput ) {
    threshold_process_with<LocalGaussianBinaryFilter, ThresholdOps_MT, LocalThresholdTypes>(env, obj, jinput, joutput);
}
}
