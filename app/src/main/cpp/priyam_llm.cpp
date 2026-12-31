// Priyam on-device LLM bridge (llama.cpp JNI).
// Model phone ke app-private storage se load hota hai. Koi cloud nahi.
#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <android/log.h>
#include "llama.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "PriyamLLM", __VA_ARGS__)

static llama_model* g_model = nullptr;
static std::mutex g_mutex;

static std::string jstringToStd(JNIEnv* env, jstring s) {
    if (!s) return "";
    const char* chars = env->GetStringUTFChars(s, nullptr);
    std::string out(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(s, chars);
    return out;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_priyam_assistant_LocalLLM_nativeLoadModel(JNIEnv* env, jobject, jstring path) {
    std::lock_guard<std::mutex> lock(g_mutex);
    std::string modelPath = jstringToStd(env, path);
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    llama_backend_init();
    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0; // CPU only: har phone par reliable
    g_model = llama_model_load_from_file(modelPath.c_str(), mparams);
    LOGI("load model %s -> %p", modelPath.c_str(), (void*) g_model);
    return g_model != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_priyam_assistant_LocalLLM_nativeIsLoaded(JNIEnv*, jobject) {
    return g_model != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_priyam_assistant_LocalLLM_nativeUnload(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    LOGI("model unloaded");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_priyam_assistant_LocalLLM_nativeGenerate(JNIEnv* env, jobject, jstring prompt, jint maxTokens) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model) return env->NewStringUTF("");
    std::string text = jstringToStd(env, prompt);

    // Har generate ke liye fresh context: KV cache saaf, context chhota (RAM/heat control)
    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = 2048;
    cparams.n_batch = 512;
    cparams.n_threads = 4;
    cparams.n_threads_batch = 4;
    llama_context* ctx = llama_init_from_model(g_model, cparams);
    if (!ctx) return env->NewStringUTF("");

    const llama_vocab* vocab = llama_model_get_vocab(g_model);

    // Tokenize
    std::vector<llama_token> tokens(text.size() + 16);
    int n = llama_tokenize(vocab, text.c_str(), (int32_t) text.size(),
                           tokens.data(), (int32_t) tokens.size(), true, true);
    if (n < 0) {
        tokens.resize(-n);
        n = llama_tokenize(vocab, text.c_str(), (int32_t) text.size(),
                           tokens.data(), (int32_t) tokens.size(), true, true);
    }
    if (n <= 0) { llama_free(ctx); return env->NewStringUTF(""); }
    tokens.resize(n);

    // Prompt decode (chunks me)
    for (int i = 0; i < n; i += 512) {
        int chunk = std::min(512, n - i);
        llama_batch batch = llama_batch_get_one(tokens.data() + i, chunk);
        if (llama_decode(ctx, batch) != 0) { llama_free(ctx); return env->NewStringUTF(""); }
    }

    // Sampler: temp + top_p (natural jawab)
    llama_sampler* sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(42));

    std::string result;
    for (int i = 0; i < maxTokens; i++) {
        llama_token token = llama_sampler_sample(sampler, ctx, -1);
        if (llama_vocab_is_eog(vocab, token)) break;
        char buf[256];
        int len = llama_token_to_piece(vocab, token, buf, sizeof(buf), 0, true);
        if (len > 0) result.append(buf, len);
        llama_batch batch = llama_batch_get_one(&token, 1);
        if (llama_decode(ctx, batch) != 0) break;
    }

    llama_sampler_free(sampler);
    llama_free(ctx);
    return env->NewStringUTF(result.c_str());
}
