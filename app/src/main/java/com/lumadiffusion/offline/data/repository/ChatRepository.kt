package com.lumadiffusion.offline.data.repository

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.lumadiffusion.offline.data.db.ChatDao
import com.lumadiffusion.offline.data.db.ChatMessageEntity
import com.lumadiffusion.offline.data.db.ChatThreadEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer

class ChatRepository(
    private val context: Context,
    private val chatDao: ChatDao
) {
    private val imagesDir = File(context.filesDir, "images").apply { mkdirs() }

    fun observeThreads(): Flow<List<ChatThreadEntity>> = chatDao.observeThreads()

    fun observeMessages(threadId: Long): Flow<List<ChatMessageEntity>> =
        chatDao.observeMessages(threadId)

    fun observeGalleryImages(): Flow<List<ChatMessageEntity>> =
        chatDao.observeCompletedImages()

    suspend fun createThread(title: String = "New Image Chat"): Long {
        val now = System.currentTimeMillis()
        return chatDao.insertThread(
            ChatThreadEntity(
                title = title,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun renameThread(threadId: Long, newTitle: String) {
        val clean = newTitle.trim().ifEmpty { "Untitled Chat" }.take(48)
        chatDao.updateThreadMeta(threadId, clean, System.currentTimeMillis())
    }

    suspend fun deleteThread(threadId: Long) {
        chatDao.deleteThread(threadId)
    }

    suspend fun enqueuePromptPair(
        threadId: Long,
        prompt: String,
        negativePrompt: String,
        resolution: Int,
        steps: Int,
        seed: Long
    ): Long {
        val now = System.currentTimeMillis()
        val existingCount = chatDao.countMessagesInThread(threadId)
        if (existingCount == 0) {
            val autoTitle = prompt.trim().replace("\n", " ").take(36)
                .ifEmpty { "Image Chat" }
            chatDao.updateThreadMeta(threadId, autoTitle, now)
        } else {
            chatDao.touchThread(threadId, now)
        }

        chatDao.insertMessage(
            ChatMessageEntity(
                threadId = threadId,
                role = "USER",
                prompt = prompt,
                negativePrompt = negativePrompt,
                resolution = resolution,
                steps = steps,
                seed = seed,
                status = "COMPLETED",
                createdAt = now
            )
        )

        return chatDao.insertMessage(
            ChatMessageEntity(
                threadId = threadId,
                role = "ASSISTANT",
                prompt = prompt,
                negativePrompt = negativePrompt,
                resolution = resolution,
                steps = steps,
                seed = seed,
                status = "RUNNING",
                createdAt = now + 1
            )
        )
    }

    suspend fun saveRgbaAsPng(
        messageId: Long,
        width: Int,
        height: Int,
        rgbaPixels: ByteArray
    ): String = withContext(Dispatchers.IO) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rgbaPixels))
        val outFile = File(imagesDir, "lumagen_${messageId}_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            fos.flush()
        }
        bitmap.recycle()
        outFile.absolutePath
    }

    suspend fun saveImageToGallery(imagePath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(imagePath)
            if (!source.exists()) error("Generated image file not found.")

            val fileName = "LumaGen_${System.currentTimeMillis()}.png"
            val resolver = context.contentResolver

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/LumaGen Offline"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Failed to create MediaStore gallery entry.")

            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(source).use { input ->
                    input.copyTo(out)
                }
            } ?: error("Unable to write image to MediaStore.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            }
            fileName
        }
    }

    fun buildShareIntent(imagePath: String, prompt: String): Intent {
        val file = File(imagePath)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, prompt)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share generated image")
    }
}
