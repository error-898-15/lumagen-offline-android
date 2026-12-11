#pragma once

#include <atomic>
#include <cstdint>
#include <functional>
#include <mutex>
#include <string>
#include <vector>

namespace lumagen {

enum class PipelineStage : int {
    LOADING_MMAP = 0,
    CLIP_ENCODE = 1,
    UNET_DENOISE = 2,
    VAE_DECODE = 3,
    RECLAIMING_RAM = 4
};

struct ProgressEvent {
    PipelineStage stage;
    int step;
    int total_steps;
    float elapsed_sec;
    int rss_mb;
    std::string message;
};

struct GenerationRequest {
    std::string model_path;
    std::string prompt;
    std::string negative_prompt;
    int width;
    int height;
    int steps;
    int64_t seed;
    float cfg_scale;
    int threads;
};

struct GenerationResult {
    bool success;
    bool cancelled;
    int width;
    int height;
    int peak_rss_mb;
    int64_t duration_ms;
    std::vector<uint8_t> rgba_pixels;
    std::string error_message;
};

using ProgressCallback = std::function<void(const ProgressEvent&)>;

class SdEngine {
public:
    SdEngine() = default;
    ~SdEngine() = default;

    GenerationResult generate(
        const GenerationRequest& request,
        const ProgressCallback& callback
    );

    void requestCancel();
    void resetCancel();
    bool isCancelled() const;

    static int getProcessRssMb();
    static bool validateGgufHeader(const std::string& path);

private:
    std::atomic<bool> cancel_requested_{false};

    // Opaque pointer to the live sd_ctx_t (only valid while generate() runs).
    // Guarded by ctx_mutex_ so requestCancel() can never touch a freed context.
    std::mutex ctx_mutex_;
    void* active_ctx_ = nullptr;
};

}  // namespace lumagen
