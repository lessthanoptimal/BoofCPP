#include <jni.h>
#include "boofcv/threshold_local_mt.h"
#include "JNIBoofCPP.h"
#include "ThresholdJNI.h"

using namespace boofcv;

namespace {
    /// ThresholdLocalOtsu takes only U8
    using LocalOtsu = OnePixelType<ThresholdLocalOtsu>;
    using Types = GrayTypeList<U8>;
}

extern "C" {
JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalOtsu_nativeinit(
    JNIEnv* env, jobject obj, jboolean otsu2, jobject jregionWidth, jdouble tuning, jdouble scale, jboolean down ) {
    jni_call(env, [&] {
        ConfigLength region_width = config_from_java<ConfigLength>(env, jregionWidth);
        threshold_create<LocalOtsu::type, Types>(env, obj, (bool)otsu2, region_width, (double)tuning, (double)scale,
                                           (bool)down);
    });
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalOtsu_nativedestroy( JNIEnv* env, jobject obj ) {
    threshold_destroy<LocalOtsu::type, Types>(env, obj);
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalOtsu_nativeprocess(
    JNIEnv* env, jobject obj, jobject jinput, jobject joutput ) {
    threshold_process_with<LocalOtsu::type, LocalStatistics_MT, Types>(env, obj, jinput, joutput);
}
}
