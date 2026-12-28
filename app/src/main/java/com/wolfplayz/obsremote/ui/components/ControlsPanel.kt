package com.wolfplayz.obsremote.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfplayz.obsremote.data.ObsRepository
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.ui.theme.ObsColors
import kotlinx.coroutines.launch

@Composable
fun ControlsPanel(
    repository: ObsRepository,
    state: ObsState,
    modifier: Modifier = Modifier,
    onError: (String?) -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var transitionMenu by remember { mutableStateOf(false) }

    fun act(block: suspend () -> Unit) {
        scope.launch { runCatching { block() }.onFailure { onError(it.message) } }
    }

    Panel(title = "CONTROLS", modifier = modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // -------------------------------------------------- streaming
            ObsButton(
                text = if (state.stream.active) "Stop Streaming" else "Start Streaming",
                active = state.stream.active,
                activeColor = ObsColors.LiveRed,
            ) {
                act { if (state.stream.active) repository.stopStream() else repository.startStream() }
            }

            // -------------------------------------------------- recording
            if (state.record.active) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ObsButton(
                        text = if (state.record.paused) "Resume" else "Pause",
                        active = true,
                        activeColor = if (state.record.paused) ObsColors.Green else ObsColors.Amber,
                        modifier = Modifier.weight(1f),
                    ) {
                        act {
                            if (state.record.paused) repository.resumeRecord() else repository.pauseRecord()
                        }
                    }
                    ObsButton(
                        text = "Stop Recording",
                        active = true,
                        activeColor = ObsColors.RecordRed,
                        modifier = Modifier.weight(1f),
                    ) {
                        act { repository.stopRecord() }
                    }
                }
            } else {
                ObsButton(
                    text = "Start Recording",
                    active = state.record.paused,
                    activeColor = ObsColors.Amber,
                ) {
                    act { repository.startRecord() }
                }
            }

            // -------------------------------------------------- replay buffer
            if (state.replay.active) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ObsButton(
                        text = "Stop Replay Buffer",
                        active = true,
                        activeColor = ObsColors.Amber,
                        modifier = Modifier.weight(1f),
                    ) {
                        act { repository.stopReplayBuffer() }
                    }
                    ObsButton(
                        text = "Save Replay",
                        modifier = Modifier.weight(1f),
                    ) {
                        act { repository.saveReplayBuffer() }
                    }
                }
            } else {
                ObsButton(text = "Start Replay Buffer") {
                    act { repository.startReplayBuffer() }
                }
            }

            // -------------------------------------------------- virtual camera
            ObsButton(
                text = if (state.vcam.active) "Stop Virtual Camera" else "Start Virtual Camera",
                active = state.vcam.active,
                activeColor = ObsColors.Teal,
            ) {
                act { if (state.vcam.active) repository.stopVirtualCam() else repository.startVirtualCam() }
            }

            // -------------------------------------------------- studio mode
            ObsButton(
                text = if (state.studioMode) "Studio Mode: ON" else "Studio Mode",
                active = state.studioMode,
                activeColor = ObsColors.AccentBlueBright,
            ) {
                act { repository.setStudioMode(!state.studioMode) }
            }

            if (state.studioMode) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                        ObsButton(
                            text = state.currentTransition ?: "Transition",
                            modifier = Modifier.fillMaxWidth(),
                            active = true,
                            activeColor = ObsColors.AccentBlue,
                        ) { transitionMenu = true }
                        DropdownMenu(
                            expanded = transitionMenu,
                            onDismissRequest = { transitionMenu = false },
                        ) {
                            state.transitionKinds.forEach { kind ->
                                DropdownMenuItem(
                                    text = { Text(kind, color = ObsColors.TextPrimary, fontSize = 13.sp) },
                                    onClick = {
                                        transitionMenu = false
                                        act { repository.setTransition(kind) }
                                    },
                                )
                            }
                        }
                    }

                    val duration = state.transitionDurationMs ?: 300
                    IconButton(
                        onClick = {
                            act { repository.setTransitionDuration((duration - 100).coerceAtLeast(0)) }
                        },
                    ) {
                        Icon(Icons.Filled.Remove, "Shorter transition", tint = ObsColors.TextSecondary)
                    }
                    Text(
                        text = "${duration}ms",
                        color = ObsColors.TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.width(52.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    IconButton(
                        onClick = {
                            act { repository.setTransitionDuration((duration + 100).coerceAtMost(5000)) }
                        },
                    ) {
                        Icon(Icons.Filled.Add, "Longer transition", tint = ObsColors.TextSecondary)
                    }
                }

                ObsButton(
                    text = "TAKE",
                    active = true,
                    activeColor = ObsColors.AccentBlue,
                ) {
                    act { repository.triggerTransition() }
                }
            }

            Spacer(Modifier.padding(2.dp))

            ObsButton(text = "Settings", onClick = onOpenSettings)
        }
    }
}
