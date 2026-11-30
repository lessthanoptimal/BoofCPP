#include <jni.h>
#include "boofcv/binary_ops_mt.h"
#include "JNIBoofCPP.h"
#include "ThresholdJNI.h"

using namespace boofcv;

extern "C" {
JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeGlobalFixed_nativeinit( JNIEnv* env, jobject obj, jdouble threshold, jboolean down ) {
    threshold_create<GlobalFixedBinaryFilter, GlobalThresholdTypes>(env, obj, (double)threshold, (bool)down);
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeGlobalFixed_nativedestroy( JNIEnv* env, jobject obj ) {
    threshold_destroy<GlobalFixedBinaryFilter, GlobalThresholdTypes>(env, obj);
}

JNIEXPORT void JNICALL Java_org_boofcpp_threshold_NativeGlobalFixed_nativeprocess(
    JNIEnv* env, jobject obj, jobject jinput, jobject joutput ) {
    threshold_process_with<GlobalFixedBinaryFilter, ThresholdOps_MT, GlobalThresholdTypes>(env, obj, jinput, joutput);
}
}
