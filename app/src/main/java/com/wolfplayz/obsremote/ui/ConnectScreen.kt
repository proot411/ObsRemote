package com.wolfplayz.obsremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfplayz.obsremote.ObsApp
import com.wolfplayz.obsremote.data.model.ConnStatus
import com.wolfplayz.obsremote.data.model.ObsConnConfig
import com.wolfplayz.obsremote.data.ObsRepository
import com.wolfplayz.obsremote.data.prefs.SettingsStore
import com.wolfplayz.obsremote.ui.components.ObsButton
import com.wolfplayz.obsremote.ui.components.Panel
import com.wolfplayz.obsremote.ui.theme.ObsColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun ConnectScreen(
    repository: ObsRepository,
    settings: SettingsStore,
) {
    val state by repository.state.collectAsState()
    val profiles by settings.profiles.collectAsState(initial = emptyList())
    val activeId by settings.activeProfileId.collectAsState(initial = null)

    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("4455") }
    var password by remember { mutableStateOf("") }
    var profileName by remember { mutableStateOf("OBS PC") }
    var showPassword by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ObsConnConfig?>(null) }
    var savedFlash by remember { mutableStateOf(false) }

    /** The system currently described by the form fields (id kept if it matches an existing one). */
    fun currentConfig(): ObsConnConfig {
        val h = host.trim()
        return ObsConnConfig(
            id = profiles.find { it.host == h && it.port.toString() == port }?.id
                ?: ObsConnConfig().id,
            name = profileName.ifBlank { "OBS PC" },
            host = h,
            port = port.toIntOrNull() ?: 4455,
            password = password,
        )
    }

    fun persist(config: ObsConnConfig) {
        ObsApp.instance.appScope.launch {
            try {
                val existing = settings.profiles.first()
                val upserted = existing.filterNot {
                    it.host == config.host && it.port == config.port
                } + config
                settings.saveProfiles(upserted)
                settings.setActiveProfile(config.id)
            } catch (t: Throwable) {
                android.util.Log.e("ObsRemote", "profile save failed", t)
            }
        }
    }

    LaunchedEffect(activeId, profiles) {
        if (!loaded && profiles.isNotEmpty()) {
            val p = profiles.find { it.id == activeId } ?: profiles.lastOrNull()
            if (p != null) {
                host = p.host
                port = p.port.toString()
                password = p.password
                profileName = p.name
            }
            loaded = true
        }
    }

    val connecting = state.status == ConnStatus.CONNECTING
    val canConnect = host.isNotBlank() && !connecting

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("OBS Remote", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            "Control OBS Studio from your phone",
            color = ObsColors.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
        )

        Panel(
            title = "CONNECTION",
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (profiles.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "SAVED SYSTEMS (${profiles.size})",
                                color = ObsColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "tap to load · hold to remove",
                                color = ObsColors.TextSecondary.copy(alpha = 0.7f),
                                fontSize = 10.sp,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            profiles.forEach { p ->
                                val selected = p.id == activeId ||
                                    (p.host == host.trim() && p.port.toString() == port)
                                Text(
                                    text = p.name,
                                    color = if (selected) Color.White else ObsColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (selected) ObsColors.AccentBlue else ObsColors.Button
                                        )
                                        .pointerInput(p.id) {
                                            detectTapGestures(
                                                onTap = {
                                                    host = p.host
                                                    port = p.port.toString()
                                                    password = p.password
                                                    profileName = p.name
                                                },
                                                onLongPress = { deleteTarget = p },
                                            )
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("PC host or IP") },
                    placeholder = { Text("192.168.1.20") },
                    singleLine = true,
                    colors = obsFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = obsFieldColors(),
                        modifier = Modifier.width(110.dp),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("WebSocket password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle password",
                                    tint = ObsColors.TextSecondary,
                                )
                            }
                        },
                        colors = obsFieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it },
                    label = { Text("System name") },
                    singleLine = true,
                    colors = obsFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ObsButton(
                        text = if (connecting) "Connecting…" else "Connect",
                        enabled = canConnect,
                        onClick = {
                            attempted = true
                            val config = currentConfig()
                            persist(config)
                            repository.connect(config)
                        },
                        modifier = Modifier.weight(1.7f),
                    )
                    ObsButton(
                        text = if (savedFlash) "Saved ✓" else "Save",
                        enabled = host.isNotBlank() && !connecting && !savedFlash,
                        onClick = {
                            val config = currentConfig()
                            persist(config)
                            savedFlash = true
                            ObsApp.instance.appScope.launch {
                                delay(1600)
                                savedFlash = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (connecting) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = ObsColors.AccentBlueBright,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = state.error ?: "Connecting to ${state.host}…",
                            color = ObsColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Panel(title = "SETUP ON YOUR PC", modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HelpLine("1", "OBS 28+ has the WebSocket server built in — open Tools → WebSocket Server Settings.")
                HelpLine("2", "Tick “Enable WebSocket server”, keep port 4455 and set a password.")
                HelpLine("3", "Phone and PC must be on the same network (or use a VPN like Tailscale).")
                HelpLine("4", "For the real-time NDI preview, install the obs-ndi plugin on the PC and switch Preview mode in Settings.")
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = ObsColors.Panel,
            title = { Text("Remove saved system?", color = ObsColors.TextPrimary) },
            text = {
                Text(
                    "“${target.name}” (${target.host}:${target.port}) will be forgotten " +
                        "on this device. OBS itself is not affected.",
                    color = ObsColors.TextSecondary,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    ObsApp.instance.appScope.launch {
                        runCatching { settings.deleteProfile(target.id) }
                    }
                }) {
                    Text("Remove", color = ObsColors.RecordRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = ObsColors.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun HelpLine(number: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            number,
            color = ObsColors.AccentBlueBright,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .width(18.dp)
                .padding(top = 1.dp),
        )
        Text(
            text,
            color = ObsColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun obsFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = ObsColors.TextPrimary,
    unfocusedTextColor = ObsColors.TextPrimary,
    focusedBorderColor = ObsColors.AccentBlueBright,
    unfocusedBorderColor = ObsColors.Border,
    focusedLabelColor = ObsColors.AccentBlueBright,
    unfocusedLabelColor = ObsColors.TextSecondary,
    cursorColor = ObsColors.AccentBlueBright,
    focusedContainerColor = ObsColors.PanelAlt,
    unfocusedContainerColor = ObsColors.PanelAlt,
)
