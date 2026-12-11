#include <jni.h>

#include <string>

#include "sd_engine.hpp"

namespace {

lumagen::SdEngine g_engine;

std::string jstringToStdString(JNIEnv* env, jstring jstr) {
    if (!jstr) return "";
    const char* chars = env->GetStringUTFChars(jstr, nullptr);
    if (!chars) return "";
    std::string result(chars);
    env->ReleaseStringUTFChars(jstr, chars);
    return result;
}

}  // namespace

extern "C" {

JNIEXPORT jint JNICALL
Java_com_lumadiffusion_offline_engine_NativeDiffusionBridge_nativeGetProcessRssMb(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    return static_cast<jint>(lumagen::SdEngine::getProcessRssMb());
}

JNIEXPORT jboolean JNICALL
Java_com_lumadiffusion_offline_engine_NativeDiffusionBridge_nativeValidateGgufHeader(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring modelPath
) {
    const std::string path = jstringToStdString(env, modelPath);
    return lumagen::SdEngine::validateGgufHeader(path) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_lumadiffusion_offline_engine_NativeDiffusionBridge_nativeCancelGeneration(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    g_engine.requestCancel();
}

JNIEXPORT jobject JNICALL
Java_com_lumadiffusion_offline_engine_NativeDiffusionBridge_nativeGenerateImage(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring modelPath,
    jstring prompt,
    jstring negativePrompt,
    jint width,
    jint height,
    jint steps,
    jlong seed,
    jfloat cfgScale,
    jint threads,
    jobject callbackObj
) {
    jclass callbackClass = callbackObj ? env->GetObjectClass(callbackObj) : nullptr;
    jmethodID onProgressMethod = callbackClass
        ? env->GetMethodID(callbackClass, "onProgress", "(IIIFILjava/lang/String;)V")
        : nullptr;

    lumagen::GenerationRequest req;
    req.model_path = jstringToStdString(env, modelPath);
    req.prompt = jstringToStdString(env, prompt);
    req.negative_prompt = jstringToStdString(env, negativePrompt);
    req.width = static_cast<int>(width);
    req.height = static_cast<int>(height);
    req.steps = static_cast<int>(steps);
    req.seed = static_cast<int64_t>(seed);
    req.cfg_scale = static_cast<float>(cfgScale);
    req.threads = static_cast<int>(threads);

    lumagen::GenerationResult res = g_engine.generate(
        req,
        [env, callbackObj, onProgressMethod](const lumagen::ProgressEvent& ev) {
            if (!callbackObj || !onProgressMethod) return;
            jstring jmsg = env->NewStringUTF(ev.message.c_str());
            env->CallVoidMethod(
                callbackObj,
                onProgressMethod,
                static_cast<jint>(ev.stage),
                static_cast<jint>(ev.step),
                static_cast<jint>(ev.total_steps),
                static_cast<jfloat>(ev.elapsed_sec),
                static_cast<jint>(ev.rss_mb),
                jmsg
            );
            if (jmsg) env->DeleteLocalRef(jmsg);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
            }
        }
    );

    if (callbackClass) env->DeleteLocalRef(callbackClass);

    jclass resultClass = env->FindClass("com/lumadiffusion/offline/engine/NativeGenerationResult");
    jmethodID ctor = env->GetMethodID(
        resultClass,
        "<init>",
        "(ZZIIIJ[BLjava/lang/String;)V"
    );

    jbyteArray jpixels = nullptr;
    if (res.success && !res.rgba_pixels.empty()) {
        jpixels = env->NewByteArray(static_cast<jsize>(res.rgba_pixels.size()));
        if (jpixels) {
            env->SetByteArrayRegion(
                jpixels,
                0,
                static_cast<jsize>(res.rgba_pixels.size()),
                reinterpret_cast<const jbyte*>(res.rgba_pixels.data())
            );
        }
    }

    jstring jerror = env->NewStringUTF(res.error_message.c_str());

    jobject jresult = env->NewObject(
        resultClass,
        ctor,
        res.success ? JNI_TRUE : JNI_FALSE,
        res.cancelled ? JNI_TRUE : JNI_FALSE,
        static_cast<jint>(res.width),
        static_cast<jint>(res.height),
        static_cast<jint>(res.peak_rss_mb),
        static_cast<jlong>(res.duration_ms),
        jpixels,
        jerror
    );

    if (jpixels) env->DeleteLocalRef(jpixels);
    if (jerror) env->DeleteLocalRef(jerror);
    env->DeleteLocalRef(resultClass);

    return jresult;
}

}  // extern "C"
