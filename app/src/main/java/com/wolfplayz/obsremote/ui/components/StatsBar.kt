package com.wolfplayz.obsremote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import com.wolfplayz.obsremote.data.model.ConnStatus
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.ui.theme.ObsColors
import kotlinx.coroutines.delay

/** Bottom status bar mirroring OBS's: timers, CPU, FPS, disk space. */
@Composable
fun StatsBar(state: ObsState, modifier: Modifier = Modifier) {
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            tick = android.os.SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val now = tick
    val connected = state.status == ConnStatus.CONNECTED

    Row(
        modifier = modifier
            .height(26.dp)
            .background(Color(0xFF171717))
            .border(1.dp, ObsColors.Border)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.record.active) {
            StatusDot(ObsColors.RecordRed)
            Spacer(Modifier.width(4.dp))
            Text(
                text = "REC " + formatDuration(state.record.timing.current(now)) +
                    if (state.record.paused) " ⏸" else "",
                color = ObsColors.RecordRed,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(10.dp))
        }

        if (state.stream.active) {
            StatusDot(if (state.stream.reconnecting) ObsColors.Amber else ObsColors.LiveRed)
            Spacer(Modifier.width(4.dp))
            Text(
                text = "LIVE " + formatDuration(state.stream.timing.current(now)),
                color = if (state.stream.reconnecting) ObsColors.Amber else ObsColors.LiveRed,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(10.dp))
        }

        if (state.replay.active) {
            StatusDot(ObsColors.Amber)
            Spacer(Modifier.width(4.dp))
            Text("REPLAY", color = ObsColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
        }

        if (state.vcam.active) {
            StatusDot(ObsColors.Teal)
            Spacer(Modifier.width(4.dp))
            Text("VCAM", color = ObsColors.Teal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
        }

        Spacer(Modifier.weight(1f))

        if (connected) {
            Text(
                text = "CPU: %.1f%%".format(state.stats.cpuUsage),
                color = ObsColors.TextSecondary,
                fontSize = 11.sp,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "%.2f FPS".format(state.stats.activeFps),
                color = ObsColors.TextSecondary,
                fontSize = 11.sp,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "%.0f GB free".format(state.stats.availableDiskSpace),
                color = ObsColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
            )
        } else {
            Text(
                text = if (state.status == ConnStatus.CONNECTING) "Reconnecting…" else "Disconnected",
                color = ObsColors.TextSecondary,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun StatusDot(color: Color) {
    Box(
        Modifier
            .size(7.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(color),
    )
}
