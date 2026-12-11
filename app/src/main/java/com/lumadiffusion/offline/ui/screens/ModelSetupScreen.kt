package com.lumadiffusion.offline.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumadiffusion.offline.ui.theme.LumaColors

@Composable
fun ModelSetupScreen(
    isImporting: Boolean,
    importProgress: Float,
    copiedMb: Long,
    totalMb: Long,
    errorMessage: String?,
    onImportModelUri: (Uri, String?) -> Unit
) {
    var expectedSha by remember { mutableStateOf("") }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportModelUri(uri, expectedSha.takeIf { it.isNotBlank() })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumaColors.PureWhite)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.size(72.dp),
            shape = RoundedCornerShape(18.dp),
            color = LumaColors.YellowPrimary
        ) {
            Icon(
                imageVector = Icons.Outlined.VerifiedUser,
                contentDescription = "Offline GGUF Setup",
                tint = LumaColors.InkPrimary,
                modifier = Modifier.padding(18.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Import Quantized Diffusion Model",
            style = MaterialTheme.typography.headlineSmall,
            color = LumaColors.InkPrimary
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Select your ~650 MB SDXS-512 GGUF package once. It is copied into private app storage, verified by SHA-256, and streamed via mmap to run smoothly on 4 GB RAM.",
            style = MaterialTheme.typography.bodyMedium,
            color = LumaColors.InkSecondary
        )

        Spacer(modifier = Modifier.height(24.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = LumaColors.SoftSurface,
            border = BorderStroke(1.dp, LumaColors.HairlineBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "4 GB RAM Survival Specs",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "• Quantized UNet + CLIP (Q4_K / Q4_0)\n• FP16 Tiled VAE Decoder for true colors\n• 1-step distilled inference · < 1.4 GB peak RSS",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LumaColors.InkSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = expectedSha,
            onValueChange = { expectedSha = it },
            label = { Text("Expected SHA-256 (optional)") },
            placeholder = { Text("Paste checksum from convert_and_quantize.py") },
            singleLine = true,
            enabled = !isImporting,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )

        Spacer(modifier = Modifier.height(20.dp))

        if (isImporting) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = LumaColors.YellowSoft,
                border = BorderStroke(1.dp, LumaColors.YellowPrimary)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Importing & Computing SHA-256...",
                        fontWeight = FontWeight.SemiBold,
                        color = LumaColors.InkPrimary
                    )
                    LinearProgressIndicator(
                        progress = { importProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp),
                        color = LumaColors.YellowPressed,
                        trackColor = LumaColors.PureWhite
                    )
                    val totalLabel = if (totalMb > 0) " / $totalMb MB" else ""
                    Text(
                        text = "$copiedMb MB$totalLabel",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = LumaColors.InkSecondary
                    )
                }
            }
        } else {
            Button(
                onClick = {
                    openDocumentLauncher.launch(arrayOf("*/*"))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LumaColors.YellowPrimary,
                    contentColor = LumaColors.InkPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.FileOpen,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Select .gguf Model File",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = LumaColors.PureWhite,
                border = BorderStroke(1.dp, LumaColors.ErrorRed)
            ) {
                Text(
                    text = errorMessage,
                    color = LumaColors.ErrorRed,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
    }
}
