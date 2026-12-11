package com.lumadiffusion.offline.engine

interface InferenceCallback {
    fun onProgress(
        stage: Int,
        step: Int,
        totalSteps: Int,
        elapsedSec: Float,
        rssMb: Int,
        message: String
    )
}

data class NativeGenerationResult(
    val success: Boolean,
    val cancelled: Boolean,
    val width: Int,
    val height: Int,
    val peakRssMb: Int,
    val durationMs: Long,
    val rgbaPixels: ByteArray?,
    val errorMessage: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NativeGenerationResult) return false
        return success == other.success &&
            cancelled == other.cancelled &&
            width == other.width &&
            height == other.height &&
            peakRssMb == other.peakRssMb &&
            durationMs == other.durationMs &&
            rgbaPixels.contentEquals(other.rgbaPixels) &&
            errorMessage == other.errorMessage
    }

    override fun hashCode(): Int {
        var result = success.hashCode()
        result = 31 * result + cancelled.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + peakRssMb
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + (rgbaPixels?.contentHashCode() ?: 0)
        result = 31 * result + errorMessage.hashCode()
        return result
    }
}

object NativeDiffusionBridge {
    init {
        System.loadLibrary("sd_mobile_engine")
    }

    private external fun nativeGetProcessRssMb(): Int
    private external fun nativeValidateGgufHeader(modelPath: String): Boolean
    private external fun nativeCancelGeneration()
    private external fun nativeGenerateImage(
        modelPath: String,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        steps: Int,
        seed: Long,
        cfgScale: Float,
        threads: Int,
        callback: InferenceCallback
    ): NativeGenerationResult

    fun getProcessRssMb(): Int = nativeGetProcessRssMb()

    fun validateGgufHeader(modelPath: String): Boolean = nativeValidateGgufHeader(modelPath)

    fun cancelGeneration() = nativeCancelGeneration()

    fun generateImage(
        modelPath: String,
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        steps: Int,
        seed: Long,
        cfgScale: Float,
        threads: Int = 0,
        callback: InferenceCallback
    ): NativeGenerationResult {
        return nativeGenerateImage(
            modelPath = modelPath,
            prompt = prompt,
            negativePrompt = negativePrompt,
            width = width,
            height = height,
            steps = steps,
            seed = seed,
            cfgScale = cfgScale,
            threads = threads,
            callback = callback
        )
    }
}
