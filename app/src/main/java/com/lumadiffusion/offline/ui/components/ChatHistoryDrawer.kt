package com.lumadiffusion.offline.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumadiffusion.offline.data.db.ChatThreadEntity
import com.lumadiffusion.offline.data.model.RamSnapshot
import com.lumadiffusion.offline.ui.theme.LumaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatHistoryDrawerContent(
    threads: List<ChatThreadEntity>,
    activeThreadId: Long?,
    ramSnapshot: RamSnapshot,
    onSelectThread: (Long) -> Unit,
    onCreateNewThread: () -> Unit,
    onRenameThread: (Long, String) -> Unit,
    onDeleteThread: (Long) -> Unit
) {
    var threadToRename by remember { mutableStateOf<ChatThreadEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    ModalDrawerSheet(
        modifier = Modifier.width(308.dp),
        drawerContainerColor = LumaColors.PureWhite,
        drawerContentColor = LumaColors.InkPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .background(LumaColors.PureWhite)
                .padding(16.dp)
        ) {
            Text(
                text = "LumaGen Offline",
                style = MaterialTheme.typography.headlineSmall,
                color = LumaColors.InkPrimary
            )
            Text(
                text = "100% On-Device Diffusion Chat",
                style = MaterialTheme.typography.bodyMedium,
                color = LumaColors.InkMuted
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onCreateNewThread,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LumaColors.YellowPrimary,
                    contentColor = LumaColors.InkPrimary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "New Chat",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "New Chat Thread",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "Saved Chat History (${threads.size})",
                style = MaterialTheme.typography.labelLarge,
                color = LumaColors.InkSecondary
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(threads, key = { it.id }) { thread ->
                    val isSelected = thread.id == activeThreadId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectThread(thread.id) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) LumaColors.YellowSoft else LumaColors.SoftSurface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) LumaColors.YellowPrimary else LumaColors.HairlineBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChatBubbleOutline,
                                contentDescription = null,
                                tint = LumaColors.InkPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = thread.title,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = LumaColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = dateFormat.format(Date(thread.updatedAt)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LumaColors.InkMuted
                                )
                            }
                            IconButton(
                                onClick = {
                                    renameInput = thread.title
                                    threadToRename = thread
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Rename thread",
                                    tint = LumaColors.InkSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (threads.size > 1) {
                                IconButton(
                                    onClick = { onDeleteThread(thread.id) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete thread",
                                        tint = LumaColors.InkSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = LumaColors.HairlineBorder)
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Device Memory Telemetry",
                style = MaterialTheme.typography.labelLarge,
                color = LumaColors.InkSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            RamMonitorBadge(
                ram = ramSnapshot,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "App RSS: ${ramSnapshot.appRssMb} MB · Target < 1400 MB",
                style = MaterialTheme.typography.labelSmall,
                color = LumaColors.InkMuted
            )
        }
    }

    threadToRename?.let { target ->
        AlertDialog(
            onDismissRequest = { threadToRename = null },
            containerColor = LumaColors.PureWhite,
            title = { Text("Rename Chat Thread", fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("Thread Title") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameThread(target.id, renameInput)
                        threadToRename = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LumaColors.YellowPrimary,
                        contentColor = LumaColors.InkPrimary
                    )
                ) {
                    Text("Save", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { threadToRename = null }) {
                    Text("Cancel", color = LumaColors.InkPrimary)
                }
            }
        )
    }
}
