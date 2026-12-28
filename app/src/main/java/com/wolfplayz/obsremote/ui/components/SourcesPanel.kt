package com.wolfplayz.obsremote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Window
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.text.KeyboardOptions
import com.wolfplayz.obsremote.data.ObsRepository
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.data.model.SceneItem
import com.wolfplayz.obsremote.data.model.SourceFilter
import com.wolfplayz.obsremote.ui.obsFieldColors
import com.wolfplayz.obsremote.ui.theme.ObsColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

@Composable
fun SourcesPanel(
    repository: ObsRepository,
    state: ObsState,
    modifier: Modifier = Modifier,
    onError: (String?) -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var selectedId by remember { mutableStateOf<Int?>(null) }
    val selected = state.sceneItems.find { it.id == selectedId }
    val maxIndex = state.sceneItems.maxOfOrNull { it.index } ?: 0
    var showAdd by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var sheetItem by remember { mutableStateOf<SceneItem?>(null) }

    fun run(block: suspend () -> Unit) {
        scope.launch { runCatching { block() }.onFailure { onError(it.message) } }
    }

    Panel(
        title = "SOURCES",
        modifier = modifier,
        actions = {
            IconButton(onClick = { showAdd = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add source", tint = ObsColors.TextSecondary)
            }
            IconButton(onClick = { confirmDelete = true }, enabled = selected != null) {
                Icon(Icons.Filled.Delete, contentDescription = "Remove source", tint = ObsColors.TextSecondary)
            }
            IconButton(onClick = { sheetItem = selected }, enabled = selected != null) {
                Icon(Icons.Filled.Settings, contentDescription = "Source properties", tint = ObsColors.TextSecondary)
            }
            IconButton(
                onClick = { selected?.let { sel -> run { repository.moveItem(sel, +1) } } },
                enabled = selected != null && selected.index < maxIndex,
            ) {
                Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up", tint = ObsColors.TextSecondary)
            }
            IconButton(
                onClick = { selected?.let { sel -> run { repository.moveItem(sel, -1) } } },
                enabled = selected != null && selected.index > 0,
            ) {
                Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down", tint = ObsColors.TextSecondary)
            }
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (state.editScene == null) {
                Text(
                    "No scene",
                    color = ObsColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp),
                )
            }
            state.sceneItems.forEach { item ->
                SourceRow(
                    item = item,
                    isSelected = selectedId == item.id,
                    onClick = {
                        if (selectedId == item.id) sheetItem = item else selectedId = item.id
                    },
                    onToggleVisible = { run { repository.setItemEnabled(item, !item.enabled) } },
                    onToggleLock = { run { repository.setItemLocked(item, !item.locked) } },
                )
            }
        }
    }

    if (showAdd) {
        AddSourceDialog(
            kinds = state.inputKinds,
            onAdd = { kind, name ->
                showAdd = false
                run { repository.addSource(kind, name) }
            },
            onDismiss = { showAdd = false },
        )
    }

    if (confirmDelete) {
        val target = selected
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = ObsColors.Panel,
            title = { Text("Remove source?", color = ObsColors.TextPrimary) },
            text = {
                Text(
                    "“${target?.name}” will be removed from this scene.",
                    color = ObsColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    if (target != null) {
                        run { repository.removeSceneItem(target) }
                        selectedId = null
                    }
                }) { Text("Remove", color = ObsColors.Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = ObsColors.TextSecondary)
                }
            },
        )
    }

    sheetItem?.let { item ->
        SourcePropertiesSheet(
            item = item,
            repository = repository,
            onDismiss = { sheetItem = null },
            onError = onError,
            onToast = onToast,
        )
    }
}

// ------------------------------------------------------------------ row

@Composable
private fun SourceRow(
    item: SceneItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleVisible: () -> Unit,
    onToggleLock: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) ObsColors.Button else Color.Transparent)
            .clickable { onClick() }
            .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = iconFor(item),
            contentDescription = null,
            tint = if (item.enabled) ObsColors.TextSecondary else ObsColors.TextSecondary.copy(alpha = 0.4f),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = item.name,
            color = if (item.enabled) ObsColors.TextPrimary else ObsColors.TextSecondary.copy(alpha = 0.6f),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onToggleVisible, modifier = Modifier.size(34.dp)) {
            Icon(
                if (item.enabled) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                contentDescription = if (item.enabled) "Hide" else "Show",
                tint = if (item.enabled) ObsColors.TextPrimary else ObsColors.TextSecondary.copy(alpha = 0.5f),
                modifier = Modifier.size(17.dp),
            )
        }
        IconButton(onClick = onToggleLock, modifier = Modifier.size(34.dp)) {
            Icon(
                if (item.locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                contentDescription = if (item.locked) "Unlock" else "Lock",
                tint = if (item.locked) ObsColors.Amber else ObsColors.TextSecondary.copy(alpha = 0.6f),
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

private fun iconFor(item: SceneItem): ImageVector {
    if (item.sourceType == "scene") return Icons.Filled.Layers
    val kind = item.inputKind ?: return Icons.Filled.Widgets
    return when {
        kind.contains("image") -> Icons.Filled.Image
        kind.contains("text") -> Icons.Filled.TextFields
        kind.contains("media") || kind.contains("ffmpeg") || kind.contains("vlc") ->
            Icons.Filled.PlayArrow
        kind.contains("browser") -> Icons.Filled.Language
        kind.contains("game") -> Icons.Filled.SportsEsports
        kind.contains("camera") || kind.contains("v4l2") || kind.contains("av") ->
            Icons.Filled.Videocam
        kind.contains("mic") || kind.contains("audio_input") || kind.contains("wasapi_input") ->
            Icons.Filled.Mic
        kind.contains("capture") || kind.contains("screen") || kind.contains("xcomposite") ||
            kind.contains("xshm") || kind.contains("monitor") || kind.contains("window") ||
            kind.contains("desktop") -> Icons.Filled.Window
        else -> Icons.Filled.Widgets
    }
}

// ------------------------------------------------------------------ add dialog

@Composable
private fun AddSourceDialog(
    kinds: List<String>,
    onAdd: (kind: String, name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var filterText by remember { mutableStateOf("") }
    var chosenKind by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }

    val filtered = remember(filterText, kinds) {
        if (filterText.isBlank()) kinds
        else kinds.filter { it.contains(filterText.trim(), ignoreCase = true) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .background(ObsColors.Panel)
                .border(1.dp, ObsColors.Border, RoundedCornerShape(6.dp))
                .padding(16.dp),
        ) {
            Text("Add source", color = ObsColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name (optional)") },
                singleLine = true,
                colors = obsFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = filterText,
                onValueChange = { filterText = it },
                label = { Text("Search source types") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null, tint = ObsColors.TextSecondary) },
                colors = obsFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
            if (kinds.isEmpty()) {
                Text("Loading source types…", color = ObsColors.TextSecondary, fontSize = 12.sp)
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    filtered.forEach { kind ->
                        val displayName = kind.removeSuffix("_v2").removeSuffix("_v3")
                        val isSelected = chosenKind == kind
                        Text(
                            text = displayName,
                            color = if (isSelected) Color.White else ObsColors.TextPrimary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isSelected) ObsColors.AccentBlue else Color.Transparent)
                                .clickable {
                                    chosenKind = kind
                                    if (name.isBlank()) name = displayName
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel", color = ObsColors.TextSecondary) }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = {
                        val kind = chosenKind ?: return@TextButton
                        val finalName = name.trim().ifBlank {
                            kind.removeSuffix("_v2").removeSuffix("_v3")
                        }
                        onAdd(kind, finalName)
                    },
                    enabled = chosenKind != null,
                ) { Text("Add", color = ObsColors.AccentBlueBright) }
            }
        }
    }
}

// ------------------------------------------------------------------ properties / filters sheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourcePropertiesSheet(
    item: SceneItem,
    repository: ObsRepository,
    onDismiss: () -> Unit,
    onError: (String?) -> Unit,
    onToast: (String) -> Unit,
) {
    var tab by remember(item.id) { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsColors.Panel,
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.name,
                    color = ObsColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = (item.inputKind ?: item.sourceType).removeSuffix("_v2"),
                    color = ObsColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(8.dp))
            TabRow(
                selectedTabIndex = tab,
                containerColor = ObsColors.PanelAlt,
                contentColor = ObsColors.AccentBlueBright,
            ) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Properties") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Filters") })
            }
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (tab == 0) {
                    PropertiesTab(item, repository, onError, onToast)
                } else {
                    FiltersTab(item, repository, onError)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PropertiesTab(
    item: SceneItem,
    repository: ObsRepository,
    onError: (String?) -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()

    if (item.sourceType != "input") {
        Text(
            text = if (item.isGroup == true) {
                "“${item.name}” is a group. Groups are managed inside OBS."
            } else {
                "“${item.name}” is a scene. Edit its sources from the Sources list."
            },
            color = ObsColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
        return
    }

    var settingsMap by remember(item.id) { mutableStateOf<Map<String, JsonElement>?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }

    LaunchedEffect(item.id) {
        runCatching {
            val (_, settings) = repository.getInputSettings(item.name)
            settingsMap = settings
        }.onFailure { onError(it.message) }
        loading = false
    }

    when {
        loading -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = ObsColors.AccentBlueBright, modifier = Modifier.size(24.dp))
        }

        settingsMap == null -> Text("Could not load settings", color = ObsColors.TextSecondary, fontSize = 12.sp)

        settingsMap!!.isEmpty() -> Text("No editable settings", color = ObsColors.TextSecondary, fontSize = 12.sp)

        else -> {
            val current = settingsMap!!
            current.forEach { (key, value) ->
                SettingEditor(key = key, value = value) { newValue ->
                    settingsMap = current + (key to newValue)
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(6.dp))
            ObsButton(
                text = "Apply settings",
                onClick = {
                    scope.launch {
                        runCatching {
                            repository.setInputSettings(
                                item.name,
                                buildJsonObject { current.forEach { (k, v) -> put(k, v) } },
                            )
                            onToast("Settings applied")
                        }.onFailure { onError(it.message) }
                    }
                },
            )
        }
    }
}

/** Generic settings editor: switches for booleans, text fields for strings/numbers. */
@Composable
private fun SettingEditor(key: String, value: JsonElement, onChange: (JsonElement) -> Unit) {
    val prettyKey = key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    when (value) {
        is JsonPrimitive -> {
            val content = value.content
            val boolValue = if (!value.isString) value.booleanOrNull else null
            val isNumber = !value.isString &&
                (value.intOrNull != null || value.doubleOrNull != null)
            when {
                boolValue != null -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        prettyKey,
                        color = ObsColors.TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = boolValue,
                        onCheckedChange = { onChange(JsonPrimitive(it)) },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = ObsColors.AccentBlue,
                            uncheckedTrackColor = ObsColors.Button,
                        ),
                    )
                }

                isNumber -> NumberField(
                    label = prettyKey,
                    initial = content,
                    isInt = value.intOrNull != null,
                    onChange = onChange,
                )

                else -> {
                    var text by remember(key, content) { mutableStateOf(content) }
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            onChange(JsonPrimitive(it))
                        },
                        label = { Text(prettyKey) },
                        singleLine = true,
                        colors = obsFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        else -> {
            var text by remember(key) { mutableStateOf(value.toString()) }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    onChange(JsonPrimitive(it))
                },
                label = { Text(prettyKey) },
                singleLine = true,
                colors = obsFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NumberField(
    label: String,
    initial: String,
    isInt: Boolean,
    onChange: (JsonElement) -> Unit,
) {
    var text by remember(label, initial) { mutableStateOf(initial) }
    OutlinedTextField(
        value = text,
        onValueChange = { newValue ->
            text = newValue
            if (isInt) {
                newValue.toIntOrNull()?.let { onChange(JsonPrimitive(it)) }
            } else {
                newValue.toDoubleOrNull()?.let { onChange(JsonPrimitive(it)) }
            }
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = obsFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

// ------------------------------------------------------------------ filters tab

@Composable
private fun FiltersTab(
    item: SceneItem,
    repository: ObsRepository,
    onError: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var filters by remember(item.id) { mutableStateOf<List<SourceFilter>?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }
    var editing by remember(item.id) { mutableStateOf<SourceFilter?>(null) }
    var showAddFilter by remember(item.id) { mutableStateOf(false) }

    fun load() {
        scope.launch {
            runCatching { filters = repository.getFilters(item.name) }
                .onFailure { onError(it.message) }
            loading = false
        }
    }

    LaunchedEffect(item.id) { load() }

    if (editing != null) {
        FilterSettingsView(
            filter = editing!!,
            sourceName = item.name,
            repository = repository,
            onBack = { editing = null; load() },
            onError = onError,
        )
        return
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Filters", color = ObsColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { showAddFilter = true }, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Filled.Add, "Add filter", tint = ObsColors.TextSecondary, modifier = Modifier.size(18.dp))
        }
    }

    when {
        loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = ObsColors.AccentBlueBright, modifier = Modifier.size(24.dp))
        }

        filters.isNullOrEmpty() -> Text(
            "No filters on this source",
            color = ObsColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(vertical = 8.dp),
        )

        else -> filters!!.forEach { filter ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { editing = filter }
                        .padding(vertical = 6.dp),
                ) {
                    Text(filter.name, color = ObsColors.TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        filter.kind.removeSuffix("_v2"),
                        color = ObsColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                Switch(
                    checked = filter.enabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            runCatching {
                                repository.setFilterEnabled(item.name, filter.name, enabled)
                                filters = filters?.map {
                                    if (it.name == filter.name) it.copy(enabled = enabled) else it
                                }
                            }.onFailure { onError(it.message) }
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = ObsColors.AccentBlue,
                        uncheckedTrackColor = ObsColors.Button,
                    ),
                )
                IconButton(
                    onClick = {
                        scope.launch {
                            runCatching {
                                repository.removeFilter(item.name, filter.name)
                                load()
                            }.onFailure { onError(it.message) }
                        }
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        "Remove filter",
                        tint = ObsColors.TextSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            HorizontalDivider(color = ObsColors.Border.copy(alpha = 0.5f))
        }
    }

    if (showAddFilter) {
        AddFilterDialog(
            sourceName = item.name,
            repository = repository,
            onAdd = { name, kind ->
                showAddFilter = false
                scope.launch {
                    runCatching {
                        repository.addFilter(item.name, name, kind)
                        load()
                    }.onFailure { onError(it.message) }
                }
            },
            onDismiss = { showAddFilter = false },
            onError = onError,
        )
    }
}

@Composable
private fun AddFilterDialog(
    sourceName: String,
    repository: ObsRepository,
    onAdd: (name: String, kind: String) -> Unit,
    onDismiss: () -> Unit,
    onError: (String?) -> Unit,
) {
    var kinds by remember { mutableStateOf<List<String>?>(null) }
    var chosen by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        runCatching { kinds = repository.getFilterKinds() }.onFailure { onError(it.message) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .background(ObsColors.Panel)
                .border(1.dp, ObsColors.Border, RoundedCornerShape(6.dp))
                .padding(16.dp),
        ) {
            Text("Add filter", color = ObsColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Filter name") },
                singleLine = true,
                colors = obsFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                (kinds ?: emptyList()).forEach { kind ->
                    val displayName = kind.removeSuffix("_v2")
                    val isSelected = chosen == kind
                    Text(
                        displayName,
                        color = if (isSelected) Color.White else ObsColors.TextPrimary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isSelected) ObsColors.AccentBlue else Color.Transparent)
                            .clickable {
                                chosen = kind
                                if (name.isBlank()) name = displayName
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel", color = ObsColors.TextSecondary) }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = {
                        val kind = chosen ?: return@TextButton
                        onAdd(name.trim().ifBlank { kind.removeSuffix("_v2") }, kind)
                    },
                    enabled = chosen != null,
                ) { Text("Add", color = ObsColors.AccentBlueBright) }
            }
        }
    }
}

@Composable
private fun FilterSettingsView(
    filter: SourceFilter,
    sourceName: String,
    repository: ObsRepository,
    onBack: () -> Unit,
    onError: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var settingsMap by remember(filter.name) { mutableStateOf<Map<String, JsonElement>?>(null) }
    var loading by remember(filter.name) { mutableStateOf(true) }

    LaunchedEffect(filter.name) {
        runCatching {
            settingsMap = repository.getFilterSettings(sourceName, filter.name)
        }.onFailure { onError(it.message) }
        loading = false
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("← Back", color = ObsColors.TextSecondary) }
        Spacer(Modifier.width(4.dp))
        Text(
            filter.name,
            color = ObsColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    when {
        loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = ObsColors.AccentBlueBright, modifier = Modifier.size(24.dp))
        }

        settingsMap == null -> Text("Could not load filter settings", color = ObsColors.TextSecondary, fontSize = 12.sp)

        settingsMap!!.isEmpty() -> Text("No editable settings", color = ObsColors.TextSecondary, fontSize = 12.sp)

        else -> {
            val current = settingsMap!!
            current.forEach { (key, value) ->
                SettingEditor(key = key, value = value) { newValue ->
                    settingsMap = current + (key to newValue)
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(6.dp))
            ObsButton(
                text = "Apply filter settings",
                onClick = {
                    scope.launch {
                        runCatching {
                            repository.setFilterSettings(
                                sourceName,
                                filter.name,
                                buildJsonObject { current.forEach { (k, v) -> put(k, v) } },
                            )
                        }.onFailure { onError(it.message) }
                    }
                },
            )
        }
    }
}
