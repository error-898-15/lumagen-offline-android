#include "sd_engine.hpp"

#include <android/log.h>
#include <malloc.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <mutex>
#include <sstream>
#include <thread>
#include <type_traits>

#include "stable-diffusion.h"

#define LOG_TAG "LumaGenCpp"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace lumagen {

namespace {

// ---------------------------------------------------------------------------
// Compile-time compatibility layer for stable-diffusion.cpp.
//
// The upstream C API changes often (fields get added / removed, generate_image
// changed its signature). Everything below is detected at compile time so the
// engine builds against both older and newer revisions of stable-diffusion.h.
// Only the long-stable core API is used unconditionally:
//   sd_ctx_params_init / new_sd_ctx / free_sd_ctx
//   sd_img_gen_params_init / generate_image
//   sd_set_log_callback / sd_set_progress_callback
// ---------------------------------------------------------------------------

#define LUMA_DEFINE_OPTIONAL_FIELD_SETTER(field)                                      \
    template <class T, class V>                                                       \
    auto set_##field##_impl(T& p, V v, int) -> decltype((void)(p.field = v), bool()) { \
        p.field = v;                                                                  \
        return true;                                                                  \
    }                                                                                 \
    template <class T, class V>                                                       \
    bool set_##field##_impl(T&, V, long) {                                            \
        return false;                                                                 \
    }                                                                                 \
    template <class T, class V>                                                       \
    bool set_##field(T& p, V v) {                                                     \
        return set_##field##_impl(p, v, 0);                                           \
    }

LUMA_DEFINE_OPTIONAL_FIELD_SETTER(enable_mmap)
LUMA_DEFINE_OPTIONAL_FIELD_SETTER(vae_decode_only)
LUMA_DEFINE_OPTIONAL_FIELD_SETTER(keep_clip_on_cpu)
LUMA_DEFINE_OPTIONAL_FIELD_SETTER(keep_vae_on_cpu)
LUMA_DEFINE_OPTIONAL_FIELD_SETTER(offload_params_to_cpu)
LUMA_DEFINE_OPTIONAL_FIELD_SETTER(diffusion_flash_attn)

// vae_tiling_params.enabled (struct name has been stable, members less so)
template <class T>
auto enable_vae_tiling_impl(T& p, int) -> decltype((void)(p.vae_tiling_params.enabled = true), bool()) {
    p.vae_tiling_params.enabled = true;
    return true;
}
template <class T>
bool enable_vae_tiling_impl(T&, long) {
    return false;
}
template <class T>
bool enable_vae_tiling(T& p) {
    return enable_vae_tiling_impl(p, 0);
}

// LCM models (LCM-Dreamshaper v7) need the "lcm" sampler + "lcm" scheduler, otherwise 4-step
// output is noisy. Enum spellings differ between stable-diffusion.cpp revisions, so use the
// string converters (found via dependent lookup) and silently skip whatever does not exist.
template <class P>
const char* lcm_name(const P&) {
    return "lcm";
}

// Overload priority: highest rank is tried first, the "..." fallback last.
template <int N>
struct LcmRank : LcmRank<N - 1> {};
template <>
struct LcmRank<0> {};

// sampler + scheduler (scheduler converter spelled str_to_schedule)
template <class P>
auto set_lcm_impl(P& p, LcmRank<3>)
    -> decltype((void)(p.sample_params.sample_method = str_to_sample_method(lcm_name(p))),
                (void)(p.sample_params.scheduler = str_to_schedule(lcm_name(p))), bool()) {
    p.sample_params.sample_method = str_to_sample_method(lcm_name(p));
    p.sample_params.scheduler = str_to_schedule(lcm_name(p));
    return true;
}

// sampler + scheduler (scheduler converter spelled str_to_scheduler)
template <class P>
auto set_lcm_impl(P& p, LcmRank<2>)
    -> decltype((void)(p.sample_params.sample_method = str_to_sample_method(lcm_name(p))),
                (void)(p.sample_params.scheduler = str_to_scheduler(lcm_name(p))), bool()) {
    p.sample_params.sample_method = str_to_sample_method(lcm_name(p));
    p.sample_params.scheduler = str_to_scheduler(lcm_name(p));
    return true;
}

// sampler only
template <class P>
auto set_lcm_impl(P& p, LcmRank<1>)
    -> decltype((void)(p.sample_params.sample_method = str_to_sample_method(lcm_name(p))), bool()) {
    p.sample_params.sample_method = str_to_sample_method(lcm_name(p));
    return true;
}

// nothing available in this revision
template <class P>
bool set_lcm_impl(P&, LcmRank<0>) {
    return false;
}

template <class P>
bool set_lcm_sampler(P& p) {
    return set_lcm_impl(p, LcmRank<3>{});
}

// New API: bool generate_image(ctx, params, &images, &count)
template <class Ctx, class Params, class Img>
auto run_generate(Ctx* ctx, const Params* params, Img** images, int* count, int)
    -> decltype(static_cast<bool>(generate_image(ctx, params, images, count)), bool()) {
    return static_cast<bool>(generate_image(ctx, params, images, count));
}

// Old API: sd_image_t* generate_image(ctx, params)  (returns batch_count images)
template <class Ctx, class Params, class Img>
auto run_generate(Ctx* ctx, const Params* params, Img** images, int* count, long)
    -> decltype(static_cast<Img*>(generate_image(ctx, params)), bool()) {
    Img* result = static_cast<Img*>(generate_image(ctx, params));
    *images = result;
    *count = result ? 1 : 0;
    return result != nullptr;
}

// Release images: free_sd_images() on new API, plain free() on old API.
template <class Img>
auto release_images_impl(Img* images, int count, int) -> decltype(free_sd_images(images, count), void()) {
    free_sd_images(images, count);
}
template <class Img>
void release_images_impl(Img* images, int count, long) {
    if (!images) return;
    for (int i = 0; i < count; ++i) {
        std::free(images[i].data);
    }
    std::free(images);
}
template <class Img>
void release_images(Img* images, int count) {
    release_images_impl(images, count, 0);
}

// Cancellation: sd_cancel_generation(ctx, mode) exists only on newer revisions.
// The "any enum" helper lets us pass the first enumerator (SD_CANCEL_ALL == 0)
// without naming it, so older headers simply fall back to a no-op.
struct AnyEnumZero {
    template <class E>
    operator E() const {
        return static_cast<E>(0);
    }
};
template <class Ctx>
auto cancel_ctx_impl(Ctx* ctx, int) -> decltype(sd_cancel_generation(ctx, AnyEnumZero{}), void()) {
    sd_cancel_generation(ctx, AnyEnumZero{});
}
template <class Ctx>
void cancel_ctx_impl(Ctx*, long) {}
template <class Ctx>
void cancel_ctx(Ctx* ctx) {
    cancel_ctx_impl(ctx, 0);
}

// ---------------------------------------------------------------------------

struct CallbackBridgeState {
    ProgressCallback callback;
    int total_steps = 1;
    int peak_rss_mb = 0;
    std::chrono::steady_clock::time_point start_time;
    std::mutex mutex;

    void updatePeakRss(int rss) {
        if (rss > peak_rss_mb) {
            peak_rss_mb = rss;
        }
    }
};

CallbackBridgeState* g_active_state = nullptr;
std::mutex g_state_mutex;

void onSdLogCallback(enum sd_log_level_t level, const char* text, void* /*data*/) {
    if (!text) return;

    if (level == SD_LOG_ERROR) {
        LOGE("%s", text);
    } else if (level == SD_LOG_WARN) {
        LOGW("%s", text);
    } else {
        LOGI("%s", text);
    }

    std::lock_guard<std::mutex> lock(g_state_mutex);
    if (!g_active_state || !g_active_state->callback) return;

    const std::string msg(text);
    const int rss = SdEngine::getProcessRssMb();
    g_active_state->updatePeakRss(rss);

    const float elapsed = std::chrono::duration<float>(
        std::chrono::steady_clock::now() - g_active_state->start_time
    ).count();

    if (msg.find("get_learned_condition") != std::string::npos ||
        msg.find("CLIP") != std::string::npos ||
        msg.find("cond_stage") != std::string::npos) {
        g_active_state->callback(ProgressEvent{
            PipelineStage::CLIP_ENCODE,
            0,
            g_active_state->total_steps,
            elapsed,
            rss,
            "Encoding prompt with CLIP (mmap)"
        });
    } else if (msg.find("decode_first_stage") != std::string::npos ||
               msg.find("VAE") != std::string::npos ||
               msg.find("first_stage") != std::string::npos) {
        g_active_state->callback(ProgressEvent{
            PipelineStage::VAE_DECODE,
            g_active_state->total_steps,
            g_active_state->total_steps,
            elapsed,
            rss,
            "Decoding latent via FP16 tiled VAE"
        });
    }
}

void onSdProgressCallback(int step, int steps, float time, void* data) {
    auto* state = static_cast<CallbackBridgeState*>(data);
    if (!state || !state->callback) return;

    const int rss = SdEngine::getProcessRssMb();
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        state->updatePeakRss(rss);
    }

    const int total = steps > 0 ? steps : state->total_steps;
    state->callback(ProgressEvent{
        PipelineStage::UNET_DENOISE,
        step,
        total,
        time,
        rss,
        "Denoising latent step " + std::to_string(step) + "/" + std::to_string(total)
    });
}

}  // namespace

int SdEngine::getProcessRssMb() {
    std::ifstream status_file("/proc/self/status");
    if (!status_file.is_open()) return 0;

    std::string line;
    while (std::getline(status_file, line)) {
        if (line.rfind("VmRSS:", 0) == 0) {
            std::istringstream iss(line.substr(6));
            long kb = 0;
            iss >> kb;
            return static_cast<int>(kb / 1024);
        }
    }
    return 0;
}

bool SdEngine::validateGgufHeader(const std::string& path) {
    std::ifstream file(path, std::ios::binary);
    if (!file.is_open()) return false;

    char magic[4] = {0, 0, 0, 0};
    uint32_t version = 0;
    file.read(magic, 4);
    file.read(reinterpret_cast<char*>(&version), sizeof(version));
    if (!file.good()) return false;

    const bool magic_ok = (magic[0] == 'G' && magic[1] == 'G' &&
                           magic[2] == 'U' && magic[3] == 'F');
    return magic_ok && version >= 2 && version <= 10;
}

void SdEngine::requestCancel() {
    cancel_requested_.store(true, std::memory_order_release);
    std::lock_guard<std::mutex> lock(ctx_mutex_);
    if (active_ctx_) {
        cancel_ctx(static_cast<sd_ctx_t*>(active_ctx_));
    }
}

void SdEngine::resetCancel() {
    cancel_requested_.store(false, std::memory_order_release);
}

bool SdEngine::isCancelled() const {
    return cancel_requested_.load(std::memory_order_acquire);
}

GenerationResult SdEngine::generate(
    const GenerationRequest& request,
    const ProgressCallback& callback
) {
    GenerationResult out{};
    out.success = false;
    out.cancelled = false;
    out.width = request.width;
    out.height = request.height;

    resetCancel();
    const auto t_start = std::chrono::steady_clock::now();

    if (!validateGgufHeader(request.model_path)) {
        out.error_message = "Invalid or missing GGUF model file.";
        return out;
    }

    const int hw_threads = static_cast<int>(std::thread::hardware_concurrency());
    const int safe_threads = request.threads > 0
        ? request.threads
        : std::clamp(hw_threads / 2, 2, 4);

    CallbackBridgeState bridge_state;
    bridge_state.callback = callback;
    bridge_state.total_steps = std::max(1, request.steps);
    bridge_state.start_time = t_start;
    bridge_state.peak_rss_mb = getProcessRssMb();

    {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        g_active_state = &bridge_state;
    }

    sd_set_log_callback(onSdLogCallback, nullptr);
    sd_set_progress_callback(onSdProgressCallback, &bridge_state);

    if (callback) {
        callback(ProgressEvent{
            PipelineStage::LOADING_MMAP,
            0,
            bridge_state.total_steps,
            0.0f,
            bridge_state.peak_rss_mb,
            "Mapping GGUF weights via mmap (zero heap copy)"
        });
    }

    sd_ctx_t* ctx = nullptr;
    sd_image_t* images = nullptr;
    int image_count = 0;

    do {
        // ---- Context -------------------------------------------------------
        sd_ctx_params_t ctx_params;
        sd_ctx_params_init(&ctx_params);
        const std::string model_path = request.model_path;
        ctx_params.model_path = model_path.c_str();
        ctx_params.n_threads = safe_threads;

        // 4GB RAM survival configuration. Each of these only applies when the
        // linked stable-diffusion.cpp revision still has the field.
        set_enable_mmap(ctx_params, true);
        set_vae_decode_only(ctx_params, true);
        set_keep_clip_on_cpu(ctx_params, true);
        set_keep_vae_on_cpu(ctx_params, true);
        set_offload_params_to_cpu(ctx_params, true);
        set_diffusion_flash_attn(ctx_params, true);

        if (isCancelled()) {
            out.cancelled = true;
            break;
        }

        ctx = new_sd_ctx(&ctx_params);
        if (!ctx) {
            out.error_message = "Failed to initialize SD context (model could not be loaded).";
            break;
        }

        {
            std::lock_guard<std::mutex> lock(ctx_mutex_);
            active_ctx_ = ctx;
        }

        bridge_state.updatePeakRss(getProcessRssMb());

        if (isCancelled()) {
            out.cancelled = true;
            break;
        }

        if (callback) {
            callback(ProgressEvent{
                PipelineStage::CLIP_ENCODE,
                0,
                bridge_state.total_steps,
                std::chrono::duration<float>(std::chrono::steady_clock::now() - t_start).count(),
                getProcessRssMb(),
                "Stage 1/3: Tokenizing & encoding prompt"
            });
        }

        // ---- Image parameters ---------------------------------------------
        sd_img_gen_params_t img_params;
        sd_img_gen_params_init(&img_params);

        const std::string prompt = request.prompt;
        const std::string negative_prompt = request.negative_prompt;

        img_params.prompt = prompt.c_str();
        img_params.negative_prompt = negative_prompt.c_str();
        img_params.width = request.width;
        img_params.height = request.height;
        img_params.seed = request.seed;
        img_params.batch_count = 1;
        img_params.sample_params.sample_steps = bridge_state.total_steps;
        img_params.sample_params.guidance.txt_cfg = request.cfg_scale;
        enable_vae_tiling(img_params);
        if (!set_lcm_sampler(img_params)) {
            LOGW("LCM sampler/scheduler could not be selected in this stable-diffusion.cpp revision");
        }

        // ---- Inference -----------------------------------------------------
        const bool ok = run_generate(ctx, &img_params, &images, &image_count, 0);

        if (isCancelled()) {
            out.cancelled = true;
            break;
        }

        if (!ok || !images || image_count <= 0) {
            out.error_message = "Diffusion inference failed (no image returned).";
            break;
        }

        const sd_image_t& img = images[0];
        if (!img.data || img.width == 0 || img.height == 0) {
            out.error_message = "Generated image buffer was empty.";
            break;
        }

        const size_t pixel_count = static_cast<size_t>(img.width) * static_cast<size_t>(img.height);
        const size_t channels = img.channel > 0 ? static_cast<size_t>(img.channel) : 3u;
        out.rgba_pixels.resize(pixel_count * 4);
        for (size_t i = 0; i < pixel_count; ++i) {
            const uint8_t* src = img.data + i * channels;
            uint8_t r = src[0];
            uint8_t g = channels >= 3 ? src[1] : src[0];
            uint8_t b = channels >= 3 ? src[2] : src[0];
            uint8_t a = channels >= 4 ? src[3] : 255;
            out.rgba_pixels[i * 4 + 0] = r;
            out.rgba_pixels[i * 4 + 1] = g;
            out.rgba_pixels[i * 4 + 2] = b;
            out.rgba_pixels[i * 4 + 3] = a;
        }
        out.width = static_cast<int>(img.width);
        out.height = static_cast<int>(img.height);
        out.success = true;
    } while (false);

    // ---- Cleanup -----------------------------------------------------------
    if (callback) {
        callback(ProgressEvent{
            PipelineStage::RECLAIMING_RAM,
            bridge_state.total_steps,
            bridge_state.total_steps,
            std::chrono::duration<float>(std::chrono::steady_clock::now() - t_start).count(),
            getProcessRssMb(),
            "Freeing native tensors & trimming heap"
        });
    }

    {
        std::lock_guard<std::mutex> lock(ctx_mutex_);
        active_ctx_ = nullptr;
    }

    if (images) release_images(images, image_count);
    if (ctx) free_sd_ctx(ctx);

    // Immediately return freed native pages back to the Android kernel.
    // bionic (Android libc) has no malloc_trim(); it uses mallopt(M_PURGE) instead,
    // and only on versions whose <malloc.h> defines it.
#if defined(__ANDROID__) && defined(M_PURGE)
    mallopt(M_PURGE, 0);
#endif

    sd_set_progress_callback(nullptr, nullptr);
    sd_set_log_callback(nullptr, nullptr);

    {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        g_active_state = nullptr;
    }

    bridge_state.updatePeakRss(getProcessRssMb());
    out.peak_rss_mb = bridge_state.peak_rss_mb;
    out.duration_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - t_start
    ).count();

    LOGI("Generation finished: success=%d cancelled=%d peak_rss=%dMB duration=%lldms",
         out.success ? 1 : 0,
         out.cancelled ? 1 : 0,
         out.peak_rss_mb,
         static_cast<long long>(out.duration_ms));

    return out;
}

}  // namespace lumagen
