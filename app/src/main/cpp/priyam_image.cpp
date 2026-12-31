// Priyam on-device image generation bridge (stable-diffusion.cpp JNI).
// Model phone ke app-private storage se load hota hai. Koi cloud nahi.
// Engine alag .so me hai taaki llama.cpp ke ggml symbols se takraav na ho.
#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <cstring>
#include <android/log.h>
#include "stable-diffusion.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "PriyamImage", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "PriyamImage", __VA_ARGS__)

static sd_ctx_t* g_ctx = nullptr;
static std::mutex g_gen_mutex;
static std::string g_last_error;
static JavaVM* g_vm = nullptr;
static jobject g_callback_obj = nullptr; // ImageEngine object (global ref)

static std::string jstr(JNIEnv* env, jstring s) {
    if (!s) return "";
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

static void progress_cb(const sd_generation_progress_t* p, void* /*data*/) {
    if (!p || !g_vm || !g_callback_obj) return;
    if (!p->stage || std::strcmp(p->stage, "sampling") != 0) return;
    JNIEnv* env = nullptr;
    bool attached = false;
    if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return;
        attached = true;
    }
    jclass cls = env->GetObjectClass(g_callback_obj);
    jmethodID mid = cls ? env->GetMethodID(cls, "onNativeProgress", "(II)V") : nullptr;
    if (mid) env->CallVoidMethod(g_callback_obj, mid,
                                 (jint) p->completed, (jint) p->total);
    if (env->ExceptionCheck()) env->ExceptionClear();
    if (cls) env->DeleteLocalRef(cls);
    if (attached) g_vm->DetachCurrentThread();
}

static bool fail(const char* what) {
    const char* err = sd_get_last_error();
    g_last_error = std::string(what) + (err && err[0] ? std::string(": ") + err : "");
    LOGE("%s", g_last_error.c_str());
    return false;
}

// RGB bytes (width*height*3) return karta hai, fail par null. initRgb null = txt2img,
// warna img2img (init image ko strength ke hisaab se badlo — Face Preserve ke liye kam strength).
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_priyam_assistant_ImageEngine_nativeGenerate(
        JNIEnv* env, jobject thiz, jstring modelPath, jstring prompt, jstring negative,
        jint width, jint height, jint steps, jfloat cfg, jlong seed,
        jbyteArray initRgb, jint initW, jint initH, jfloat strength) {
    std::lock_guard<std::mutex> lock(g_gen_mutex);
    g_last_error.clear();
    env->GetJavaVM(&g_vm);
    if (g_callback_obj) env->DeleteGlobalRef(g_callback_obj);
    g_callback_obj = env->NewGlobalRef(thiz);

    std::string model = jstr(env, modelPath);
    std::string pos = jstr(env, prompt);
    std::string neg = jstr(env, negative);

    sd_ctx_opt_t* ctx_opt = sd_ctx_opt_create();
    sd_img_gen_opt_t* img_opt = nullptr;
    sd_result_t* result = nullptr;
    jbyteArray out = nullptr;

    if (!ctx_opt) { fail("ctx opt"); goto cleanup; }
    if (sd_opt_set_string(ctx_opt, "model_path", model.c_str()) != SD_STATUS_OK ||
        sd_opt_set_int(ctx_opt, "n_threads", 4) != SD_STATUS_OK ||
        sd_opt_set_bool(ctx_opt, "run_once", true) != SD_STATUS_OK ||
        sd_opt_set_bool(ctx_opt, "enable_mmap", true) != SD_STATUS_OK) {
        fail("ctx options"); goto cleanup;
    }
    if (sd_ctx_create(ctx_opt, &g_ctx) != SD_STATUS_OK || !g_ctx) {
        fail("model load"); goto cleanup;
    }
    {
        sd_progress_options_t popts{};
        popts.console_progress = false;
        popts.preview.mode = "none";
        popts.preview.interval = 0;
        sd_ctx_set_progress_callback(g_ctx, progress_cb, nullptr, &popts);
    }

    img_opt = sd_img_gen_opt_create();
    if (!img_opt) { fail("image opt"); goto cleanup; }
    if (sd_opt_set_string(img_opt, "prompt", pos.c_str()) != SD_STATUS_OK ||
        sd_opt_set_string(img_opt, "negative_prompt", neg.c_str()) != SD_STATUS_OK ||
        sd_opt_set_int(img_opt, "width", width) != SD_STATUS_OK ||
        sd_opt_set_int(img_opt, "height", height) != SD_STATUS_OK ||
        sd_opt_set_int(img_opt, "seed", (int64_t) seed) != SD_STATUS_OK ||
        sd_opt_set_int(img_opt, "sample.steps", steps) != SD_STATUS_OK ||
        sd_opt_set_string(img_opt, "sample.method", "lcm") != SD_STATUS_OK ||
        sd_opt_set_string(img_opt, "sample.scheduler", "lcm") != SD_STATUS_OK ||
        sd_opt_set_float(img_opt, "sample.guidance.txt_cfg", (double) cfg) != SD_STATUS_OK) {
        fail("image options"); goto cleanup;
    }

    if (initRgb && initW > 0 && initH > 0) {
        jsize len = env->GetArrayLength(initRgb);
        if (len >= initW * initH * 3) {
            std::vector<uint8_t> planar((size_t) initW * initH * 3);
            std::vector<uint8_t> interleaved((size_t) initW * initH * 3);
            env->GetByteArrayRegion(initRgb, 0, (jsize) interleaved.size(),
                                    reinterpret_cast<jbyte*>(interleaved.data()));
            // interleaved RGB -> planar [C,W,H]
            for (int y = 0; y < initH; y++)
                for (int x = 0; x < initW; x++)
                    for (int c = 0; c < 3; c++)
                        planar[((size_t) c * initH + y) * initW + x] =
                            interleaved[((size_t) y * initW + x) * 3 + c];
            int64_t shape[3] = {3, initW, initH};
            sd_tensor_t* tensor = sd_tensor_create(SD_TENSOR_U8, 3, shape,
                                                   planar.data(), planar.size());
            if (tensor) {
                sd_opt_set_tensor(img_opt, "init_image", tensor);
                sd_opt_set_float(img_opt, "strength", (double) strength);
                sd_tensor_free(tensor);
            }
        }
    }

    {
        sd_status_t st = sd_generate_image(g_ctx, img_opt, &result);
        if (st != SD_STATUS_OK || !result) {
            fail(st == SD_STATUS_CANCELLED ? "cancelled" : "generation");
            goto cleanup;
        }
    }
    if (sd_result_get_image_count(result) < 1) { fail("no image"); goto cleanup; }
    {
        const sd_tensor_t* img = sd_result_get_image(result, 0);
        if (!img || sd_tensor_rank(img) < 3) { fail("bad image"); goto cleanup; }
        int64_t channels = sd_tensor_dim(img, 0);
        int64_t w = sd_tensor_dim(img, 1);
        int64_t h = sd_tensor_dim(img, 2);
        const uint8_t* data = static_cast<const uint8_t*>(sd_tensor_data(img));
        if (!data || w <= 0 || h <= 0 || channels < 3) { fail("bad pixels"); goto cleanup; }
        // planar [C,W,H] -> interleaved RGB
        std::vector<uint8_t> rgb((size_t) w * h * 3);
        for (int64_t y = 0; y < h; y++)
            for (int64_t x = 0; x < w; x++)
                for (int c = 0; c < 3; c++)
                    rgb[((size_t) y * w + x) * 3 + c] =
                        data[((size_t) c * h + y) * w + x];
        out = env->NewByteArray((jsize) rgb.size());
        if (out) env->SetByteArrayRegion(out, 0, (jsize) rgb.size(),
                                         reinterpret_cast<const jbyte*>(rgb.data()));
        LOGI("image ready %lldx%lld", (long long) w, (long long) h);
    }

cleanup:
    if (result) sd_result_free(result);
    if (img_opt) sd_opt_free(img_opt);
    if (ctx_opt) sd_opt_free(ctx_opt);
    if (g_ctx) { sd_ctx_free(g_ctx); g_ctx = nullptr; } // RAM turant free
    return out;
}

extern "C" JNIEXPORT void JNICALL
Java_com_priyam_assistant_ImageEngine_nativeCancel(JNIEnv*, jobject) {
    if (g_ctx) sd_cancel_generation(g_ctx, SD_CANCEL_ALL);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_priyam_assistant_ImageEngine_nativeLastError(JNIEnv* env, jobject) {
    return env->NewStringUTF(g_last_error.c_str());
}
