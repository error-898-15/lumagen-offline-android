package com.lumadiffusion.offline.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lumadiffusion.offline.data.db.AppDatabase
import com.lumadiffusion.offline.data.db.ChatMessageEntity
import com.lumadiffusion.offline.data.db.ChatThreadEntity
import com.lumadiffusion.offline.data.model.InstalledModelInfo
import com.lumadiffusion.offline.data.model.ModelManager
import com.lumadiffusion.offline.data.model.RamSnapshot
import com.lumadiffusion.offline.data.repository.ChatRepository
import com.lumadiffusion.offline.service.ActiveGenerationProgress
import com.lumadiffusion.offline.service.ImageGenForegroundService
import com.lumadiffusion.offline.ui.components.GenerationConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppTab {
    CHAT,
    GALLERY,
    MODEL
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val repo = ChatRepository(application, db.chatDao())
    private val modelManager = ModelManager(application)

    private val _installedModel = MutableStateFlow(modelManager.getInstalledModel())
    val installedModel: StateFlow<InstalledModelInfo?> = _installedModel.asStateFlow()

    private val _ramSnapshot = MutableStateFlow(modelManager.readRamSnapshot())
    val ramSnapshot: StateFlow<RamSnapshot> = _ramSnapshot.asStateFlow()

    private val _activeTab = MutableStateFlow(AppTab.CHAT)
    val activeTab: StateFlow<AppTab> = _activeTab.asStateFlow()

    private val _activeThreadId = MutableStateFlow<Long?>(null)
    val activeThreadId: StateFlow<Long?> = _activeThreadId.asStateFlow()

    private val _promptInput = MutableStateFlow("")
    val promptInput: StateFlow<String> = _promptInput.asStateFlow()

    private val _generationConfig = MutableStateFlow(GenerationConfig())
    val generationConfig: StateFlow<GenerationConfig> = _generationConfig.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _importProgress = MutableStateFlow(0f)
    val importProgress: StateFlow<Float> = _importProgress.asStateFlow()

    private val _copiedMb = MutableStateFlow(0L)
    val copiedMb: StateFlow<Long> = _copiedMb.asStateFlow()

    private val _totalMb = MutableStateFlow(-1L)
    val totalMb: StateFlow<Long> = _totalMb.asStateFlow()

    private val _importError = MutableStateFlow<String?>(null)
    val importError: StateFlow<String?> = _importError.asStateFlow()

    private val _isVerifyingSha = MutableStateFlow(false)
    val isVerifyingSha: StateFlow<Boolean> = _isVerifyingSha.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastEvents = _toastEvents.asSharedFlow()

    val activeProgress: StateFlow<ActiveGenerationProgress?> = ImageGenForegroundService.activeProgress

    val threads: StateFlow<List<ChatThreadEntity>> = repo.observeThreads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val messages: StateFlow<List<ChatMessageEntity>> = _activeThreadId
        .flatMapLatest { tid ->
            if (tid == null) flowOf(emptyList()) else repo.observeMessages(tid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val galleryImages: StateFlow<List<ChatMessageEntity>> = repo.observeGalleryImages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            threads.collect { list ->
                if (list.isEmpty()) {
                    val createdId = repo.createThread("First Image Chat")
                    _activeThreadId.value = createdId
                } else if (_activeThreadId.value == null || list.none { it.id == _activeThreadId.value }) {
                    _activeThreadId.value = list.first().id
                }
            }
        }

        viewModelScope.launch {
            while (isActive) {
                _ramSnapshot.value = modelManager.readRamSnapshot()
                delay(750L)
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _activeTab.value = tab
    }

    fun selectThread(threadId: Long) {
        _activeThreadId.value = threadId
        _activeTab.value = AppTab.CHAT
    }

    fun createNewThread() {
        viewModelScope.launch {
            val id = repo.createThread("New Image Chat")
            _activeThreadId.value = id
            _activeTab.value = AppTab.CHAT
        }
    }

    fun renameThread(threadId: Long, title: String) {
        viewModelScope.launch {
            repo.renameThread(threadId, title)
        }
    }

    fun deleteThread(threadId: Long) {
        viewModelScope.launch {
            repo.deleteThread(threadId)
        }
    }

    fun updatePromptInput(value: String) {
        _promptInput.value = value
    }

    fun updateGenerationConfig(config: GenerationConfig) {
        _generationConfig.value = config
    }

    fun reuseFromMessage(message: ChatMessageEntity) {
        _promptInput.value = message.prompt
        _generationConfig.value = GenerationConfig(
            resolution = message.resolution,
            steps = message.steps,
            negativePrompt = message.negativePrompt,
            seed = message.seed
        )
        _activeTab.value = AppTab.CHAT
    }

    fun sendPrompt() {
        val model = _installedModel.value ?: return
        val prompt = _promptInput.value.trim()
        if (prompt.isEmpty() || activeProgress.value != null) return

        val cfg = _generationConfig.value
        _promptInput.value = ""

        viewModelScope.launch {
            val threadId = _activeThreadId.value ?: repo.createThread(prompt.take(36)).also {
                _activeThreadId.value = it
            }

            val assistantMsgId = repo.enqueuePromptPair(
                threadId = threadId,
                prompt = prompt,
                negativePrompt = cfg.negativePrompt.trim(),
                resolution = cfg.resolution,
                steps = cfg.steps,
                seed = cfg.seed
            )

            ImageGenForegroundService.start(
                context = getApplication(),
                messageId = assistantMsgId,
                threadId = threadId,
                modelPath = model.filePath,
                prompt = prompt,
                negativePrompt = cfg.negativePrompt.trim(),
                width = cfg.resolution,
                height = cfg.resolution,
                steps = cfg.steps,
                seed = cfg.seed
            )
        }
    }

    fun cancelGeneration() {
        ImageGenForegroundService.cancel(getApplication())
    }

    fun importModel(uri: Uri, expectedSha: String?) {
        if (_isImporting.value) return
        _isImporting.value = true
        _importError.value = null
        _importProgress.value = 0f
        _copiedMb.value = 0L
        _totalMb.value = -1L

        viewModelScope.launch {
            val result = modelManager.importModelFromUri(uri, expectedSha) { copied, total ->
                _copiedMb.value = copied / (1024L * 1024L)
                _totalMb.value = if (total > 0) total / (1024L * 1024L) else -1L
                _importProgress.value = if (total > 0) copied.toFloat() / total.toFloat() else 0.35f
            }

            result.onSuccess { installed ->
                _installedModel.value = installed
                _toastEvents.tryEmit("Model verified (${installed.sizeBytes / (1024L * 1024L)} MB)")
            }.onFailure { err ->
                _importError.value = err.message ?: "Failed to import GGUF model."
            }
            _isImporting.value = false
        }
    }

    fun verifyInstalledSha() {
        if (_isVerifyingSha.value) return
        _isVerifyingSha.value = true
        viewModelScope.launch {
            modelManager.verifyInstalledSha256()
                .onSuccess { sha ->
                    _installedModel.value = modelManager.getInstalledModel()
                    _toastEvents.tryEmit("SHA-256 verified: ${sha.take(12)}...")
                }
                .onFailure { err ->
                    _toastEvents.tryEmit(err.message ?: "Verification failed.")
                }
            _isVerifyingSha.value = false
        }
    }

    fun removeInstalledModel() {
        modelManager.deleteInstalledModel()
        _installedModel.value = null
    }

    fun saveImageToGallery(imagePath: String) {
        viewModelScope.launch {
            repo.saveImageToGallery(imagePath)
                .onSuccess { fileName ->
                    _toastEvents.tryEmit("Saved to Pictures/LumaGen Offline/$fileName")
                }
                .onFailure { err ->
                    _toastEvents.tryEmit(err.message ?: "Failed to save image.")
                }
        }
    }

    fun buildShareIntent(imagePath: String, prompt: String): Intent {
        return repo.buildShareIntent(imagePath, prompt)
    }
}
