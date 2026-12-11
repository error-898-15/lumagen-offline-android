package com.lumadiffusion.offline.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import androidx.core.app.NotificationCompat
import com.lumadiffusion.offline.MainActivity
import com.lumadiffusion.offline.R
import com.lumadiffusion.offline.data.db.AppDatabase
import com.lumadiffusion.offline.data.repository.ChatRepository
import com.lumadiffusion.offline.engine.InferenceCallback
import com.lumadiffusion.offline.engine.NativeDiffusionBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ActiveGenerationProgress(
    val messageId: Long,
    val threadId: Long,
    val stage: Int,
    val step: Int,
    val totalSteps: Int,
    val elapsedSec: Float,
    val rssMb: Int,
    val stageMessage: String
)

class ImageGenForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var workerThread: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            NativeDiffusionBridge.cancelGeneration()
            return START_NOT_STICKY
        }

        val messageId = intent?.getLongExtra(EXTRA_MESSAGE_ID, -1L) ?: -1L
        val threadId = intent?.getLongExtra(EXTRA_THREAD_ID, -1L) ?: -1L
        val modelPath = intent?.getStringExtra(EXTRA_MODEL_PATH).orEmpty()
        val prompt = intent?.getStringExtra(EXTRA_PROMPT).orEmpty()
        val negativePrompt = intent?.getStringExtra(EXTRA_NEGATIVE_PROMPT).orEmpty()
        val width = intent?.getIntExtra(EXTRA_WIDTH, 512) ?: 512
        val height = intent?.getIntExtra(EXTRA_HEIGHT, 512) ?: 512
        val steps = intent?.getIntExtra(EXTRA_STEPS, 1) ?: 1
        val seed = intent?.getLongExtra(EXTRA_SEED, 42L) ?: 42L

        if (messageId <= 0L || modelPath.isBlank() || prompt.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(
            NOTIFICATION_ID,
            buildNotification("Preparing offline engine...", 0, steps, 0)
        )

        _activeProgress.value = ActiveGenerationProgress(
            messageId = messageId,
            threadId = threadId,
            stage = 0,
            step = 0,
            totalSteps = steps,
            elapsedSec = 0f,
            rssMb = NativeDiffusionBridge.getProcessRssMb(),
            stageMessage = "Mapping quantized GGUF weights (mmap)"
        )

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "LumaGenOffline::InferenceWakeLock"
        ).apply {
            acquire(10 * 60 * 1000L)
        }

        // Dedicated 8 MB native stack thread prevents GGML tensor graph stack overflow on ARM64
        workerThread = Thread(
            null,
            {
                Process.setThreadPriority(Process.THREAD_PRIORITY_MORE_FAVORABLE)
                val db = AppDatabase.getInstance(applicationContext)
                val dao = db.chatDao()
                val repo = ChatRepository(applicationContext, dao)
                val notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

                try {
                    val cfgScale = if (steps <= 2) 1.0f else 1.5f
                    val result = NativeDiffusionBridge.generateImage(
                        modelPath = modelPath,
                        prompt = prompt,
                        negativePrompt = negativePrompt,
                        width = width,
                        height = height,
                        steps = steps,
                        seed = seed,
                        cfgScale = cfgScale,
                        threads = 0,
                        callback = object : InferenceCallback {
                            override fun onProgress(
                                stage: Int,
                                step: Int,
                                totalSteps: Int,
                                elapsedSec: Float,
                                rssMb: Int,
                                message: String
                            ) {
                                _activeProgress.value = ActiveGenerationProgress(
                                    messageId = messageId,
                                    threadId = threadId,
                                    stage = stage,
                                    step = step,
                                    totalSteps = totalSteps,
                                    elapsedSec = elapsedSec,
                                    rssMb = rssMb,
                                    stageMessage = message
                                )
                                notifManager.notify(
                                    NOTIFICATION_ID,
                                    buildNotification(message, step, totalSteps, rssMb)
                                )
                            }
                        }
                    )

                    serviceScope.launch {
                        if (result.cancelled) {
                            dao.updateGenerationResult(
                                messageId = messageId,
                                status = "CANCELLED",
                                imagePath = null,
                                errorText = "Generation cancelled by user.",
                                durationMs = result.durationMs,
                                peakRssMb = result.peakRssMb
                            )
                        } else if (result.success && result.rgbaPixels != null) {
                            val savedPath = repo.saveRgbaAsPng(
                                messageId = messageId,
                                width = result.width,
                                height = result.height,
                                rgbaPixels = result.rgbaPixels
                            )
                            dao.updateGenerationResult(
                                messageId = messageId,
                                status = "COMPLETED",
                                imagePath = savedPath,
                                errorText = null,
                                durationMs = result.durationMs,
                                peakRssMb = result.peakRssMb
                            )
                        } else {
                            dao.updateGenerationResult(
                                messageId = messageId,
                                status = "FAILED",
                                imagePath = null,
                                errorText = result.errorMessage.ifBlank { "Native inference error." },
                                durationMs = result.durationMs,
                                peakRssMb = result.peakRssMb
                            )
                        }
                        _activeProgress.value = null
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                } catch (t: Throwable) {
                    serviceScope.launch {
                        dao.updateGenerationResult(
                            messageId = messageId,
                            status = "FAILED",
                            imagePath = null,
                            errorText = t.message ?: "Unexpected native exception.",
                            durationMs = 0L,
                            peakRssMb = NativeDiffusionBridge.getProcessRssMb()
                        )
                        _activeProgress.value = null
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                } finally {
                    if (wakeLock.isHeld) {
                        wakeLock.release()
                    }
                }
            },
            "sd_inference_worker",
            8 * 1024 * 1024L
        ).apply { start() }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                getString(R.string.gen_channel_id),
                getString(R.string.gen_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.gen_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        stageText: String,
        step: Int,
        totalSteps: Int,
        rssMb: Int
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, ImageGenForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPending = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ramSuffix = if (rssMb > 0) " · ${rssMb} MB RSS" else ""
        return NotificationCompat.Builder(this, getString(R.string.gen_channel_id))
            .setContentTitle("Generating Image Offline$ramSuffix")
            .setContentText(stageText)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(totalSteps.coerceAtLeast(1), step.coerceIn(0, totalSteps.coerceAtLeast(1)), step == 0)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPending)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.lumadiffusion.offline.action.START"
        const val ACTION_CANCEL = "com.lumadiffusion.offline.action.CANCEL"

        const val EXTRA_MESSAGE_ID = "extra_message_id"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_MODEL_PATH = "extra_model_path"
        const val EXTRA_PROMPT = "extra_prompt"
        const val EXTRA_NEGATIVE_PROMPT = "extra_negative_prompt"
        const val EXTRA_WIDTH = "extra_width"
        const val EXTRA_HEIGHT = "extra_height"
        const val EXTRA_STEPS = "extra_steps"
        const val EXTRA_SEED = "extra_seed"

        private val _activeProgress = MutableStateFlow<ActiveGenerationProgress?>(null)
        val activeProgress: StateFlow<ActiveGenerationProgress?> = _activeProgress.asStateFlow()

        fun start(
            context: Context,
            messageId: Long,
            threadId: Long,
            modelPath: String,
            prompt: String,
            negativePrompt: String,
            width: Int,
            height: Int,
            steps: Int,
            seed: Long
        ) {
            val intent = Intent(context, ImageGenForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MESSAGE_ID, messageId)
                putExtra(EXTRA_THREAD_ID, threadId)
                putExtra(EXTRA_MODEL_PATH, modelPath)
                putExtra(EXTRA_PROMPT, prompt)
                putExtra(EXTRA_NEGATIVE_PROMPT, negativePrompt)
                putExtra(EXTRA_WIDTH, width)
                putExtra(EXTRA_HEIGHT, height)
                putExtra(EXTRA_STEPS, steps)
                putExtra(EXTRA_SEED, seed)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancel(context: Context) {
            val intent = Intent(context, ImageGenForegroundService::class.java).apply {
                action = ACTION_CANCEL
            }
            context.startService(intent)
        }
    }
}
