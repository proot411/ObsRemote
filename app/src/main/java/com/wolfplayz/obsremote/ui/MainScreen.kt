package com.wolfplayz.obsremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfplayz.obsremote.data.ObsRepository
import com.wolfplayz.obsremote.data.model.ConnStatus
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.data.prefs.SettingsStore
import com.wolfplayz.obsremote.ui.components.ControlsPanel
import com.wolfplayz.obsremote.ui.components.MixerPanel
import com.wolfplayz.obsremote.ui.components.PreviewPanel
import com.wolfplayz.obsremote.ui.components.ScenesPanel
import com.wolfplayz.obsremote.ui.components.SourcesPanel
import com.wolfplayz.obsremote.ui.components.StatsBar
import com.wolfplayz.obsremote.ui.theme.ObsColors
import kotlinx.coroutines.launch

@Composable
fun MainScreen(
    repository: ObsRepository,
    settings: SettingsStore,
    snackbarHostState: SnackbarHostState,
) {
    val state by repository.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showSettings by remember { mutableStateOf(false) }

    fun toast(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    val onToast: (String) -> Unit = ::toast
    val onError: (String?) -> Unit = { msg -> toast(msg ?: "Request failed") }

    val wide = LocalConfiguration.current.screenWidthDp >= 760

    Column(Modifier.fillMaxSize().background(ObsColors.Background)) {
        TopBar(
            state = state,
            onSettings = { showSettings = true },
            onDisconnect = repository::disconnect,
        )

        if (state.status != ConnStatus.CONNECTED) {
            ConnectionBanner(state)
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (wide) {
                WideLayout(repository, settings, state, onError, onToast) { showSettings = true }
            } else {
                PortraitLayout(repository, settings, state, onError, onToast) { showSettings = true }
            }
        }

        StatsBar(state, Modifier.fillMaxWidth())
    }

    if (showSettings) {
        SettingsDialog(
            repository = repository,
            settings = settings,
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun TopBar(
    state: ObsState,
    onSettings: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsColors.PanelAlt)
            .height(46.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("OBS Remote", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(12.dp))

        val connected = state.status == ConnStatus.CONNECTED
        val chipColor = when (state.status) {
            ConnStatus.CONNECTED -> ObsColors.Green
            ConnStatus.CONNECTING -> ObsColors.Amber
            else -> ObsColors.TextSecondary
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(ObsColors.Panel)
                .border(1.dp, ObsColors.Border, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(chipColor),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = when {
                    connected -> state.host
                    state.status == ConnStatus.CONNECTING -> "Reconnecting…"
                    else -> "Disconnected"
                },
                color = ObsColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }

        Spacer(Modifier.weight(1f))

        IconButton(onClick = onSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = ObsColors.TextSecondary)
        }
        IconButton(onClick = onDisconnect) {
            Icon(
                Icons.Filled.PowerSettingsNew,
                contentDescription = "Disconnect",
                tint = ObsColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun ConnectionBanner(state: ObsState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsColors.Amber.copy(alpha = 0.18f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = state.error ?: "Connection lost — retrying…",
            color = ObsColors.Amber,
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Phone portrait: panels stacked in the same order as the OBS desktop layout.
 */
@Composable
private fun PortraitLayout(
    repository: ObsRepository,
    settings: SettingsStore,
    state: ObsState,
    onError: (String?) -> Unit,
    onToast: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        PreviewPanel(repository, settings, state, Modifier.fillMaxWidth(), onToast)
        ScenesPanel(repository, state, Modifier.fillMaxWidth(), onError)
        SourcesPanel(repository, state, Modifier.fillMaxWidth(), onError, onToast)
        MixerPanel(repository, state, Modifier.fillMaxWidth(), onError)
        ControlsPanel(repository, state, Modifier.fillMaxWidth(), onError, onOpenSettings)
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * Tablet / landscape: side-by-side layout mirroring OBS Studio —
 * preview + sources + mixer on the left, scenes and controls on the right.
 */
@Composable
private fun WideLayout(
    repository: ObsRepository,
    settings: SettingsStore,
    state: ObsState,
    onError: (String?) -> Unit,
    onToast: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            PreviewPanel(repository, settings, state, Modifier.fillMaxWidth(), onToast)
            SourcesPanel(repository, state, Modifier.fillMaxWidth(), onError, onToast)
            MixerPanel(repository, state, Modifier.fillMaxWidth(), onError)
            Spacer(Modifier.height(8.dp))
        }
        Column(
            Modifier
                .width(320.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .background(ObsColors.Background)
                .border(1.dp, ObsColors.Border),
        ) {
            ScenesPanel(repository, state, Modifier.fillMaxWidth(), onError)
            ControlsPanel(repository, state, Modifier.fillMaxWidth(), onError, onOpenSettings)
        }
    }
}
