package com.wolfplayz.obsremote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfplayz.obsremote.ui.theme.ObsColors

/** OBS-style dock: title bar with actions + content. */
@Composable
fun Panel(
    title: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsColors.Panel)
            .border(1.dp, ObsColors.Border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsColors.PanelHeader)
                .padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = ObsColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            actions()
        }
        content()
    }
}

/** OBS-style control button: rounded 4dp grey button, colored when active. */
@Composable
fun ObsButton(
    text: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    activeColor: Color = ObsColors.RecordRed,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val background = when {
        !enabled -> ObsColors.ButtonDisabled
        active -> activeColor.copy(alpha = 0.55f)
        else -> ObsColors.Button
    }
    val textColor = when {
        !enabled -> ObsColors.TextSecondary.copy(alpha = 0.5f)
        active -> Color.White
        else -> ObsColors.TextPrimary
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .border(1.dp, if (active) activeColor else ObsColors.Border, RoundedCornerShape(4.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Chip(
    text: String,
    modifier: Modifier = Modifier,
    background: Color = Color(0xAA000000),
    foreground: Color = ObsColors.TextPrimary,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(background)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, color = foreground, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** HH:MM:SS from milliseconds. */
fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return "%02d:%02d:%02d".format(h, m, s)
}

/** Human-readable byte size. */
fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "%.0f KB".format(bytes / 1_000.0)
    else -> "$bytes B"
}
