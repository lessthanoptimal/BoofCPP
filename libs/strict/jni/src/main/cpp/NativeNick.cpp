#include <jni.h>
#include "boofcv/threshold_niblack_mt.h"
#include "JNIBoofCPP.h"
#include "ThresholdJNI.h"

using namespace boofcv;

namespace {
    /// ThresholdNick takes only F32
    using Nick = OnePixelType<ThresholdNick>;
    using Types = GrayTypeList<F32>;
}

extern "C" {
JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeNick_nativeinit(
    JNIEnv* env, jobject obj, jobject jregionWidth, jfloat k, jboolean down ) {
    jni_call(env, [&] {
        ConfigLength region_width = config_from_java<ConfigLength>(env, jregionWidth);
        threshold_create<Nick::type, Types>(env, obj, region_width, (float)k, (bool)down);
    });
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeNick_nativedestroy( JNIEnv* env, jobject obj ) {
    threshold_destroy<Nick::type, Types>(env, obj);
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeNick_nativeprocess(
    JNIEnv* env, jobject obj, jobject jinput, jobject joutput ) {
    threshold_process_with<Nick::type, LocalStatistics_MT, Types>(env, obj, jinput, joutput);
}
}
