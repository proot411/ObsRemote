package com.wolfplayz.obsremote.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.wolfplayz.obsremote.ObsApp
import com.wolfplayz.obsremote.data.model.ConnStatus
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.service.ObsService
import com.wolfplayz.obsremote.ui.MainActivity

class ObsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ObsWidget()
}

/** Small home-screen widget: status + record/stream toggles. */
class ObsWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = ObsApp.repository.state.value
        provideContent {
            WidgetContent(state)
        }
    }

    @Composable
    private fun WidgetContent(state: ObsState) {
        val connected = state.status == ConnStatus.CONNECTED
        val recording = state.record.active
        val streaming = state.stream.active
        val statusText = when {
            !connected -> "Not connected"
            recording && state.record.paused -> "REC paused"
            recording -> "REC"
            streaming -> "LIVE"
            else -> "Idle"
        }
        val statusColor = when {
            recording || streaming -> Color(0xFFD2443E)
            connected -> Color(0xFF3DA34D)
            else -> Color(0xFF9A9A9A)
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(Color(0xFF1E1E1E))
                .padding(10.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = statusText,
                    style = TextStyle(color = ColorProvider(statusColor), fontSize = 13.sp),
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = if (state.host.isEmpty()) "OBS Remote" else state.host,
                    style = TextStyle(color = ColorProvider(Color(0xFF9A9A9A)), fontSize = 11.sp),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ToggleButton(
                    label = if (recording) "■ Stop" else "● Rec",
                    active = recording,
                    action = actionRunCallback<ToggleRecordAction>(),
                )
                Spacer(GlanceModifier.width(6.dp))
                ToggleButton(
                    label = if (streaming) "■ Stop" else "● Live",
                    active = streaming,
                    action = actionRunCallback<ToggleStreamAction>(),
                )
            }
        }
    }

    @Composable
    private fun ToggleButton(label: String, active: Boolean, action: Action) {
        Text(
            text = label,
            modifier = GlanceModifier
                .background(if (active) Color(0xFF7A2C29) else Color(0xFF3E3E3E))
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .clickable(action),
            style = TextStyle(color = ColorProvider(Color(0xFFE2E2E2)), fontSize = 12.sp),
        )
    }
}

class ToggleRecordAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, params: ActionParameters) {
        // The service performs the toggle (and enters the foreground as required).
        context.startForegroundService(
            android.content.Intent(context, ObsService::class.java)
                .setAction(ObsService.ACTION_TOGGLE_RECORD),
        )
    }
}

class ToggleStreamAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, params: ActionParameters) {
        context.startForegroundService(
            android.content.Intent(context, ObsService::class.java)
                .setAction(ObsService.ACTION_TOGGLE_STREAM),
        )
    }
}
