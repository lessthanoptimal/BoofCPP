#include "boofcv/gradient.h"
#include "boofcv/gradient_mt.h"
#include "JNIBoofCPP.h"

#include <memory>
#include <stdexcept>

using namespace boofcv;

namespace {
    /// DerivativeType's names
    const char* const DERIVATIVE_TYPES[] = {"PREWITT", "SOBEL", "SCHARR", "THREE", "TWO_0", "TWO_1"};

    /// The gradient's single threaded code with one thread, else its _MT code
    template<class Single, class MT, class E, class R>
    void process( const Gray<E>& input, Gray<R>& derivX, Gray<R>& derivY, ImageBorder<E>* border ) {
        if (BoofConcurrency::max_threads() > 1)
            MT::process(input, derivX, derivY, border);
        else
            Single::process(input, derivX, derivY, border);
    }

    /// The gradient of the Java images. No JNI calls once the critical arrays are held
    template<class E, class R>
    void gradient( JNIEnv* env, jobject jtype, jobject jinput, jobject jderivX, jobject jderivY, jboolean has_border,
                   jobject jborder_type, jdouble value ) {
        const int32_t type = java_enum_index(env, jtype, DERIVATIVE_TYPES, 6);
        std::shared_ptr<ImageBorder<E>> border;
        if (has_border)
            border = border_from_java<E>(env, jborder_type, value);

        ImageAndInfo<Gray<E>, JImageInfo> input = wrapCriticalGray<E>(env, jinput);
        ImageAndInfo<Gray<R>, JImageInfo> derivX = wrapCriticalGray<R>(env, jderivX);
        ImageAndInfo<Gray<R>, JImageInfo> derivY = wrapCriticalGray<R>(env, jderivY);
        for (const Gray<R>* deriv : {&derivX.image, &derivY.image}) {
            if (deriv->width != input.image.width || deriv->height != input.image.height)
                throw std::invalid_argument("Derivative isn't the input's shape");
        }

        CriticalArray input_data(env, input.info.jdata, JNI_ABORT);
        CriticalArray derivX_data(env, derivX.info.jdata, 0);
        CriticalArray derivY_data(env, derivY.info.jdata, 0);
        input.image.data = (E*)input_data.data;
        derivX.image.data = (R*)derivX_data.data;
        derivY.image.data = (R*)derivY_data.data;
        Gray<E>& in = input.image;
        Gray<R>& dx = derivX.image;
        Gray<R>& dy = derivY.image;
        switch (type) {
            case 0: process<GradientPrewitt, GradientPrewitt_MT>(in, dx, dy, border.get()); break;
            case 1: process<GradientSobel, GradientSobel_MT>(in, dx, dy, border.get()); break;
            case 2: process<GradientScharr, GradientScharr_MT>(in, dx, dy, border.get()); break;
            case 3: process<GradientThree, GradientThree_MT>(in, dx, dy, border.get()); break;
            case 4: process<GradientTwo0, GradientTwo0_MT>(in, dx, dy, border.get()); break;
            case 5: process<GradientTwo1, GradientTwo1_MT>(in, dx, dy, border.get()); break;
        }
    }
}

extern "C" {
#define BOOFCPP_GRADIENT_JNI(NAME, E, R) \
JNIEXPORT void JNICALL Java_org_boofcpp_derivative_NativeGradient_##NAME( \
        JNIEnv* env, jclass, jobject jtype, jobject jinput, jobject jderivX, jobject jderivY, jboolean has_border, \
        jobject jborder_type, jdouble value ) { \
    jni_call(env, [&] { gradient<E, R>(env, jtype, jinput, jderivX, jderivY, has_border, jborder_type, value); }); \
}

BOOFCPP_GRADIENT_JNI(nativeU8, U8, S16)
BOOFCPP_GRADIENT_JNI(nativeU8S32, U8, S32)
BOOFCPP_GRADIENT_JNI(nativeS16, S16, S16)
BOOFCPP_GRADIENT_JNI(nativeF32, F32, F32)
}
