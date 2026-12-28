package com.wolfplayz.obsremote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfplayz.obsremote.data.ObsRepository
import com.wolfplayz.obsremote.data.model.MixerChannel
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.data.ws.Protocol
import com.wolfplayz.obsremote.ui.theme.ObsColors
import kotlinx.coroutines.launch
import kotlin.math.log10

private const val FADER_MIN_DB = -60f
private const val FADER_MAX_DB = 6f
private val FADER_HEIGHT = 176.dp

@Composable
fun MixerPanel(
    repository: ObsRepository,
    state: ObsState,
    modifier: Modifier = Modifier,
    onError: (String?) -> Unit,
) {
    Panel(title = "AUDIO MIXER", modifier = modifier) {
        if (state.mixer.isEmpty()) {
            Text(
                "No audio sources detected",
                color = ObsColors.TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(12.dp),
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // OBS only accepts volume changes on audio-capable inputs
                // (error 604 otherwise), so only those can be offered.
                val available = state.inputs.filter { it.isAudio }.map { it.name }
                state.mixer.forEach { channel ->
                    MixerChannelView(
                        channel = channel,
                        availableSources = available,
                        onReplaceSource = { newSource ->
                            repository.replaceMixerSource(channel.name, newSource)
                        },
                        onResetOrder = repository::resetMixerSlots,
                        repository = repository,
                        onError = onError,
                    )
                }
            }
        }
    }
}

@Composable
private fun MixerChannelView(
    channel: MixerChannel,
    availableSources: List<String>,
    onReplaceSource: (String) -> Unit,
    onResetOrder: () -> Unit,
    repository: ObsRepository,
    onError: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }

    fun act(block: suspend () -> Unit) {
        scope.launch { runCatching { block() }.onFailure { onError(it.message) } }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(86.dp)) {
        // Tapping the name swaps this fader's source with another input.
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = channel.name,
                    color = ObsColors.TextPrimary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { menuOpen = true }
                        .padding(horizontal = 2.dp),
                )
                Icon(
                    Icons.Filled.ArrowDropDown,
                    contentDescription = "Change source",
                    tint = ObsColors.TextSecondary,
                    modifier = Modifier.size(14.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                val others = availableSources.filter { it != channel.name }
                if (others.isEmpty()) {
                    Text(
                        "No other audio sources",
                        color = ObsColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
                others.forEach { source ->
                    DropdownMenuItem(
                        text = {
                            Text(source, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        onClick = {
                            menuOpen = false
                            onReplaceSource(source)
                        },
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            "Automatic order",
                            color = ObsColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onResetOrder()
                    },
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            VerticalFader(
                valueDb = channel.volumeDb,
                onCommit = { db -> act { repository.setInputVolumeDb(channel.name, db) } },
            )
            Spacer(Modifier.width(8.dp))
            LevelMeter(levels = channel.levels, muted = channel.muted)
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = "%.1f dB".format(channel.volumeDb),
            color = ObsColors.TextSecondary,
            fontSize = 10.sp,
            maxLines = 1,
        )

        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconButton(
                onClick = { act { repository.setMuted(channel.name, !channel.muted) } },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    if (channel.muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                    contentDescription = if (channel.muted) "Unmute" else "Mute",
                    tint = if (channel.muted) ObsColors.RecordRed else ObsColors.TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            val monitoring = channel.monitor != "OBS_MONITORING_TYPE_NONE"
            IconButton(
                onClick = { act { repository.cycleMonitor(channel.name) } },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    Icons.Filled.Headphones,
                    contentDescription = "Monitor audio",
                    tint = if (monitoring) ObsColors.Amber else ObsColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** Vertical fader matching OBS: drag or tap the track to set the level in dB. */
@Composable
private fun VerticalFader(valueDb: Float, onCommit: (Float) -> Unit) {
    var current by remember { mutableFloatStateOf(valueDb) }
    LaunchedEffect(valueDb) { current = valueDb }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }

    fun fraction(db: Float): Float =
        ((db - FADER_MIN_DB) / (FADER_MAX_DB - FADER_MIN_DB)).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .width(34.dp)
            .height(FADER_HEIGHT)
            .clip(RoundedCornerShape(4.dp))
            .background(ObsColors.TrackDark)
            .onSizeChanged { trackHeightPx = it.height.toFloat() }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val span = trackHeightPx
                        if (span > 1f) {
                            val deltaDb = -dragAmount / span * (FADER_MAX_DB - FADER_MIN_DB)
                            current = (current + deltaDb).coerceIn(FADER_MIN_DB, FADER_MAX_DB)
                            onCommit(current)
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val span = trackHeightPx
                    if (span > 1f) {
                        val frac = 1f - (offset.y / span).coerceIn(0f, 1f)
                        current = FADER_MIN_DB + frac * (FADER_MAX_DB - FADER_MIN_DB)
                        onCommit(current)
                    }
                }
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Track
        Box(
            Modifier
                .align(Alignment.Center)
                .width(5.dp)
                .fillMaxHeight()
                .background(Color(0xFF4A4A4A)),
        )
        // Fill below the thumb
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .width(5.dp)
                .fillMaxHeight(fraction(current))
                .background(ObsColors.AccentBlueBright),
        )
        // Thumb
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(14.dp)
                .offset(y = -((FADER_HEIGHT - 14.dp) * fraction(current)))
                .background(Color(0xFFDDDDDD), RoundedCornerShape(3.dp)),
        )
    }
}

/** Stereo level meter: magnitude bar + peak hold line, colored like OBS. */
@Composable
private fun LevelMeter(levels: List<List<Float>>, muted: Boolean) {
    val density = LocalDensity.current
    val totalPx = with(density) { FADER_HEIGHT.toPx() }

    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        val channels = if (muted) emptyList() else levels.take(2)
        repeat(2) { index ->
            val channelLevels = channels.getOrNull(index)
            Box(
                Modifier
                    .width(6.dp)
                    .height(FADER_HEIGHT)
                    .background(ObsColors.TrackDark),
            ) {
                if (channelLevels != null) {
                    val magDb = mulToDb(channelLevels.getOrElse(0) { 0f })
                    val peakDb = mulToDb(channelLevels.getOrElse(1) { 0f })
                    val magFrac = ((magDb + 60f) / 60f).coerceIn(0f, 1f)
                    val peakFrac = ((peakDb + 60f) / 60f).coerceIn(0f, 1f)

                    if (magFrac > 0f) {
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .fillMaxHeight(magFrac)
                                .background(colorForDb(magDb)),
                        )
                    }
                    if (peakFrac > 0.02f) {
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(Color.White)
                                .graphicsLayer { translationY = -peakFrac * totalPx },
                        )
                    }
                }
            }
        }
    }
}

private fun colorForDb(db: Float): Color = when {
    db > -9f -> ObsColors.MeterRed
    db > -20f -> ObsColors.MeterYellow
    else -> ObsColors.MeterGreen
}

private fun mulToDb(mul: Float): Float {
    if (mul <= 0f) return -60f
    val db = (20.0 * log10(mul.toDouble())).toFloat()
    return db.coerceIn(-60f, 0f)
}
