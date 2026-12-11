package com.lumadiffusion.offline.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumadiffusion.offline.data.db.ChatMessageEntity
import com.lumadiffusion.offline.service.ActiveGenerationProgress
import com.lumadiffusion.offline.ui.components.GenerationConfig
import com.lumadiffusion.offline.ui.theme.LumaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val STARTER_PROMPTS = listOf(
    "Sunlit botanical greenhouse with glass arches, crisp editorial photo",
    "Minimalist ceramic vase on white oak table, soft morning shadows",
    "Isometric cozy mountain cabin in autumn mist, warm lantern glow"
)

@Composable
fun ChatScreen(
    messages: List<ChatMessageEntity>,
    promptInput: String,
    config: GenerationConfig,
    activeProgress: ActiveGenerationProgress?,
    onPromptChange: (String) -> Unit,
    onSendPrompt: () -> Unit,
    onCancelGeneration: () -> Unit,
    onOpenSettingsSheet: () -> Unit,
    onSaveToGallery: (String) -> Unit,
    onShareImage: (String, String) -> Unit,
    onReusePrompt: (ChatMessageEntity) -> Unit
) {
    val listState = rememberLazyListState()
    var previewImagePath by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(messages.size, activeProgress?.step) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumaColors.PureWhite)
            .imePadding()
    ) {
        if (messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    modifier = Modifier.size(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = LumaColors.YellowPrimary
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = LumaColors.InkPrimary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Describe an image to create",
                    style = MaterialTheme.typography.headlineSmall,
                    color = LumaColors.InkPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Generated 100% offline with mmap SDXS-512. Tap a prompt starter or type your own below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LumaColors.InkSecondary
                )
                Spacer(modifier = Modifier.height(20.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    STARTER_PROMPTS.forEach { starter ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPromptChange(starter) },
                            shape = RoundedCornerShape(14.dp),
                            color = LumaColors.SoftSurface,
                            border = BorderStroke(1.dp, LumaColors.HairlineBorder)
                        ) {
                            Text(
                                text = starter,
                                style = MaterialTheme.typography.bodyMedium,
                                color = LumaColors.InkPrimary,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn() + slideInVertically { it / 4 }
                    ) {
                        if (msg.role == "USER") {
                            UserPromptBubble(message = msg)
                        } else {
                            AssistantReplyCard(
                                message = msg,
                                activeProgress = activeProgress?.takeIf { it.messageId == msg.id },
                                onCancel = onCancelGeneration,
                                onImageClick = { previewImagePath = it },
                                onSaveToGallery = onSaveToGallery,
                                onShareImage = onShareImage,
                                onReusePrompt = onReusePrompt
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = LumaColors.HairlineBorder)

        // Composer Bar on pure white surface with yellow button boxes
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(LumaColors.PureWhite)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${config.resolution}×${config.resolution} · ${config.steps} step${if (config.steps > 1) "s" else ""} · Seed ${config.seed}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = LumaColors.InkMuted
                )
                if (config.negativePrompt.isNotBlank()) {
                    Text(
                        text = "Negative filter active",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = LumaColors.InkSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenSettingsSheet,
                    modifier = Modifier.size(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LumaColors.YellowSoft,
                        contentColor = LumaColors.InkPrimary
                    ),
                    border = BorderStroke(1.dp, LumaColors.YellowPrimary),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "Generation settings",
                        modifier = Modifier.size(22.dp)
                    )
                }

                OutlinedTextField(
                    value = promptInput,
                    onValueChange = onPromptChange,
                    placeholder = { Text("Ask LumaGen to create an image...") },
                    maxLines = 4,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = LumaColors.SoftSurface,
                        unfocusedContainerColor = LumaColors.SoftSurface,
                        focusedBorderColor = LumaColors.YellowPressed,
                        unfocusedBorderColor = LumaColors.HairlineBorder,
                        focusedTextColor = LumaColors.InkPrimary,
                        unfocusedTextColor = LumaColors.InkPrimary
                    )
                )

                val canSend = promptInput.isNotBlank() && activeProgress == null
                Button(
                    onClick = onSendPrompt,
                    enabled = canSend,
                    modifier = Modifier.size(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LumaColors.YellowPrimary,
                        contentColor = LumaColors.InkPrimary,
                        disabledContainerColor = LumaColors.SubtleSurface,
                        disabledContentColor = LumaColors.InkMuted
                    ),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = "Generate image",
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }

    previewImagePath?.let { path ->
        FullscreenImageDialog(
            imagePath = path,
            onDismiss = { previewImagePath = null }
        )
    }
}

@Composable
private fun UserPromptBubble(message: ChatMessageEntity) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 310.dp),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = 18.dp,
                bottomEnd = 4.dp
            ),
            color = LumaColors.YellowBubble,
            border = BorderStroke(1.dp, LumaColors.YellowPrimary)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = message.prompt,
                    style = MaterialTheme.typography.bodyLarge,
                    color = LumaColors.InkPrimary
                )
                Text(
                    text = "${message.resolution}px · ${message.steps} step${if (message.steps > 1) "s" else ""} · Seed ${message.seed}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = LumaColors.InkSecondary
                )
            }
        }
    }
}

@Composable
private fun AssistantReplyCard(
    message: ChatMessageEntity,
    activeProgress: ActiveGenerationProgress?,
    onCancel: () -> Unit,
    onImageClick: (String) -> Unit,
    onSaveToGallery: (String) -> Unit,
    onShareImage: (String, String) -> Unit,
    onReusePrompt: (ChatMessageEntity) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 336.dp),
            shape = RoundedCornerShape(
                topStart = 4.dp,
                topEnd = 18.dp,
                bottomStart = 18.dp,
                bottomEnd = 18.dp
            ),
            color = LumaColors.SoftSurface,
            border = BorderStroke(1.dp, LumaColors.HairlineBorder)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (message.status) {
                    "RUNNING", "QUEUED" -> {
                        val step = activeProgress?.step ?: 0
                        val total = (activeProgress?.totalSteps ?: message.steps).coerceAtLeast(1)
                        val stageLabel = activeProgress?.stageMessage ?: "Starting offline inference..."
                        val rssMb = activeProgress?.rssMb ?: 0

                        Text(
                            text = stageLabel,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = LumaColors.InkPrimary
                        )

                        LinearProgressIndicator(
                            progress = {
                                when {
                                    activeProgress == null -> 0.08f
                                    activeProgress.stage <= 1 -> 0.25f
                                    activeProgress.stage == 2 -> (0.25f + 0.55f * (step.toFloat() / total)).coerceIn(0.25f, 0.85f)
                                    else -> 0.92f
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = LumaColors.YellowPrimary,
                            trackColor = LumaColors.PureWhite
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Step $step/$total${if (rssMb > 0) " · ${rssMb}MB RSS" else ""}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = LumaColors.InkMuted
                            )
                            OutlinedButton(
                                onClick = onCancel,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, LumaColors.ErrorRed),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("Cancel", fontSize = 12.sp, color = LumaColors.ErrorRed)
                            }
                        }
                    }

                    "COMPLETED" -> {
                        val path = message.imagePath
                        val bitmap by produceState<Bitmap?>(initialValue = null, key1 = path) {
                            value = withContext(Dispatchers.IO) {
                                if (!path.isNullOrBlank() && File(path).exists()) {
                                    BitmapFactory.decodeFile(path)
                                } else null
                            }
                        }

                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap!!.asImageBitmap(),
                                contentDescription = message.prompt,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { if (path != null) onImageClick(path) }
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(LumaColors.PureWhite),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Image file unavailable", color = LumaColors.InkMuted)
                            }
                        }

                        val sec = String.format("%.1fs", message.durationMs / 1000f)
                        Text(
                            text = "Done in $sec · Peak ${message.peakRssMb}MB RSS · ${message.resolution}px",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = LumaColors.InkMuted
                        )

                        if (path != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onSaveToGallery(path) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = LumaColors.YellowPrimary,
                                        contentColor = LumaColors.InkPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = "Save",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Save", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }

                                Button(
                                    onClick = { onShareImage(path, message.prompt) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = LumaColors.YellowSoft,
                                        contentColor = LumaColors.InkPrimary
                                    ),
                                    border = BorderStroke(1.dp, LumaColors.YellowPrimary),
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Share,
                                        contentDescription = "Share",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Share", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }

                                OutlinedButton(
                                    onClick = { onReusePrompt(message) },
                                    modifier = Modifier.height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, LumaColors.HairlineBorder),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Replay,
                                        contentDescription = "Reuse prompt",
                                        tint = LumaColors.InkPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    "CANCELLED" -> {
                        Text(
                            text = "Generation cancelled.",
                            color = LumaColors.WarningAmber,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    else -> {
                        Text(
                            text = message.errorText ?: "Generation failed.",
                            color = LumaColors.ErrorRed,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FullscreenImageDialog(
    imagePath: String,
    onDismiss: () -> Unit
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = imagePath) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(imagePath)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LumaColors.PureWhite)
                .padding(16.dp)
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = "Fullscreen preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .align(Alignment.Center)
                )
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LumaColors.YellowPrimary,
                    contentColor = LumaColors.InkPrimary
                ),
                contentPadding = PaddingValues(0.dp)
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Close preview")
            }
        }
    }
}
