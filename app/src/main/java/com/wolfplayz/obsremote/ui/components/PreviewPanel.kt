package com.wolfplayz.obsremote.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfplayz.obsremote.ObsApp
import com.wolfplayz.obsremote.data.ObsRepository
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.data.model.PreviewMode
import com.wolfplayz.obsremote.data.prefs.SettingsStore
import com.wolfplayz.obsremote.ui.theme.ObsColors
import kotlinx.coroutines.launch

@Composable
fun PreviewPanel(
    repository: ObsRepository,
    settings: SettingsStore,
    state: ObsState,
    modifier: Modifier = Modifier,
    onToast: (String) -> Unit,
) {
    val frame by repository.previewFrame.collectAsState()
    val mode by settings.previewMode.collectAsState(initial = PreviewMode.SCREENSHOT)
    val fps by settings.previewFps.collectAsState(initial = 2)

    var menuOpen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    Panel(
        title = "PREVIEW",
        modifier = modifier,
        actions = {
            IconButton(
                onClick = {
                    if (!saving) {
                        saving = true
                        ObsApp.instance.appScope.launch {
                            runCatching { repository.saveProgramScreenshot() }
                                .onSuccess { onToast("Screenshot saved to Pictures/OBSRemote") }
                                .onFailure { onToast("Save failed: ${it.message}") }
                            saving = false
                        }
                    }
                },
            ) {
                Icon(Icons.Filled.Save, contentDescription = "Save screenshot", tint = ObsColors.TextSecondary)
            }
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Preview mode", tint = ObsColors.TextSecondary)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Preview: Off") },
                    onClick = { menuOpen = false; repository.setPreviewMode(PreviewMode.OFF) },
                )
                DropdownMenuItem(
                    text = { Text("Screenshot polling (${fps} fps)") },
                    onClick = { menuOpen = false; repository.setPreviewMode(PreviewMode.SCREENSHOT) },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            if (com.wolfplayz.obsremote.BuildConfig.HAS_NDI) "NDI (real-time)"
                            else "NDI (not in this build)",
                            color = if (com.wolfplayz.obsremote.BuildConfig.HAS_NDI) ObsColors.TextPrimary
                            else ObsColors.TextSecondary.copy(alpha = 0.6f),
                        )
                    },
                    enabled = com.wolfplayz.obsremote.BuildConfig.HAS_NDI,
                    onClick = { menuOpen = false; repository.setPreviewMode(PreviewMode.NDI) },
                )
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black),
        ) {
            val currentFrame = frame
            if (currentFrame != null) {
                Image(
                    bitmap = currentFrame,
                    contentDescription = "Program preview",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = when (mode) {
                            PreviewMode.OFF -> "Preview is off"
                            PreviewMode.SCREENSHOT -> "Waiting for preview…"
                            PreviewMode.NDI -> "Waiting for NDI source…"
                        },
                        color = ObsColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                    if (mode == PreviewMode.OFF) {
                        Spacer(Modifier.height(8.dp))
                        ObsButton(
                            text = "Enable screenshot preview",
                            onClick = { repository.setPreviewMode(PreviewMode.SCREENSHOT) },
                            modifier = Modifier.width(220.dp),
                        )
                    }
                }
            }

            // Top-left: mode badge
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Chip(
                    text = when (mode) {
                        PreviewMode.OFF -> "OFF"
                        PreviewMode.SCREENSHOT -> "SCREENSHOT"
                        PreviewMode.NDI -> "NDI"
                    },
                    background = Color(0xAA000000),
                    foreground = when (mode) {
                        PreviewMode.NDI -> ObsColors.Teal
                        PreviewMode.OFF -> ObsColors.TextSecondary
                        else -> ObsColors.AccentBlueBright
                    },
                )
                if (mode == PreviewMode.SCREENSHOT && frame != null) {
                    Chip(text = "${fps} fps", background = Color(0x88000000))
                }
                if (saving) {
                    Chip(text = "SAVING…", background = Color(0xAA000000), foreground = ObsColors.Amber)
                }
            }

            // Top-right: program/preview label for studio mode
            if (state.studioMode) {
                Chip(
                    text = "PROGRAM",
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    background = Color(0xAA000000),
                    foreground = ObsColors.RecordRed,
                )
            }

            // Bottom-left: current program scene
            state.programScene?.let { scene ->
                Chip(
                    text = scene,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                    background = Color(0xAA000000),
                )
            }

            if (saving) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp),
                    color = ObsColors.Amber,
                    strokeWidth = 3.dp,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when {
                    state.studioMode -> "Studio mode — preview scene shown in Sources"
                    else -> "Program output"
                },
                color = ObsColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = state.obsVersion,
                color = ObsColors.TextSecondary.copy(alpha = 0.7f),
                fontSize = 10.sp,
                maxLines = 1,
            )
        }
    }
}
