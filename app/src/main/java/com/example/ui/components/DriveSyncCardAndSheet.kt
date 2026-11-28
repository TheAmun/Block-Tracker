package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.importer.GoogleDriveSheetFetcher
import com.example.data.model.DriveSyncConfig
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors

@Composable
fun DriveSyncBannerCard(
    config: DriveSyncConfig,
    isSyncing: Boolean,
    onOpenSettings: () -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val hasError = config.isConnected && !config.lastSyncError.isNullOrBlank()

    Surface(
        onClick = onOpenSettings,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasError) MaterialTheme.colorScheme.error.copy(alpha = 0.45f) else blockColors.cardBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("drive_sync_banner_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            hasError -> MaterialTheme.colorScheme.errorContainer
                            config.isConnected -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = when {
                            hasError -> Icons.Outlined.CloudOff
                            config.isConnected -> Icons.Outlined.CloudDone
                            else -> Icons.Outlined.CloudSync
                        },
                        contentDescription = null,
                        tint = when {
                            hasError -> MaterialTheme.colorScheme.error
                            config.isConnected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (config.isConnected) {
                        config.sheetLabel.trim().ifEmpty { strings.driveSheetDefaultLabel }
                    } else {
                        strings.driveSyncTitle
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val subtitle = when {
                    isSyncing -> strings.driveCheckingUpdates
                    hasError -> config.lastSyncError ?: strings.driveSyncIssueFallback
                    config.isConnected -> buildString {
                        val rel = strings.formatRelativeSyncTime(config.lastSyncMillis)
                        append(rel)
                        if (config.autoSyncEnabled) {
                            append(" • ")
                            append(strings.intervalShortLabel(config.autoSyncIntervalHours))
                        } else {
                            append(" • ${strings.driveManualMode}")
                        }
                    }
                    else -> strings.driveLinkSharedSheetPrompt
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (hasError) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (config.isConnected) {
                Surface(
                    onClick = { if (!isSyncing) onSyncNow() },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.testTag("drive_sync_now_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = strings.driveSyncNow,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isSyncing) strings.driveSyncing else strings.driveSyncNow,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = strings.driveConnect,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveSyncConfigSheet(
    currentConfig: DriveSyncConfig,
    isSyncing: Boolean,
    onDismiss: () -> Unit,
    onSaveAndSync: (sheetUrl: String, label: String, autoSyncEnabled: Boolean, intervalHours: Int) -> Unit,
    onDisconnect: () -> Unit
) {
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboardManager = LocalClipboardManager.current

    var sheetUrl by remember(currentConfig.sheetUrl) { mutableStateOf(currentConfig.sheetUrl) }
    var sheetLabel by remember(currentConfig.sheetLabel) { mutableStateOf(currentConfig.sheetLabel) }
    var autoSyncEnabled by remember(currentConfig.autoSyncEnabled) { mutableStateOf(currentConfig.autoSyncEnabled) }
    var intervalHours by remember(currentConfig.autoSyncIntervalHours) { mutableIntStateOf(currentConfig.autoSyncIntervalHours) }

    val validationError = remember(sheetUrl) {
        if (sheetUrl.isBlank()) null
        else runCatching { GoogleDriveSheetFetcher.resolveShareUrl(sheetUrl) }.exceptionOrNull()?.message
    }
    val canSave = sheetUrl.isNotBlank() && validationError == null && !isSyncing

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudSync,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = strings.driveSyncTitle,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = strings.driveSyncSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Sharing instructions callout
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = strings.driveInstructions,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }

            OutlinedTextField(
                value = sheetUrl,
                onValueChange = { sheetUrl = it },
                label = { Text(strings.driveLinkLabel) },
                placeholder = { Text("https://docs.google.com/spreadsheets/d/...") },
                isError = validationError != null,
                supportingText = if (validationError != null) {
                    { Text(validationError) }
                } else null,
                trailingIcon = {
                    IconButton(
                        onClick = {
                            clipboardManager.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { pasted ->
                                sheetUrl = pasted
                            }
                        },
                        modifier = Modifier.testTag("drive_paste_link_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = strings.drivePasteLinkCd
                        )
                    }
                },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drive_sheet_url_input")
            )

            OutlinedTextField(
                value = sheetLabel,
                onValueChange = { sheetLabel = it },
                label = { Text(strings.driveLabelOptional) },
                placeholder = { Text(strings.driveLabelPlaceholder) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drive_sheet_label_input")
            )

            // Auto-sync toggle
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.driveAutoUpdateTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = strings.driveAutoUpdateSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = autoSyncEnabled,
                            onCheckedChange = { autoSyncEnabled = it },
                            modifier = Modifier.testTag("drive_auto_sync_switch")
                        )
                    }

                    if (autoSyncEnabled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val options = listOf(
                            0 to strings.driveIntervalOnOpen,
                            6 to strings.driveInterval6h,
                            24 to strings.driveIntervalDaily
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            options.forEach { (hours, label) ->
                                FilterChip(
                                    selected = intervalHours == hours,
                                    onClick = { intervalHours = hours },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("drive_interval_$hours")
                                )
                            }
                        }
                    }
                }
            }

            if (currentConfig.isConnected && currentConfig.lastSyncSummary.isNotBlank()) {
                Text(
                    text = "${strings.driveLastSyncPrefix}: ${strings.formatRelativeSyncTime(currentConfig.lastSyncMillis)} — ${currentConfig.lastSyncSummary}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!currentConfig.lastSyncError.isNullOrBlank()) {
                Text(
                    text = currentConfig.lastSyncError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier.weight(0.85f)
                ) {
                    Text(strings.actionCancel)
                }
                Button(
                    onClick = {
                        onSaveAndSync(sheetUrl.trim(), sheetLabel.trim(), autoSyncEnabled, intervalHours)
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier
                        .weight(1.35f)
                        .testTag("drive_save_and_sync_btn")
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.driveSyncingEllipsis)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.driveSaveAndSync)
                    }
                }
            }

            if (currentConfig.isConnected) {
                TextButton(
                    onClick = onDisconnect,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .testTag("drive_disconnect_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LinkOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.driveDisconnect, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
