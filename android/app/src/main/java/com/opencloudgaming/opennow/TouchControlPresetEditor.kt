package com.opencloudgaming.opennow

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.opencloudgaming.opennow.ui.controls.ControlNavigationRow

/** Shared by app settings and the in-stream editor. Full-screen visual preset & theme studio. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TouchControlPresetEditor(
    touch: AndroidTouchSettings,
    presets: List<TouchControlPreset>,
    onTouchChange: (AndroidTouchSettings) -> Unit,
    onPresetsChange: (List<TouchControlPreset>) -> Unit,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var open by rememberSaveable { mutableStateOf(false) }
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var savingDialog by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var genreName by rememberSaveable { mutableStateOf(TouchPresetGenre.Custom.name) }
    var code by rememberSaveable { mutableStateOf("") }
    var sharing by rememberSaveable { mutableStateOf(false) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val applied = stringResource(R.string.touch_preset_applied)
    val saved = stringResource(R.string.touch_preset_saved)
    val deleted = stringResource(R.string.touch_preset_deleted)
    val tooLarge = stringResource(R.string.game_touch_layout_share_too_large)

    ControlNavigationRow(
        label = stringResource(R.string.touch_presets_themes),
        value = touchLayoutSummaryBadges(touch).firstOrNull(),
        onClick = { open = true },
    )
    if (!open) return

    val builtins = remember { builtinTouchPresets() }
    var selectedBuiltinId by remember { mutableStateOf(builtins.firstOrNull()?.id.orEmpty()) }
    var selectedSavedId by remember(presets) { mutableStateOf(presets.firstOrNull()?.id) }

    Dialog(
        onDismissRequest = { open = false },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.93f),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF0C1018),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            tonalElevation = 8.dp,
        ) {
            Column(Modifier.fillMaxSize()) {
                // Header + Studio Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF121826))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.touch_presets_themes),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            0 to stringResource(R.string.touch_studio_tab_builtin),
                            1 to stringResource(R.string.touch_studio_tab_saved),
                            2 to stringResource(R.string.touch_studio_tab_themes),
                        ).forEach { (idx, label) ->
                            val selected = activeTab == idx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) Color(0xFFFFB300) else Color.White.copy(alpha = 0.08f))
                                    .clickable { activeTab = idx; notice = null }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    IconButton(onClick = { open = false }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.touch_editor_close), tint = Color.White)
                    }
                }

                notice?.let { msg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF16A34A).copy(alpha = 0.22f))
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(msg, color = Color(0xFF86EFAC), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                when (activeTab) {
                    0 -> {
                        val previewPreset = builtins.firstOrNull { it.id == selectedBuiltinId } ?: builtins.first()
                        PresetGalleryPane(
                            presets = builtins,
                            selectedPreset = previewPreset,
                            onSelectPreset = { selectedBuiltinId = it.id },
                            primaryActionLabel = stringResource(R.string.touch_studio_apply_preset),
                            onPrimaryAction = {
                                onTouchChange(touch.applyingBuiltinPreset(previewPreset))
                                notice = applied
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth().padding(14.dp),
                        )
                    }
                    1 -> {
                        val previewSaved = presets.firstOrNull { it.id == selectedSavedId } ?: presets.firstOrNull()
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = { savingDialog = true },
                                    enabled = presets.size < MAX_TOUCH_PRESETS,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.touch_preset_save_current), fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { code = ""; invalid = false; sharing = true },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.touch_preset_import), fontSize = 12.sp)
                                }
                                if (presets.size >= MAX_TOUCH_PRESETS) {
                                    Text(stringResource(R.string.touch_preset_limit), color = Color(0xFFFCA5A5), fontSize = 11.sp)
                                }
                            }
                            if (previewSaved == null) {
                                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = stringResource(R.string.touch_studio_empty_saved),
                                        color = Color.White.copy(alpha = 0.65f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            } else {
                                PresetGalleryPane(
                                    presets = presets,
                                    selectedPreset = previewSaved,
                                    onSelectPreset = { selectedSavedId = it.id },
                                    primaryActionLabel = stringResource(R.string.touch_preset_load),
                                    onPrimaryAction = {
                                        onTouchChange(touch.applyingTouchPreset(previewSaved))
                                        notice = applied
                                    },
                                    secondaryActions = {
                                        OutlinedButton(
                                            onClick = {
                                                onPresetsChange(presets.map {
                                                    if (it.id == previewSaved.id) it.copy(controls = touch.normalizedPresetControls()) else it
                                                })
                                                notice = saved
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        ) {
                                            Text(stringResource(R.string.touch_preset_replace), fontSize = 12.sp)
                                        }
                                        IconButton(onClick = {
                                            val exported = exportTouchPreset(previewSaved)
                                            if (exported.length <= MAX_TOUCH_PRESET_CODE) {
                                                code = exported; invalid = false; sharing = true
                                            } else {
                                                notice = tooLarge
                                            }
                                        }) {
                                            Icon(Icons.Rounded.Share, stringResource(R.string.touch_preset_export_yaml), tint = Color.White)
                                        }
                                        IconButton(onClick = {
                                            onPresetsChange(presets.filterNot { it.id == previewSaved.id })
                                            notice = deleted
                                        }) {
                                            Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.touch_preset_delete), tint = Color(0xFFF87171))
                                        }
                                    },
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                            }
                        }
                    }
                    else -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TouchControllerSkinPreview(
                                style = touch.touchControllerStyle,
                                tint = touch.touchSkinTint,
                                opacity = touch.opacity,
                                buttonBackgroundOpacity = touch.buttonBackgroundOpacity,
                                showLabels = touch.touchButtonLabels,
                            )
                            TouchLayoutBlueprintPreview(
                                controls = touch,
                                modifier = Modifier.fillMaxWidth().height(160.dp),
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TouchTheme.entries.forEach { theme ->
                                    OutlinedButton(
                                        onClick = { onTouchChange(theme.apply(touch)); notice = applied },
                                    ) {
                                        Text(stringResource(theme.titleRes))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (savingDialog) AlertDialog(
        onDismissRequest = { savingDialog = false },
        title = { Text(stringResource(R.string.touch_preset_save_current)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(64) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.touch_preset_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(240) },
                    label = { Text(stringResource(R.string.touch_preset_description)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.touch_preset_genre), style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TouchPresetGenre.entries.forEach { genre ->
                        FilterChip(
                            selected = genreName == genre.name,
                            onClick = { genreName = genre.name },
                            label = { Text(genre.name) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && presets.size < MAX_TOUCH_PRESETS,
                onClick = {
                    val created = newTouchPreset(name, touch, TouchPresetGenre.valueOf(genreName), description)
                    onPresetsChange(presets + created)
                    selectedSavedId = created.id
                    name = ""; description = ""; genreName = TouchPresetGenre.Custom.name
                    notice = saved
                    savingDialog = false
                },
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = { savingDialog = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    )

    if (sharing) AlertDialog(
        onDismissRequest = { sharing = false },
        title = { Text(stringResource(R.string.touch_preset_code)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.touch_preset_code_hint))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.take(MAX_TOUCH_PRESET_CODE + 1); invalid = false },
                    isError = invalid,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                )
                TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }, enabled = code.isNotBlank()) {
                    Text(stringResource(R.string.touch_preset_copy))
                }
                if (invalid) Text(stringResource(R.string.touch_preset_invalid), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val imported = importTouchPreset(code)
                    if (imported == null) invalid = true else {
                        onPresetsChange(presets + imported)
                        selectedSavedId = imported.id
                        notice = saved
                        sharing = false
                    }
                },
                enabled = presets.size < MAX_TOUCH_PRESETS && code.isNotBlank(),
            ) { Text(stringResource(R.string.touch_preset_import)) }
        },
        dismissButton = {
            TextButton(onClick = { sharing = false }) { Text(stringResource(R.string.touch_editor_close)) }
        },
    )
}

@Composable
private fun PresetGalleryPane(
    presets: List<TouchControlPreset>,
    selectedPreset: TouchControlPreset,
    onSelectPreset: (TouchControlPreset) -> Unit,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActions: @Composable () -> Unit = {},
) {
    val accent = touchLayoutAccentColor(selectedPreset.controls)
    val isArpg = touchLayoutPreviewKind(selectedPreset.controls) == TouchLayoutPreviewKind.ArpgSkillWheel
    var showMenuMode by remember(selectedPreset.id) { mutableStateOf(false) }

    BoxWithConstraints(modifier) {
        val split = maxWidth >= 560.dp
        if (split) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LazyColumn(
                    modifier = Modifier.weight(0.38f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(presets, key = { it.id }) { preset ->
                        PresetStudioListCard(
                            preset = preset,
                            selected = preset.id == selectedPreset.id,
                            onClick = { onSelectPreset(preset) },
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(0.62f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = selectedPreset.name,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        if (isArpg) {
                            ArpgPreviewModeToggle(showMenuMode = showMenuMode, onChange = { showMenuMode = it })
                        }
                    }
                    TouchLayoutBlueprintPreview(
                        controls = selectedPreset.controls,
                        showArpgMenuMode = isArpg && showMenuMode,
                        modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = 130.dp),
                    )
                    TouchLayoutFeatureChips(controls = selectedPreset.controls)
                    if (selectedPreset.description.isNotBlank()) {
                        Text(
                            text = selectedPreset.description,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onPrimaryAction,
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(primaryActionLabel, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        }
                        secondaryActions()
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isArpg) {
                    ArpgPreviewModeToggle(showMenuMode = showMenuMode, onChange = { showMenuMode = it })
                }
                TouchLayoutBlueprintPreview(
                    controls = selectedPreset.controls,
                    showArpgMenuMode = isArpg && showMenuMode,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                )
                TouchLayoutFeatureChips(controls = selectedPreset.controls)
                if (selectedPreset.description.isNotBlank()) {
                    Text(
                        text = selectedPreset.description,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(presets, key = { it.id }) { preset ->
                        PresetStudioListCard(
                            preset = preset,
                            selected = preset.id == selectedPreset.id,
                            onClick = { onSelectPreset(preset) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onPrimaryAction,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(primaryActionLabel, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                    secondaryActions()
                }
            }
        }
    }
}

@Composable
private fun PresetStudioListCard(
    preset: TouchControlPreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val accent = touchLayoutAccentColor(preset.controls)
    val badges = touchLayoutSummaryBadges(preset.controls)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else Color(0xFF141A26),
        border = BorderStroke(
            width = if (selected) 1.6.dp else 1.dp,
            color = if (selected) accent else Color.White.copy(alpha = 0.12f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = preset.name,
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = (listOf(preset.genre.name) + badges.take(2)).joinToString(" · "),
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
