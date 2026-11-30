#include <jni.h>
#include "boofcv/binary_ops_mt.h"
#include "JNIBoofCPP.h"
#include "ThresholdJNI.h"

using namespace boofcv;

extern "C" {
JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalMean_nativeinit(
    JNIEnv* env, jobject obj, jobject jregionWidth, jdouble scale, jboolean down ) {
    jni_call(env, [&] {
        ConfigLength region_width = config_from_java<ConfigLength>(env, jregionWidth);
        threshold_create<LocalMeanBinaryFilter, LocalThresholdTypes>(env, obj, region_width, (float)scale, (bool)down);
    });
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalMean_nativedestroy( JNIEnv* env, jobject obj ) {
    threshold_destroy<LocalMeanBinaryFilter, LocalThresholdTypes>(env, obj);
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeLocalMean_nativeprocess(
    JNIEnv* env, jobject obj, jobject jinput, jobject joutput ) {
    threshold_process_with<LocalMeanBinaryFilter, ThresholdOps_MT, LocalThresholdTypes>(env, obj, jinput, joutput);
}
}
