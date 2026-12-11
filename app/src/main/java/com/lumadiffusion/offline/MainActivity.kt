package com.lumadiffusion.offline

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lumadiffusion.offline.ui.AppTab
import com.lumadiffusion.offline.ui.MainViewModel
import com.lumadiffusion.offline.ui.components.ChatHistoryDrawerContent
import com.lumadiffusion.offline.ui.components.GenerationSettingsSheet
import com.lumadiffusion.offline.ui.components.RamMonitorBadge
import com.lumadiffusion.offline.ui.screens.ChatScreen
import com.lumadiffusion.offline.ui.screens.GalleryScreen
import com.lumadiffusion.offline.ui.screens.ModelInfoScreen
import com.lumadiffusion.offline.ui.screens.ModelSetupScreen
import com.lumadiffusion.offline.ui.theme.LumaColors
import com.lumadiffusion.offline.ui.theme.LumaGenTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LumaGenTheme {
                LumaGenRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LumaGenRoot(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val installedModel by vm.installedModel.collectAsStateWithLifecycle()
    val ramSnapshot by vm.ramSnapshot.collectAsStateWithLifecycle()
    val activeTab by vm.activeTab.collectAsStateWithLifecycle()
    val threads by vm.threads.collectAsStateWithLifecycle()
    val activeThreadId by vm.activeThreadId.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val galleryImages by vm.galleryImages.collectAsStateWithLifecycle()
    val promptInput by vm.promptInput.collectAsStateWithLifecycle()
    val generationConfig by vm.generationConfig.collectAsStateWithLifecycle()
    val activeProgress by vm.activeProgress.collectAsStateWithLifecycle()
    val isImporting by vm.isImporting.collectAsStateWithLifecycle()
    val importProgress by vm.importProgress.collectAsStateWithLifecycle()
    val copiedMb by vm.copiedMb.collectAsStateWithLifecycle()
    val totalMb by vm.totalMb.collectAsStateWithLifecycle()
    val importError by vm.importError.collectAsStateWithLifecycle()
    val isVerifyingSha by vm.isVerifyingSha.collectAsStateWithLifecycle()

    var showSettingsSheet by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    LaunchedEffect(Unit) {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.POST_NOTIFICATIONS
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.READ_MEDIA_IMAGES
            }
        } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.WRITE_EXTERNAL_STORAGE
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(Unit) {
        vm.toastEvents.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    if (installedModel == null) {
        ModelSetupScreen(
            isImporting = isImporting,
            importProgress = importProgress,
            copiedMb = copiedMb,
            totalMb = totalMb,
            errorMessage = importError,
            onImportModelUri = vm::importModel
        )
        return
    }

    val activeThreadTitle = threads.firstOrNull { it.id == activeThreadId }?.title ?: "LumaGen Chat"

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatHistoryDrawerContent(
                threads = threads,
                activeThreadId = activeThreadId,
                ramSnapshot = ramSnapshot,
                onSelectThread = { tid ->
                    vm.selectThread(tid)
                    scope.launch { drawerState.close() }
                },
                onCreateNewThread = {
                    vm.createNewThread()
                    scope.launch { drawerState.close() }
                },
                onRenameThread = vm::renameThread,
                onDeleteThread = vm::deleteThread
            )
        }
    ) {
        Scaffold(
            containerColor = LumaColors.PureWhite,
            topBar = {
                Column(modifier = Modifier.background(LumaColors.PureWhite)) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = LumaColors.PureWhite,
                            titleContentColor = LumaColors.InkPrimary
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(LumaColors.YellowSoft)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Menu,
                                    contentDescription = "Open chat history drawer",
                                    tint = LumaColors.InkPrimary
                                )
                            }
                        },
                        title = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when (activeTab) {
                                        AppTab.CHAT -> activeThreadTitle
                                        AppTab.GALLERY -> "Gallery"
                                        AppTab.MODEL -> "Model & RAM"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                )
                                RamMonitorBadge(
                                    ram = ramSnapshot,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                        }
                    )
                    HorizontalDivider(color = LumaColors.HairlineBorder)
                }
            },
            bottomBar = {
                Column(modifier = Modifier.background(LumaColors.PureWhite)) {
                    HorizontalDivider(color = LumaColors.HairlineBorder)
                    NavigationBar(
                        containerColor = LumaColors.PureWhite,
                        contentColor = LumaColors.InkPrimary
                    ) {
                        NavigationBarItem(
                            selected = activeTab == AppTab.CHAT,
                            onClick = { vm.selectTab(AppTab.CHAT) },
                            icon = { Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Chat") },
                            label = { Text("Chat", fontWeight = FontWeight.SemiBold) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = LumaColors.InkPrimary,
                                selectedTextColor = LumaColors.InkPrimary,
                                indicatorColor = LumaColors.YellowPrimary,
                                unselectedIconColor = LumaColors.InkMuted,
                                unselectedTextColor = LumaColors.InkMuted
                            )
                        )
                        NavigationBarItem(
                            selected = activeTab == AppTab.GALLERY,
                            onClick = { vm.selectTab(AppTab.GALLERY) },
                            icon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Gallery") },
                            label = { Text("Gallery", fontWeight = FontWeight.SemiBold) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = LumaColors.InkPrimary,
                                selectedTextColor = LumaColors.InkPrimary,
                                indicatorColor = LumaColors.YellowPrimary,
                                unselectedIconColor = LumaColors.InkMuted,
                                unselectedTextColor = LumaColors.InkMuted
                            )
                        )
                        NavigationBarItem(
                            selected = activeTab == AppTab.MODEL,
                            onClick = { vm.selectTab(AppTab.MODEL) },
                            icon = { Icon(Icons.Outlined.Memory, contentDescription = "Model") },
                            label = { Text("Model", fontWeight = FontWeight.SemiBold) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = LumaColors.InkPrimary,
                                selectedTextColor = LumaColors.InkPrimary,
                                indicatorColor = LumaColors.YellowPrimary,
                                unselectedIconColor = LumaColors.InkMuted,
                                unselectedTextColor = LumaColors.InkMuted
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LumaColors.PureWhite)
                    .padding(innerPadding)
            ) {
                // Smooth Material 3 animated tab transition
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        val forward = targetState.ordinal > initialState.ordinal
                        val animSpec = tween<androidx.compose.ui.unit.IntOffset>(
                            durationMillis = 260,
                            easing = FastOutSlowInEasing
                        )
                        val fadeSpec = tween<Float>(durationMillis = 220)
                        (slideInHorizontally(animSpec) { if (forward) it / 4 else -it / 4 } + fadeIn(fadeSpec))
                            .togetherWith(
                                slideOutHorizontally(animSpec) { if (forward) -it / 4 else it / 4 } + fadeOut(fadeSpec)
                            )
                    },
                    label = "tab_transition"
                ) { tab ->
                    when (tab) {
                        AppTab.CHAT -> ChatScreen(
                            messages = messages,
                            promptInput = promptInput,
                            config = generationConfig,
                            activeProgress = activeProgress,
                            onPromptChange = vm::updatePromptInput,
                            onSendPrompt = vm::sendPrompt,
                            onCancelGeneration = vm::cancelGeneration,
                            onOpenSettingsSheet = { showSettingsSheet = true },
                            onSaveToGallery = vm::saveImageToGallery,
                            onShareImage = { path, prompt ->
                                context.startActivity(vm.buildShareIntent(path, prompt))
                            },
                            onReusePrompt = vm::reuseFromMessage
                        )

                        AppTab.GALLERY -> GalleryScreen(
                            images = galleryImages,
                            onSaveToGallery = vm::saveImageToGallery,
                            onShareImage = { path, prompt ->
                                context.startActivity(vm.buildShareIntent(path, prompt))
                            }
                        )

                        AppTab.MODEL -> ModelInfoScreen(
                            modelInfo = installedModel,
                            ramSnapshot = ramSnapshot,
                            isVerifyingSha = isVerifyingSha,
                            onVerifySha = vm::verifyInstalledSha,
                            onReplaceModel = vm::removeInstalledModel
                        )
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        GenerationSettingsSheet(
            config = generationConfig,
            onConfigChange = vm::updateGenerationConfig,
            onDismiss = { showSettingsSheet = false }
        )
    }
}
