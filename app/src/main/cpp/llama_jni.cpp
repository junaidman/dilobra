// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
// JNI bridge to llama.cpp for local LiquidAI/LFM2.5-350M-GGUF inference with live token streaming.
#include <jni.h>
#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <vector>

#ifdef DILOBRA_HAS_LLAMA_CPP
#include "llama.h"
#endif

namespace {

std::mutex g_mutex;
std::atomic<bool> g_cancel{false};

#ifdef DILOBRA_HAS_LLAMA_CPP
llama_model* g_model = nullptr;
llama_context* g_ctx = nullptr;
const llama_vocab* g_vocab = nullptr;

void free_locked() {
    if (g_ctx) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    g_vocab = nullptr;
}
#endif

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_duckduckgo_app_browser_localai_LocalAiNative_isAvailable(JNIEnv*, jclass) {
#ifdef DILOBRA_HAS_LLAMA_CPP
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jboolean JNICALL
Java_com_duckduckgo_app_browser_localai_LocalAiNative_loadModel(
    JNIEnv* env,
    jclass,
    jstring path_j,
    jint context_size,
    jint threads
) {
#ifdef DILOBRA_HAS_LLAMA_CPP
    if (!path_j) return JNI_FALSE;
    const char* path_c = env->GetStringUTFChars(path_j, nullptr);
    if (!path_c) return JNI_FALSE;
    std::string path(path_c);
    env->ReleaseStringUTFChars(path_j, path_c);

    std::lock_guard<std::mutex> lock(g_mutex);
    free_locked();
    llama_backend_init();

    llama_model_params mparams = llama_model_default_params();
    mparams.use_mmap = true;
    g_model = llama_model_load_from_file(path.c_str(), mparams);
    if (!g_model) return JNI_FALSE;

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = context_size > 256 ? static_cast<uint32_t>(context_size) : 2048u;
    cparams.n_threads = threads > 0 ? threads : 4;
    cparams.n_threads_batch = cparams.n_threads;
    g_ctx = llama_init_from_model(g_model, cparams);
    if (!g_ctx) {
        free_locked();
        return JNI_FALSE;
    }
    g_vocab = llama_model_get_vocab(g_model);
    return JNI_TRUE;
#else
    (void) env;
    (void) path_j;
    (void) context_size;
    (void) threads;
    return JNI_FALSE;
#endif
}

JNIEXPORT void JNICALL
Java_com_duckduckgo_app_browser_localai_LocalAiNative_unloadModel(JNIEnv*, jclass) {
#ifdef DILOBRA_HAS_LLAMA_CPP
    g_cancel.store(true);
    std::lock_guard<std::mutex> lock(g_mutex);
    free_locked();
#endif
}

JNIEXPORT void JNICALL
Java_com_duckduckgo_app_browser_localai_LocalAiNative_cancel(JNIEnv*, jclass) {
    g_cancel.store(true);
}

JNIEXPORT jboolean JNICALL
Java_com_duckduckgo_app_browser_localai_LocalAiNative_generateStream(
    JNIEnv* env,
    jclass,
    jstring prompt_j,
    jint max_tokens,
    jfloat temperature,
    jobject callback
) {
#ifdef DILOBRA_HAS_LLAMA_CPP
    if (!prompt_j || !callback) return JNI_FALSE;
    const char* prompt_c = env->GetStringUTFChars(prompt_j, nullptr);
    if (!prompt_c) return JNI_FALSE;
    std::string prompt(prompt_c);
    env->ReleaseStringUTFChars(prompt_j, prompt_c);

    jclass cb_cls = env->GetObjectClass(callback);
    jmethodID on_token = env->GetMethodID(cb_cls, "onToken", "(Ljava/lang/String;)V");
    if (!on_token) return JNI_FALSE;

    g_cancel.store(false);
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_ctx || !g_model || !g_vocab) return JNI_FALSE;

    llama_memory_clear(llama_get_memory(g_ctx), true);

    const int n_prompt_max = static_cast<int>(prompt.size()) + 16;
    std::vector<llama_token> tokens(n_prompt_max);
    int n_prompt = llama_tokenize(
        g_vocab,
        prompt.c_str(),
        static_cast<int32_t>(prompt.size()),
        tokens.data(),
        n_prompt_max,
        true,
        true
    );
    if (n_prompt <= 0) return JNI_FALSE;
    tokens.resize(n_prompt);

    llama_batch batch = llama_batch_get_one(tokens.data(), n_prompt);
    if (llama_decode(g_ctx, batch) != 0) return JNI_FALSE;

    auto sparams = llama_sampler_chain_default_params();
    llama_sampler* smpl = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature > 0.0f ? temperature : 0.3f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    const int limit = max_tokens > 16 ? max_tokens : 512;
    std::string pending_utf8;
    for (int i = 0; i < limit && !g_cancel.load(); ++i) {
        llama_token tok = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(g_vocab, tok)) break;

        char buf[128];
        int n = llama_token_to_piece(g_vocab, tok, buf, sizeof(buf), 0, false);
        if (n > 0) {
            pending_utf8.append(buf, static_cast<size_t>(n));
            // Stop on ChatML turn terminator if emitted as plain text.
            if (pending_utf8.find("<|im_end|>") != std::string::npos) break;
            jstring piece = env->NewStringUTF(pending_utf8.c_str());
            if (piece) {
                env->CallVoidMethod(callback, on_token, piece);
                env->DeleteLocalRef(piece);
                pending_utf8.clear();
            }
        }

        batch = llama_batch_get_one(&tok, 1);
        if (llama_decode(g_ctx, batch) != 0) break;
    }

    llama_sampler_free(smpl);
    return JNI_TRUE;
#else
    (void) env;
    (void) prompt_j;
    (void) max_tokens;
    (void) temperature;
    (void) callback;
    return JNI_FALSE;
#endif
}

} // extern "C"
