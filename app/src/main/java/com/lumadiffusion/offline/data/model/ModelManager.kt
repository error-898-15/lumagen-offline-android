package com.lumadiffusion.offline.data.model

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.lumadiffusion.offline.engine.NativeDiffusionBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

data class InstalledModelInfo(
    val filePath: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256Hex: String,
    val headerValid: Boolean
)

data class RamSnapshot(
    val totalMb: Int,
    val availableMb: Int,
    val usedMb: Int,
    val appRssMb: Int,
    val lowMemory: Boolean
)

class ModelManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("lumagen_model_prefs", Context.MODE_PRIVATE)
    private val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    private val targetFile = File(modelsDir, "sdxs-512-q4_k.gguf")

    fun getInstalledModel(): InstalledModelInfo? {
        if (!targetFile.exists() || targetFile.length() < MIN_MODEL_BYTES) {
            return null
        }
        val sha = prefs.getString(KEY_MODEL_SHA256, "") ?: ""
        val name = prefs.getString(KEY_MODEL_NAME, targetFile.name) ?: targetFile.name
        val headerOk = NativeDiffusionBridge.validateGgufHeader(targetFile.absolutePath)
        if (!headerOk) return null
        return InstalledModelInfo(
            filePath = targetFile.absolutePath,
            fileName = name,
            sizeBytes = targetFile.length(),
            sha256Hex = sha,
            headerValid = true
        )
    }

    suspend fun importModelFromUri(
        uri: Uri,
        expectedSha256: String?,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit
    ): Result<InstalledModelInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "sdxs-512-q4_k.gguf"
            var totalBytes = -1L

            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0) totalBytes = cursor.getLong(sizeIdx)
                }
            }

            val tempFile = File(modelsDir, "importing.tmp")
            if (tempFile.exists()) tempFile.delete()

            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(1024 * 1024) // 1 MB streaming buffer
            var copied = 0L

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        copied += read
                        onProgress(copied, totalBytes)
                    }
                    output.fd.sync()
                }
            } ?: error("Unable to open selected model file.")

            if (copied < MIN_MODEL_BYTES) {
                tempFile.delete()
                error("File is too small (${copied / (1024 * 1024)} MB). Expected ~600-700 MB quantized GGUF model.")
            }

            if (!NativeDiffusionBridge.validateGgufHeader(tempFile.absolutePath)) {
                tempFile.delete()
                error("Invalid GGUF file header. Please select a quantized .gguf diffusion model.")
            }

            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            val normalizedExpected = expectedSha256?.trim()?.lowercase().orEmpty()
            if (normalizedExpected.isNotEmpty() && actualSha != normalizedExpected) {
                tempFile.delete()
                error("SHA-256 checksum mismatch.\nExpected: $normalizedExpected\nActual: $actualSha")
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            prefs.edit()
                .putString(KEY_MODEL_SHA256, actualSha)
                .putString(KEY_MODEL_NAME, displayName)
                .apply()

            InstalledModelInfo(
                filePath = targetFile.absolutePath,
                fileName = displayName,
                sizeBytes = targetFile.length(),
                sha256Hex = actualSha,
                headerValid = true
            )
        }
    }

    suspend fun verifyInstalledSha256(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!targetFile.exists()) error("No model installed.")
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(1024 * 1024)
            FileInputStream(targetFile).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            prefs.edit().putString(KEY_MODEL_SHA256, sha).apply()
            sha
        }
    }

    fun deleteInstalledModel() {
        if (targetFile.exists()) targetFile.delete()
        prefs.edit().clear().apply()
    }

    fun readRamSnapshot(): RamSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalMb = (info.totalMem / (1024L * 1024L)).toInt()
        val availMb = (info.availMem / (1024L * 1024L)).toInt()
        val usedMb = (totalMb - availMb).coerceAtLeast(0)
        val rssMb = NativeDiffusionBridge.getProcessRssMb()
        return RamSnapshot(
            totalMb = totalMb,
            availableMb = availMb,
            usedMb = usedMb,
            appRssMb = rssMb,
            lowMemory = info.lowMemory
        )
    }

    companion object {
        // 100 MB safety floor so truncated/wrong files are rejected, while allowing compact Q4 SDXS builds
        private const val MIN_MODEL_BYTES = 100L * 1024L * 1024L
        private const val KEY_MODEL_SHA256 = "model_sha256"
        private const val KEY_MODEL_NAME = "model_name"
    }
}
