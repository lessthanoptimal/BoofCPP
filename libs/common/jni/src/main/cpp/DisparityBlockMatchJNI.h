#ifndef BOOFCPP_DISPARITY_BLOCK_MATCH_JNI_H
#define BOOFCPP_DISPARITY_BLOCK_MATCH_JNI_H

/// The JNI code of a variant's NativeDisparityBlockMatch, for the variant's FactoryStereoDisparity and
/// FactoryStereoDisparity_MT. Include the variant's stereo disparity headers first. The variant's JNI file defines the
/// JNI functions with BOOFCPP_DISPARITY_BLOCK_MATCH_JNI

#include <jni.h>
#include <memory>
#include <stdexcept>
#include "JNIBoofCPP.h"
#include "ConfigDisparityJNI.h"
#include "boofcv/concurrency.h"

namespace disparity_jni {
    using namespace boofcv;

    /// Input image types, the codes NativeDisparityBlockMatch passes to nativeinit()
    enum class InputType { U8 = 0, S8, U16, S16, S32, S64, F32, F64 };

    /// Block matching with the input and disparity types that were configured
    struct BlockMatch {
        virtual ~BlockMatch() = default;

        /// Processes Java's images. 'jscore' is null if the score isn't saved
        virtual void process( JNIEnv* env, jobject jleft, jobject jright, jobject jdisparity, jobject jscore ) = 0;
    };

    template<class E, class D>
    struct TypedBlockMatch : BlockMatch {
        explicit TypedBlockMatch( std::unique_ptr<StereoDisparityBlockMatch<E, D>> alg ) : alg(std::move(alg)) {}

        void process( JNIEnv* env, jobject jleft, jobject jright, jobject jdisparity, jobject jscore ) override {
            // Look up everything before acquiring critical arrays. No JNI calls are allowed while they're held
            ImageAndInfo<Gray<E>, JImageInfo> left = wrapCriticalGray<E>(env, jleft);
            ImageAndInfo<Gray<E>, JImageInfo> right = wrapCriticalGray<E>(env, jright);
            ImageAndInfo<Gray<D>, JImageInfo> disparity = wrapCriticalGray<D>(env, jdisparity);
            // Constructed, not assigned, because Gray's assignment would leak a default image's memory
            std::unique_ptr<ImageAndInfo<Gray<F32>, JImageInfo>> score;
            if (jscore != nullptr)
                score = std::make_unique<ImageAndInfo<Gray<F32>, JImageInfo>>(wrapCriticalGrayF32(env, jscore));

            CriticalArray left_data(env, left.info.jdata, JNI_ABORT);
            CriticalArray right_data(env, right.info.jdata, JNI_ABORT);
            CriticalArray disparity_data(env, disparity.info.jdata, 0);
            std::unique_ptr<CriticalArray> score_data;
            if (jscore != nullptr)
                score_data = std::make_unique<CriticalArray>(env, score->info.jdata, 0);

            left.image.data = (E*)left_data.data;
            right.image.data = (E*)right_data.data;
            disparity.image.data = (D*)disparity_data.data;
            if (score)
                score->image.data = (F32*)score_data->data;

            alg->process(left.image, right.image, disparity.image, score ? &score->image : nullptr);
        }

        std::unique_ptr<StereoDisparityBlockMatch<E, D>> alg;
    };

    /// The single threaded algorithm, used with one thread, and the concurrent one, used with more
    struct NativeBlockMatch {
        std::unique_ptr<BlockMatch> single;
        std::unique_ptr<BlockMatch> concurrent;
    };

    /// Creates the algorithm for the configuration and input type E with 'Factory'
    template<class Factory, class E>
    std::unique_ptr<BlockMatch> create( const ConfigDisparityBM& config ) {
        if (config.subpixel)
            return std::make_unique<TypedBlockMatch<E, F32>>(Factory::template block_match<E, F32>(config));
        return std::make_unique<TypedBlockMatch<E, U8>>(Factory::template block_match<E, U8>(config));
    }

    template<class Factory>
    std::unique_ptr<BlockMatch> create( const ConfigDisparityBM& config, InputType type ) {
        switch (type) {
            case InputType::U8: return create<Factory, U8>(config);
            case InputType::S8: return create<Factory, S8>(config);
            case InputType::U16: return create<Factory, U16>(config);
            case InputType::S16: return create<Factory, S16>(config);
            case InputType::S32: return create<Factory, S32>(config);
            case InputType::S64: return create<Factory, S64>(config);
            case InputType::F32: return create<Factory, F32>(config);
            case InputType::F64: return create<Factory, F64>(config);
        }
        throw std::invalid_argument("Unknown input image type");
    }

    /// Creates the single threaded algorithm with 'Factory' and the concurrent one with 'Factory_MT'
    template<class Factory, class Factory_MT>
    NativeBlockMatch* create( JNIEnv* env, jobject jconfig, jint image_type ) {
        ConfigDisparityBM config = config_from_java<ConfigDisparityBM>(env, jconfig);
        auto alg = std::make_unique<NativeBlockMatch>();
        alg->single = create<Factory>(config, (InputType)image_type);
        alg->concurrent = create<Factory_MT>(config, (InputType)image_type);
        return alg.release();
    }

    inline void process_any( JNIEnv* env, NativeBlockMatch* native, jobject jleft, jobject jright, jobject jdisparity,
                             jobject jscore ) {
        if (native == nullptr)
            throw std::runtime_error("Native algorithm has been destroyed");
        BlockMatch& alg = BoofConcurrency::max_threads() > 1 ? *native->concurrent : *native->single;
        alg.process(env, jleft, jright, jdisparity, jscore);
    }
}

/// The JNI functions of NativeDisparityBlockMatch. PREFIX is the Java class's JNI prefix, e.g.
/// Java_org_boofcpp_disparity_NativeDisparityBlockMatch, FACTORY the variant's FactoryStereoDisparity and FACTORY_MT
/// its FactoryStereoDisparity_MT. C++ exceptions become Java exceptions
#define BOOFCPP_DISPARITY_BLOCK_MATCH_JNI(PREFIX, FACTORY, FACTORY_MT) \
JNIEXPORT void JNICALL PREFIX##_nativeinit( JNIEnv* env, jobject obj, jobject jconfig, jint image_type ) { \
    try { \
        disparity_jni::NativeBlockMatch* alg = disparity_jni::create<FACTORY, FACTORY_MT>(env, jconfig, image_type); \
        static const jfieldID native_ptr = class_field_id(env, obj, "nativePtr", "J"); \
        env->SetLongField(obj, native_ptr, (jlong)alg); \
    } catch (...) { \
        throw_java_exception(env); \
    } \
} \
JNIEXPORT void JNICALL PREFIX##_nativedestroy( JNIEnv* env, jobject obj ) { \
    try { \
        static const jfieldID native_ptr = class_field_id(env, obj, "nativePtr", "J"); \
        delete (disparity_jni::NativeBlockMatch*)env->GetLongField(obj, native_ptr); \
        env->SetLongField(obj, native_ptr, 0); \
    } catch (...) { \
        throw_java_exception(env); \
    } \
} \
JNIEXPORT void JNICALL PREFIX##_nativeprocess( JNIEnv* env, jobject obj, jobject jleft, jobject jright, \
                                              jobject jdisparity, jobject jscore ) { \
    try { \
        static const jfieldID native_ptr = class_field_id(env, obj, "nativePtr", "J"); \
        disparity_jni::process_any(env, (disparity_jni::NativeBlockMatch*)env->GetLongField(obj, native_ptr), jleft, \
                                   jright, jdisparity, jscore); \
    } catch (...) { \
        throw_java_exception(env); \
    } \
}

#endif
