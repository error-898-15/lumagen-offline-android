package com.lumadiffusion.offline.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumadiffusion.offline.data.model.InstalledModelInfo
import com.lumadiffusion.offline.data.model.RamSnapshot
import com.lumadiffusion.offline.ui.theme.LumaColors

@Composable
fun ModelInfoScreen(
    modelInfo: InstalledModelInfo?,
    ramSnapshot: RamSnapshot,
    isVerifyingSha: Boolean,
    onVerifySha: () -> Unit,
    onReplaceModel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumaColors.PureWhite)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Model & 4GB RAM Engine",
            style = MaterialTheme.typography.headlineSmall,
            color = LumaColors.InkPrimary
        )

        // Live Memory Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = LumaColors.SoftSurface,
            border = BorderStroke(1.dp, LumaColors.HairlineBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Live System & Native Memory",
                    style = MaterialTheme.typography.titleMedium
                )
                val usageRatio = if (ramSnapshot.totalMb > 0) {
                    ramSnapshot.usedMb.toFloat() / ramSnapshot.totalMb.toFloat()
                } else 0f

                LinearProgressIndicator(
                    progress = { usageRatio.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    color = LumaColors.YellowPrimary,
                    trackColor = LumaColors.PureWhite
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Used: ${ramSnapshot.usedMb} MB",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Free: ${ramSnapshot.availableMb} MB",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "App RSS: ${ramSnapshot.appRssMb} MB",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Text(
                    text = "Engine enforces mmap streaming, CPU parameter offloading, tiled FP16 VAE decode, and immediate malloc_trim(0) reclamation after each reply.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LumaColors.InkSecondary
                )
            }
        }

        // Installed Model Card
        if (modelInfo != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = LumaColors.SoftSurface,
                border = BorderStroke(1.dp, LumaColors.HairlineBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Installed GGUF Package",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "File: ${modelInfo.fileName}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Size: ${modelInfo.sizeBytes / (1024L * 1024L)} MB",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = LumaColors.InkPrimary
                    )
                    Text(
                        text = "SHA-256: ${modelInfo.sha256Hex.ifBlank { "Pending verification" }}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = LumaColors.InkMuted
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Button(
                        onClick = onVerifySha,
                        enabled = !isVerifyingSha,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LumaColors.YellowPrimary,
                            contentColor = LumaColors.InkPrimary
                        )
                    ) {
                        Text(
                            text = if (isVerifyingSha) "Verifying SHA-256..." else "Verify Integrity (SHA-256)",
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = onReplaceModel,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LumaColors.ErrorRed)
                    ) {
                        Text("Remove & Import Different GGUF", color = LumaColors.ErrorRed)
                    }
                }
            }
        }
    }
}
