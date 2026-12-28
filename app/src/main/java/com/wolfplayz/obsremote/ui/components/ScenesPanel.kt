package com.wolfplayz.obsremote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfplayz.obsremote.data.ObsRepository
import com.wolfplayz.obsremote.data.model.ObsScene
import com.wolfplayz.obsremote.data.model.ObsState
import com.wolfplayz.obsremote.ui.obsFieldColors
import com.wolfplayz.obsremote.ui.theme.ObsColors
import kotlinx.coroutines.launch

private enum class SceneDialog { NONE, ADD, RENAME, DELETE }

@Composable
fun ScenesPanel(
    repository: ObsRepository,
    state: ObsState,
    modifier: Modifier = Modifier,
    onError: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf(SceneDialog.NONE) }
    var dialogName by remember { mutableStateOf("") }

    fun run(onError: (String?) -> Unit, block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }.onFailure { onError(it.message) }
        }
    }

    Panel(
        title = "SCENES",
        modifier = modifier,
        actions = {
            IconButton(onClick = { dialogName = ""; dialog = SceneDialog.ADD }) {
                Icon(Icons.Filled.Add, contentDescription = "Add scene", tint = ObsColors.TextSecondary)
            }
            IconButton(
                onClick = { dialog = SceneDialog.RENAME },
                enabled = selected != null,
            ) {
                Icon(Icons.Filled.Edit, contentDescription = "Rename scene", tint = ObsColors.TextSecondary)
            }
            IconButton(
                onClick = { dialog = SceneDialog.DELETE },
                enabled = selected != null && state.scenes.size > 1,
            ) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete scene", tint = ObsColors.TextSecondary)
            }
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (state.scenes.isEmpty()) {
                Text(
                    "No scenes",
                    color = ObsColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp),
                )
            }
            state.scenes.forEach { scene ->
                SceneRow(
                    scene = scene,
                    isProgram = scene.name == state.programScene,
                    isPreview = state.studioMode && scene.name == state.previewScene,
                    studioMode = state.studioMode,
                    isSelected = selected == scene.name,
                    onClick = {
                        selected = scene.name
                        run(onError) { repository.selectScene(scene.name) }
                    },
                )
            }
        }
    }

    when (dialog) {
        SceneDialog.NONE -> Unit

        SceneDialog.ADD -> NameDialog(
            title = "Add scene",
            label = "Scene name",
            initial = dialogName,
            onConfirm = { name ->
                dialog = SceneDialog.NONE
                run(onError) { repository.createScene(name) }
            },
            onDismiss = { dialog = SceneDialog.NONE },
        )

        SceneDialog.RENAME -> NameDialog(
            title = "Rename scene",
            label = "New name",
            initial = selected ?: "",
            onConfirm = { name ->
                val old = selected
                dialog = SceneDialog.NONE
                if (old != null) {
                    run(onError) { repository.renameScene(old, name) }
                    selected = name
                }
            },
            onDismiss = { dialog = SceneDialog.NONE },
        )

        SceneDialog.DELETE -> {
            val target = selected
            AlertDialog(
                onDismissRequest = { dialog = SceneDialog.NONE },
                containerColor = ObsColors.Panel,
                title = { Text("Delete scene?", color = ObsColors.TextPrimary) },
                text = {
                    Text(
                        "“$target” and all its sources will be removed from OBS.",
                        color = ObsColors.TextSecondary,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        dialog = SceneDialog.NONE
                        if (target != null) {
                            run(onError) { repository.removeScene(target) }
                            selected = null
                        }
                    }) { Text("Delete", color = ObsColors.Danger) }
                },
                dismissButton = {
                    TextButton(onClick = { dialog = SceneDialog.NONE }) {
                        Text("Cancel", color = ObsColors.TextSecondary)
                    }
                },
            )
        }
    }
}

@Composable
private fun SceneRow(
    scene: ObsScene,
    isProgram: Boolean,
    isPreview: Boolean,
    studioMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val background = when {
        isProgram -> ObsColors.AccentBlue
        isSelected -> ObsColors.Button
        else -> Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .then(
                if (studioMode && isPreview && !isProgram) {
                    Modifier.border(1.dp, ObsColors.AccentBlueBright, RoundedCornerShape(0.dp))
                } else {
                    Modifier
                },
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = scene.name,
            color = if (isProgram) Color.White else ObsColors.TextPrimary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (studioMode) {
            when {
                isProgram -> Chip("PGM", background = Color(0x66000000), foreground = Color.White)
                isPreview -> Chip("PREVIEW", background = Color(0x66000000), foreground = ObsColors.AccentBlueBright)
            }
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    label: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsColors.Panel,
        title = { Text(title, color = ObsColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(label) },
                singleLine = true,
                colors = obsFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) { Text("OK", color = ObsColors.AccentBlueBright) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = ObsColors.TextSecondary) }
        },
    )
}
