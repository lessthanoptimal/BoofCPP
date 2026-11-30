#ifndef BOOFCPP_THRESHOLDJNI_H
#define BOOFCPP_THRESHOLDJNI_H

#include <jni.h>
#include <type_traits>
#include "boofcv/concurrency.h"
#include "JNIBoofCPP.h"

/// Thresholds input into output with process(filter, input, output), where the input has the filter's pixel type
template<class Filter, class Process>
void threshold_images( Filter* filter, JNIEnv* env, jobject jinput, jobject joutput, Process process ) {
    using E = typename Filter::pixel_type;
    ImageAndInfo<boofcv::Gray<E>, JImageInfo> input = wrapCriticalGray<E>(env, jinput);
    ImageAndInfo<boofcv::Gray<boofcv::U8>, JImageInfo> output = wrapCriticalGray<boofcv::U8>(env, joutput);
    CriticalArray input_data(env, input.info.jdata, JNI_ABORT);
    CriticalArray output_data(env, output.info.jdata, 0);
    input.image.data = (E*)input_data.data;
    output.image.data = (boofcv::U8*)output_data.data;
    process(*filter, input.image, output.image);
}

/// A filter class for a single pixel type as a template of the pixel type, for the functions below, e.g.
/// OnePixelType<ThresholdNick>::type
template<class Filter>
struct OnePixelType {
    template<class T>
    using type = Filter;
};

/// Pixel types of the threshold filters that only support U8 and F32
using ThresholdTypes = GrayTypeList<boofcv::U8, boofcv::F32>;

/// Pixel types of BoofCV's global thresholds, those GThresholdImageOps.threshold() supports
using GlobalThresholdTypes = GrayTypeList<boofcv::U8, boofcv::U16, boofcv::S16, boofcv::S32, boofcv::F32,
        boofcv::F64>;

/// Pixel types of BoofCV's local mean and Gaussian thresholds
using LocalThresholdTypes = GrayTypeList<boofcv::U8, boofcv::U16, boofcv::F32>;

/// Calls f(filter) with the native filter of a Java NativeThresholdBase, as a Filter<E>* for its input's pixel type E,
/// one of 'Types'
template<template<class> class Filter, class Types, class F>
void with_threshold_filter( JNIEnv* env, jobject obj, F f ) {
    const NativeBaseFields& fields = NativeBaseFields::get(env);
    jlong nativePtr = env->GetLongField(obj, fields.nativePtr);
    with_gray_type(Types{}, env->GetIntField(obj, fields.grayType), [&]( auto* tag ) {
        f((Filter<std::remove_pointer_t<decltype(tag)>>*)nativePtr);
    });
}

/// Thresholds an input image of one of 'Types' into a U8 binary image, using the native filter of a Java
/// NativeThresholdBase. Filter<E> is the filter's class for pixel type E, and process(filter, input, output) applies
/// it. C++ exceptions become Java exceptions
template<template<class> class Filter, class Types = ThresholdTypes, class Process>
void threshold_process( JNIEnv* env, jobject obj, jobject jinput, jobject joutput, Process process ) {
    jni_call(env, [&] {
        with_threshold_filter<Filter, Types>(env, obj, [&]( auto* filter ) {
            threshold_images(filter, env, jinput, joutput, process);
        });
    });
}

/// Creates the native filter Filter<E>(args...) of a Java NativeThresholdBase, for its input's pixel type E
template<template<class> class Filter, class Types, class... Args>
void threshold_create( JNIEnv* env, jobject obj, Args... args ) {
    jni_call(env, [&] {
        const NativeBaseFields& fields = NativeBaseFields::get(env);
        with_gray_type(Types{}, env->GetIntField(obj, fields.grayType), [&]( auto* tag ) {
            using E = std::remove_pointer_t<decltype(tag)>;
            env->SetLongField(obj, fields.nativePtr, (jlong)new Filter<E>(args...));
        });
    });
}

/// Deletes the native filter that threshold_create() made
template<template<class> class Filter, class Types>
void threshold_destroy( JNIEnv* env, jobject obj ) {
    jni_call(env, [&] {
        with_threshold_filter<Filter, Types>(env, obj, []( auto* filter ) { delete filter; });
    });
}

/// threshold_process() with Filter's process_with<Concurrent>() when BoofConcurrency::max_threads() > 1, otherwise
/// its single threaded process()
template<template<class> class Filter, class Concurrent, class Types = ThresholdTypes>
void threshold_process_with( JNIEnv* env, jobject obj, jobject jinput, jobject joutput ) {
    threshold_process<Filter, Types>(env, obj, jinput, joutput, []( auto& filter, const auto& input, auto& output ) {
        if (boofcv::BoofConcurrency::max_threads() > 1)
            filter.template process_with<Concurrent>(input, output);
        else
            filter.process(input, output);
    });
}

/// threshold_process() with ThresholdBlock_MT's process() when BoofConcurrency::max_threads() > 1, otherwise that of
/// its single threaded filter
template<template<class> class Filter>
void threshold_process_block( JNIEnv* env, jobject obj, jobject jinput, jobject joutput ) {
    threshold_process<Filter>(env, obj, jinput, joutput, []( auto& filter, const auto& input, auto& output ) {
        using Single = typename std::decay_t<decltype(filter)>::single_threaded;
        if (boofcv::BoofConcurrency::max_threads() > 1)
            filter.process(input, output);
        else
            filter.Single::process(input, output);
    });
}

#endif
