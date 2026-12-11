package com.lumadiffusion.offline.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumadiffusion.offline.data.model.RamSnapshot
import com.lumadiffusion.offline.ui.theme.LumaColors

@Composable
fun RamMonitorBadge(
    ram: RamSnapshot,
    modifier: Modifier = Modifier
) {
    val isHighRss = ram.appRssMb > 1200 || ram.lowMemory
    val badgeBg = if (isHighRss) LumaColors.YellowSoft else LumaColors.SoftSurface
    val borderCol = if (isHighRss) LumaColors.WarningAmber else LumaColors.HairlineBorder

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = badgeBg,
        border = BorderStroke(1.dp, borderCol)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Memory,
                contentDescription = "RAM usage",
                tint = if (isHighRss) LumaColors.WarningAmber else LumaColors.InkSecondary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "${ram.usedMb}MB / ${ram.availableMb}MB free",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = LumaColors.InkPrimary
            )
        }
    }
}
