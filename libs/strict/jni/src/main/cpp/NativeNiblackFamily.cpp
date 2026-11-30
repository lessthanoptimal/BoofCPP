#include <jni.h>
#include <stdexcept>
#include "boofcv/threshold_niblack_mt.h"
#include "JNIBoofCPP.h"
#include "ThresholdJNI.h"

using namespace boofcv;

namespace {
    /// ThresholdNiblackFamily takes only F32
    using NiblackFamily = OnePixelType<ThresholdNiblackFamily>;
    using Types = GrayTypeList<F32>;
}

extern "C" {
JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeNiblackFamily_nativeinit(
    JNIEnv* env, jobject obj, jint variant, jobject jregionWidth, jfloat k, jboolean down ) {
    jni_call(env, [&] {
        if (variant < 0 || variant > (jint)NiblackVariant::WOLF_JOLION)
            throw std::invalid_argument("Unknown variant");
        ConfigLength region_width = config_from_java<ConfigLength>(env, jregionWidth);
        threshold_create<NiblackFamily::type, Types>(env, obj, region_width, (float)k, (bool)down,
                                                     (NiblackVariant)variant);
    });
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeNiblackFamily_nativedestroy( JNIEnv* env, jobject obj ) {
    threshold_destroy<NiblackFamily::type, Types>(env, obj);
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeNiblackFamily_nativeprocess(
    JNIEnv* env, jobject obj, jobject jinput, jobject joutput ) {
    threshold_process_with<NiblackFamily::type, LocalStatistics_MT, Types>(env, obj, jinput, joutput);
}
}
