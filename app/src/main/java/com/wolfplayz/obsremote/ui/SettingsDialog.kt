package com.wolfplayz.obsremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.wolfplayz.obsremote.BuildConfig
import com.wolfplayz.obsremote.ObsApp
import com.wolfplayz.obsremote.data.ObsRepository
import com.wolfplayz.obsremote.data.model.PreviewMode
import com.wolfplayz.obsremote.data.prefs.SettingsStore
import com.wolfplayz.obsremote.ui.components.ObsButton
import com.wolfplayz.obsremote.ui.theme.ObsColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun SettingsDialog(
    repository: ObsRepository,
    settings: SettingsStore,
    onDismiss: () -> Unit,
) {
    val state by repository.state.collectAsState()

    val mode by settings.previewMode.collectAsState(initial = PreviewMode.SCREENSHOT)
    val fps by settings.previewFps.collectAsState(initial = 2)
    val quality by settings.previewQuality.collectAsState(initial = 60)
    val width by settings.previewWidth.collectAsState(initial = 1280)
    val keepScreenOn by settings.keepScreenOn.collectAsState(initial = true)
    val notifyStop by settings.notifyOutputStop.collectAsState(initial = true)

    // Text fields keep local state while typing: binding them straight to the
    // DataStore flow makes every keystroke round-trip through async storage,
    // so a stale write lands mid-word and eats characters.
    var ndiFilter by remember { mutableStateOf("") }
    var ndiExtraIps by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        ndiFilter = settings.ndiSourceFilter.first()
        ndiExtraIps = settings.ndiExtraIps.first()
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .background(ObsColors.Panel)
                .border(1.dp, ObsColors.Border, RoundedCornerShape(8.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Settings",
                    color = ObsColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, "Close settings", tint = ObsColors.TextSecondary)
                }
            }

            // ---------------------------------------------------------- preview
            SectionTitle("PREVIEW MODE")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeButton("Off", mode == PreviewMode.OFF, Modifier.weight(1f)) {
                    repository.setPreviewMode(PreviewMode.OFF)
                }
                ModeButton("Screenshot", mode == PreviewMode.SCREENSHOT, Modifier.weight(1f)) {
                    repository.setPreviewMode(PreviewMode.SCREENSHOT)
                }
                ModeButton(
                    "NDI",
                    mode == PreviewMode.NDI,
                    Modifier.weight(1f),
                    enabled = BuildConfig.HAS_NDI,
                ) {
                    repository.setPreviewMode(PreviewMode.NDI)
                }
            }

            when (mode) {
                PreviewMode.OFF -> Hint("Preview hidden. The panels still control OBS normally.")

                PreviewMode.SCREENSHOT -> {
                    Spacer(Modifier.height(8.dp))
                    SliderRow("Rate: $fps fps", fps.toFloat(), 1f..10f) {
                        ObsApp.instance.appScope.launch { settings.setPreviewFps(it.toInt()) }
                    }
                    SliderRow("Quality: $quality", quality.toFloat(), 30f..100f) {
                        ObsApp.instance.appScope.launch { settings.setPreviewQuality(it.toInt()) }
                    }
                    Text(
                        "Width: ${width}px",
                        color = ObsColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(640, 1280, 1920).forEach { w ->
                            ModeButton("${w}px", width == w, Modifier.weight(1f)) {
                                ObsApp.instance.appScope.launch { settings.setPreviewWidth(w) }
                            }
                        }
                    }
                    Hint("Polled from OBS via GetSourceScreenshot — zero PC setup, ~0.5s latency.")
                }

                PreviewMode.NDI -> {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = ndiFilter,
                        onValueChange = { v ->
                            ndiFilter = v
                            ObsApp.instance.appScope.launch { settings.setNdiSourceFilter(v) }
                        },
                        label = { Text("NDI source name contains (optional)") },
                        singleLine = true,
                        colors = obsFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Hint("Requires the obs-ndi plugin on the PC with NDI output enabled. Near real-time video.")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = ndiExtraIps,
                        onValueChange = { v ->
                            ndiExtraIps = v
                            ObsApp.instance.appScope.launch { settings.setNdiExtraIps(v) }
                        },
                        label = { Text("Discovery IPs (optional, comma-separated)") },
                        singleLine = true,
                        colors = obsFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Hint("Extra hosts to query directly when auto-discovery can't cross your network (e.g. 10.0.2.2 behind an emulator, or a PC on another subnet).")
                }
            }

            // ---------------------------------------------------------- behavior
            SectionTitle("BEHAVIOR")
            SwitchRow(
                "Keep screen on",
                "Prevents sleep while using the app",
                keepScreenOn,
            ) { ObsApp.instance.appScope.launch { settings.setKeepScreenOn(it) } }
            SwitchRow(
                "Output alerts",
                "Notify when recording or streaming stops",
                notifyStop,
            ) { ObsApp.instance.appScope.launch { settings.setNotifyOutputStop(it) } }

            // ---------------------------------------------------------- connection
            SectionTitle("CONNECTION")
            Text(
                text = if (state.host.isNotEmpty()) {
                    "Connected to ${state.host} · OBS ${state.obsVersion.ifBlank { "?" }} · " +
                        "ws ${state.websocketVersion.ifBlank { "?" }}"
                } else {
                    "Not connected"
                },
                color = ObsColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
            Hint("Profiles are managed on the connect screen — tap Disconnect to switch or edit them.")

            // ---------------------------------------------------------- about
            SectionTitle("ABOUT")
            Text(
                "OBS Remote 1.0.0 — a remote control for OBS Studio using obs-websocket v5.",
                color = ObsColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (BuildConfig.HAS_NDI) {
                    "Build: full (screenshot polling + NDI preview)"
                } else {
                    "Build: lite (screenshot polling). Build with -Pndi.sdk.dir=/path/to/ndi-sdk for NDI."
                },
                color = ObsColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "To control OBS outside your home network, run a VPN such as Tailscale on both devices.",
                color = ObsColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )

            Spacer(Modifier.height(14.dp))
            ObsButton(text = "Close", onClick = onDismiss)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = ObsColors.AccentBlueBright,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        color = ObsColors.TextSecondary.copy(alpha = 0.8f),
        fontSize = 11.sp,
        lineHeight = 15.sp,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun ModeButton(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        color = when {
            !enabled -> ObsColors.TextSecondary.copy(alpha = 0.4f)
            selected -> Color.White
            else -> ObsColors.TextPrimary
        },
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(
                when {
                    !enabled -> ObsColors.ButtonDisabled
                    selected -> ObsColors.AccentBlue
                    else -> ObsColors.Button
                },
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 8.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Text(label, color = ObsColors.TextSecondary, fontSize = 12.sp)
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = ObsColors.AccentBlueBright,
            activeTrackColor = ObsColors.AccentBlue,
            inactiveTrackColor = ObsColors.Button,
        ),
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = ObsColors.TextPrimary, fontSize = 13.sp)
            Text(subtitle, color = ObsColors.TextSecondary, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = ObsColors.AccentBlue,
                uncheckedTrackColor = ObsColors.Button,
            ),
        )
    }
}
