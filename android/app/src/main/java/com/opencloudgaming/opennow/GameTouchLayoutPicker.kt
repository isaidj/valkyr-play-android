package com.opencloudgaming.opennow

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun GameTouchLayoutPicker(
    gameKey: String,
    gameTitle: String?,
    layouts: GameTouchLayouts?,
    touchSettings: AndroidTouchSettings,
    keyboardOverlayActive: Boolean,
    viewModel: OpenNowViewModel,
    defaultControls: AndroidTouchSettings = AndroidTouchSettings(),
) {
    GameTouchLayoutPicker(
        gameTitle = gameTitle,
        layouts = layouts ?: GameTouchLayouts(),
        onSelect = { viewModel.selectGameTouchLayout(gameKey, it) },
        onCreate = { viewModel.createGameTouchLayout(gameKey, it) },
        onDelete = { viewModel.deleteGameTouchLayout(gameKey, it) },
        onAdd = { name, controls -> viewModel.addGameTouchLayout(gameKey, name, controls) },
        hudBase = touchSettings.takeIf { keyboardOverlayActive },
        activeControls = touchSettings,
        defaultControls = defaultControls,
        onReloadRemote = { viewModel.refreshRemoteTouchProfiles(null, manual = true) },
        canResetLayout = viewModel::canResetCuratedGameTouchLayout,
        onResetLayout = viewModel::resetCuratedGameTouchLayout,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameTouchLayoutPicker(
    gameTitle: String?,
    layouts: GameTouchLayouts,
    onSelect: (String?) -> Unit,
    onCreate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onAdd: ((String, AndroidTouchSettings) -> Unit)? = null,
    hudBase: AndroidTouchSettings? = null,
    activeControls: AndroidTouchSettings = layouts.selected?.controls ?: AndroidTouchSettings(),
    defaultControls: AndroidTouchSettings = AndroidTouchSettings(),
    onReloadRemote: (() -> Unit)? = null,
    canResetLayout: (String) -> Boolean = { false },
    onResetLayout: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var importing by rememberSaveable { mutableStateOf(false) }
    var generating by rememberSaveable { mutableStateOf(false) }
    val selected = layouts.selected
    val defaultName = stringResource(R.string.game_touch_layout_default)
    val accent = touchLayoutAccentColor(activeControls)

    // Visual Active Layout Hero Card (replaces the old cramped single-line row).
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { open = true },
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF111622),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.game_touch_layouts).uppercase(),
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                    )
                    Text(
                        text = selected?.name ?: defaultName,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.22f))
                        .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.touch_studio_explore),
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            TouchLayoutBlueprintPreview(
                controls = activeControls,
                compact = true,
                modifier = Modifier.fillMaxWidth().height(126.dp),
            )
            TouchLayoutFeatureChips(controls = activeControls)
        }
    }

    val deleting = deletingId?.let { id -> layouts.layouts.firstOrNull { it.id == id } }
    when {
        deleting != null -> AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text(stringResource(R.string.game_touch_layout_delete_title, deleting.name)) },
            text = { Text(stringResource(R.string.game_touch_layout_delete_hint)) },
            confirmButton = {
                TextButton(onClick = { onDelete(deleting.id); deletingId = null }) {
                    Text(stringResource(R.string.touch_preset_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingId = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
        creating -> AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text(stringResource(R.string.game_touch_layout_new)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.game_touch_layout_new_hint, selected?.name ?: defaultName))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.filterNot(Char::isISOControl).take(MAX_GAME_TOUCH_LAYOUT_NAME_LENGTH) },
                        label = { Text(stringResource(R.string.game_touch_layout_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = { onCreate(name); creating = false; open = false },
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { creating = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
        importing && onAdd != null -> ImportGameTouchLayoutDialog(
            onDismiss = { importing = false },
            onImport = { preset ->
                onAdd(preset.name, preset.controls)
                importing = false
                open = false
            },
        )
        generating && onAdd != null && hudBase != null && gameTouchHudGeneratorSupported() -> GameTouchHudDialog(
            gameTitle = gameTitle.orEmpty(),
            onDismiss = { generating = false },
            onSave = { layoutName, buttons ->
                onAdd(layoutName, hudBase.withGeneratedHud(buttons))
                generating = false
                open = false
            },
        )
        open -> GameTouchLayoutStudioDialog(
            gameTitle = gameTitle,
            defaultName = defaultName,
            defaultControls = defaultControls,
            layouts = layouts,
            canImportOrShare = onAdd != null,
            canGenerateHud = onAdd != null && gameTouchHudGeneratorSupported() && hudBase != null,
            showGenerateKeyboardHint = onAdd != null && gameTouchHudGeneratorSupported() && hudBase == null,
            onDismiss = { open = false },
            onApply = { layoutId ->
                onSelect(layoutId)
                open = false
            },
            onCreateClick = { name = ""; creating = true },
            onImportClick = { importing = true },
            onReloadRemote = onReloadRemote,
            canResetLayout = canResetLayout,
            onResetLayout = onResetLayout,
            onGenerateClick = { generating = true },
            onShare = { target ->
                val code = target.shareCode()
                if (code.length <= MAX_TOUCH_PRESET_CODE) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, code)
                    context.startActivity(Intent.createChooser(send, null))
                } else {
                    Toast.makeText(context, R.string.game_touch_layout_share_too_large, Toast.LENGTH_LONG).show()
                }
            },
            onDeleteClick = { deletingId = it },
        )
    }
}

private data class StudioLayoutEntry(
    val id: String?,
    val name: String,
    val controls: AndroidTouchSettings,
    val layout: GameTouchLayout? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameTouchLayoutStudioDialog(
    gameTitle: String?,
    defaultName: String,
    defaultControls: AndroidTouchSettings,
    layouts: GameTouchLayouts,
    canImportOrShare: Boolean,
    canGenerateHud: Boolean,
    showGenerateKeyboardHint: Boolean,
    onDismiss: () -> Unit,
    onApply: (String?) -> Unit,
    onCreateClick: () -> Unit,
    onImportClick: () -> Unit,
    onGenerateClick: () -> Unit,
    onShare: (GameTouchLayout) -> Unit,
    onDeleteClick: (String) -> Unit,
    onReloadRemote: (() -> Unit)? = null,
    canResetLayout: (String) -> Boolean = { false },
    onResetLayout: (String) -> Unit = {},
) {
    val entries = remember(defaultName, defaultControls, layouts.layouts) {
        listOf(StudioLayoutEntry(null, defaultName, defaultControls)) +
            layouts.layouts.map { StudioLayoutEntry(it.id, it.name, it.controls, it) }
    }
    var previewedId by remember(layouts.selectedId) { mutableStateOf(layouts.selectedId) }
    val previewEntry = entries.firstOrNull { it.id == previewedId } ?: entries.first()
    var previewArpgMenuMode by remember(previewEntry.id) { mutableStateOf(false) }
    val isPreviewActive = previewEntry.id == layouts.selectedId
    val isPreviewArpg = touchLayoutPreviewKind(previewEntry.controls) == TouchLayoutPreviewKind.ArpgSkillWheel
    val previewAccent = touchLayoutAccentColor(previewEntry.controls)

    Dialog(
        onDismissRequest = onDismiss,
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
                // Studio Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF121826))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.game_touch_layouts),
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                        gameTitle?.takeIf(String::isNotBlank)?.let {
                            Text(
                                text = it,
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onCreateClick,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.game_touch_layout_new), fontSize = 12.sp)
                    }
                    if (canImportOrShare) {
                        OutlinedButton(
                            onClick = onImportClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.game_touch_layout_import), fontSize = 12.sp)
                        }
                    }
                    if (onReloadRemote != null) {
                        OutlinedButton(
                            onClick = onReloadRemote,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.remote_touch_profiles_reload), fontSize = 12.sp)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.touch_editor_close), tint = Color.White)
                    }
                }

                // Responsive Split Pane (Landscape) or Stacked Studio (Portrait)
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(14.dp),
                ) {
                    val split = maxWidth >= 560.dp
                    if (split) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            // Left: Scrollable rich layout cards
                            LazyColumn(
                                modifier = Modifier.weight(0.38f).fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(entries, key = { it.id ?: "__default__" }) { entry ->
                                    LayoutStudioCard(
                                        entry = entry,
                                        selectedForPreview = entry.id == previewEntry.id,
                                        currentlyActive = entry.id == layouts.selectedId,
                                        onClick = { previewedId = entry.id },
                                    )
                                }
                            }

                            // Right: Large visual blueprint preview + info + actions
                            Column(
                                modifier = Modifier.weight(0.62f).fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = previewEntry.name,
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    )
                                    if (isPreviewArpg) {
                                        ArpgPreviewModeToggle(
                                            showMenuMode = previewArpgMenuMode,
                                            onChange = { previewArpgMenuMode = it },
                                        )
                                    }
                                }

                                TouchLayoutBlueprintPreview(
                                    controls = previewEntry.controls,
                                    showArpgMenuMode = isPreviewArpg && previewArpgMenuMode,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .heightIn(min = 135.dp),
                                )

                                TouchLayoutFeatureChips(controls = previewEntry.controls)

                                // Action bar
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = { onApply(previewEntry.id) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isPreviewActive) Color(0xFF1F2937) else previewAccent,
                                            contentColor = if (isPreviewActive) Color.White else Color.Black,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        if (isPreviewActive) {
                                            Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(
                                            text = stringResource(
                                                if (isPreviewActive) R.string.touch_studio_already_active
                                                else R.string.touch_studio_apply_layout,
                                            ),
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                        )
                                    }
                                    val targetLayout = previewEntry.layout
                                    if (targetLayout != null && canImportOrShare) {
                                        IconButton(onClick = { onShare(targetLayout) }) {
                                            Icon(Icons.Rounded.Share, stringResource(R.string.game_touch_layout_share), tint = Color.White.copy(alpha = 0.85f))
                                        }
                                    }
                                    if (targetLayout != null) {
                                        IconButton(onClick = { onDeleteClick(targetLayout.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.game_touch_layout_delete_selected), tint = Color(0xFFF87171))
                                        }
                                    }
                                    if (canGenerateHud) {
                                        TextButton(onClick = onGenerateClick) {
                                            Text(stringResource(R.string.game_touch_layout_generate), fontSize = 12.sp)
                                        }
                                    }
                                }
                                if (showGenerateKeyboardHint) {
                                    Text(
                                        text = stringResource(R.string.game_touch_layout_generate_keyboard_hint),
                                        color = Color.White.copy(alpha = 0.55f),
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    } else {
                        // Portrait layout: Big preview on top, scrollable cards in middle, sticky Apply bar at bottom.
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (isPreviewArpg) {
                                ArpgPreviewModeToggle(
                                    showMenuMode = previewArpgMenuMode,
                                    onChange = { previewArpgMenuMode = it },
                                )
                            }
                            TouchLayoutBlueprintPreview(
                                controls = previewEntry.controls,
                                showArpgMenuMode = isPreviewArpg && previewArpgMenuMode,
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                            )
                            TouchLayoutFeatureChips(controls = previewEntry.controls)
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(entries, key = { it.id ?: "__default__" }) { entry ->
                                    LayoutStudioCard(
                                        entry = entry,
                                        selectedForPreview = entry.id == previewEntry.id,
                                        currentlyActive = entry.id == layouts.selectedId,
                                        onClick = { previewedId = entry.id },
                                    )
                                }
                            }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Button(
                                    onClick = { onApply(previewEntry.id) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isPreviewActive) Color(0xFF1F2937) else previewAccent,
                                        contentColor = if (isPreviewActive) Color.White else Color.Black,
                                    ),
                                ) {
                                    Text(
                                        stringResource(
                                            if (isPreviewActive) R.string.touch_studio_already_active
                                            else R.string.touch_studio_apply_layout,
                                        ),
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                                val targetLayout = previewEntry.layout
                                if (targetLayout != null && canImportOrShare) {
                                    OutlinedButton(onClick = { onShare(targetLayout) }) {
                                        Text(stringResource(R.string.game_touch_layout_share))
                                    }
                                }
                                if (targetLayout != null && canResetLayout(targetLayout.id)) {
                                    OutlinedButton(onClick = { onResetLayout(targetLayout.id) }) {
                                        Text(stringResource(R.string.remote_touch_profiles_reset_layout))
                                    }
                                }
                                if (targetLayout != null) {
                                    TextButton(onClick = { onDeleteClick(targetLayout.id) }) {
                                        Text(stringResource(R.string.touch_preset_delete), color = Color(0xFFF87171))
                                    }
                                }
                                if (canGenerateHud) {
                                    OutlinedButton(onClick = onGenerateClick) {
                                        Text(stringResource(R.string.game_touch_layout_generate))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutStudioCard(
    entry: StudioLayoutEntry,
    selectedForPreview: Boolean,
    currentlyActive: Boolean,
    onClick: () -> Unit,
) {
    val accent = touchLayoutAccentColor(entry.controls)
    val badges = touchLayoutSummaryBadges(entry.controls)
    val borderColor = when {
        selectedForPreview -> accent
        currentlyActive -> Color(0xFF4ADE80).copy(alpha = 0.55f)
        else -> Color.White.copy(alpha = 0.12f)
    }
    val bgColor = if (selectedForPreview) accent.copy(alpha = 0.14f) else Color(0xFF141A26)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (selectedForPreview) 1.6.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = entry.name,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = if (selectedForPreview) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                )
                if (currentlyActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF16A34A).copy(alpha = 0.25f))
                            .border(1.dp, Color(0xFF4ADE80), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.touch_studio_active_badge),
                            color = Color(0xFF86EFAC),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
            Text(
                text = badges.take(2).joinToString(" · "),
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ArpgPreviewModeToggle(
    showMenuMode: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF141B29))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(
            false to stringResource(R.string.touch_studio_preview_combat),
            true to stringResource(R.string.touch_studio_preview_menu),
        ).forEach { (menuFlag, title) ->
            val selected = showMenuMode == menuFlag
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) Color(0xFFFFB300) else Color.Transparent)
                    .clickable { onChange(menuFlag) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = title,
                    color = if (selected) Color.Black else Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun ImportGameTouchLayoutDialog(onDismiss: () -> Unit, onImport: (TouchControlPreset) -> Unit) {
    var code by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.game_touch_layout_import)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.game_touch_layout_import_hint))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.take(MAX_TOUCH_PRESET_CODE + 1); invalid = false },
                    label = { Text(stringResource(R.string.touch_preset_code)) },
                    isError = invalid,
                    supportingText = if (invalid) ({ Text(stringResource(R.string.touch_preset_invalid)) }) else null,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = code.isNotBlank(), onClick = {
                val preset = importTouchPreset(code)
                if (preset != null) onImport(preset) else invalid = true
            }) { Text(stringResource(R.string.game_touch_layout_import)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
