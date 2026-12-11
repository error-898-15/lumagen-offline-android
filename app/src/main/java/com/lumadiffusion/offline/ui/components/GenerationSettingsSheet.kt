package com.lumadiffusion.offline.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumadiffusion.offline.ui.theme.LumaColors
import kotlin.math.roundToInt
import kotlin.random.Random

data class GenerationConfig(
    val resolution: Int = 512,
    val steps: Int = 1,
    val negativePrompt: String = "blurry, distorted, low quality, artifacts",
    val seed: Long = 42L
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenerationSettingsSheet(
    config: GenerationConfig,
    onConfigChange: (GenerationConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LumaColors.PureWhite,
        contentColor = LumaColors.InkPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Generation Parameters",
                style = MaterialTheme.typography.headlineSmall,
                color = LumaColors.InkPrimary
            )

            // Resolution Selector (384x384 ultra-fast vs 512x512 standard)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Resolution",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ResolutionButtonBox(
                        label = "384 × 384",
                        sublabel = "Ultra-Fast",
                        selected = config.resolution == 384,
                        onClick = { onConfigChange(config.copy(resolution = 384)) },
                        modifier = Modifier.weight(1f)
                    )
                    ResolutionButtonBox(
                        label = "512 × 512",
                        sublabel = "Standard",
                        selected = config.resolution == 512,
                        onClick = { onConfigChange(config.copy(resolution = 512)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Steps Slider (1 to 8, default 1 for SDXS-512)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Denoising Steps",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = LumaColors.YellowSoft,
                        border = BorderStroke(1.dp, LumaColors.YellowPrimary)
                    ) {
                        Text(
                            text = "${config.steps} ${if (config.steps == 1) "step (SDXS)" else "steps"}",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = LumaColors.InkPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Slider(
                    value = config.steps.toFloat(),
                    onValueChange = { onConfigChange(config.copy(steps = it.roundToInt().coerceIn(1, 8))) },
                    valueRange = 1f..8f,
                    steps = 6,
                    colors = SliderDefaults.colors(
                        thumbColor = LumaColors.YellowPrimary,
                        activeTrackColor = LumaColors.YellowPrimary,
                        inactiveTrackColor = LumaColors.SubtleSurface
                    )
                )
            }

            // Negative Prompt
            OutlinedTextField(
                value = config.negativePrompt,
                onValueChange = { onConfigChange(config.copy(negativePrompt = it)) },
                label = { Text("Negative Prompt") },
                placeholder = { Text("Things to avoid in the image...") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            // Seed Input + Randomize Yellow Button Box
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = config.seed.toString(),
                    onValueChange = { text ->
                        val parsed = text.filter { it.isDigit() }.take(10).toLongOrNull() ?: 0L
                        onConfigChange(config.copy(seed = parsed))
                    },
                    label = { Text("Seed") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )

                Button(
                    onClick = {
                        onConfigChange(config.copy(seed = Random.nextLong(1L, 999_999_999L)))
                    },
                    modifier = Modifier.height(54.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LumaColors.YellowPrimary,
                        contentColor = LumaColors.InkPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Casino,
                        contentDescription = "Randomize seed",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Random", fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LumaColors.YellowPrimary,
                    contentColor = LumaColors.InkPrimary
                )
            ) {
                Text("Done", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun ResolutionButtonBox(
    label: String,
    sublabel: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (selected) {
        Button(
            onClick = onClick,
            modifier = modifier.height(54.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = LumaColors.YellowPrimary,
                contentColor = LumaColors.InkPrimary
            ),
            contentPadding = PaddingValues(horizontal = 12.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(sublabel, fontSize = 11.sp, color = LumaColors.InkPrimary)
            }
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.height(54.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, LumaColors.HairlineBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = LumaColors.SoftSurface,
                contentColor = LumaColors.InkPrimary
            ),
            contentPadding = PaddingValues(horizontal = 12.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(sublabel, fontSize = 11.sp, color = LumaColors.InkMuted)
            }
        }
    }
}
