package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.backup.AutoBackupConfig
import com.example.backup.AutoBackupFormat
import com.example.backup.AutoBackupFrequency
import com.example.backup.AutoBackupManager
import com.example.backup.AutoBackupScheduler
import com.example.backup.AutoBackupStore
import com.example.domain.TrackerCalculationResult
import com.example.notifications.ReminderScheduler
import com.example.ui.theme.NumericFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AutoBackupSettingsCard(
    result: TrackerCalculationResult,
    onShowMessage: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var backupConfig by remember { mutableStateOf(AutoBackupStore.load(context)) }
    var showBackupTimePicker by remember { mutableStateOf(false) }
    var isBackingUp by remember { mutableStateOf(false) }

    fun updateBackupConfig(updated: AutoBackupConfig) {
        backupConfig = updated
        AutoBackupStore.save(context, updated)
        AutoBackupScheduler.syncSchedule(context, updated)
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val rawName = AutoBackupManager.extractFolderNameFromTreeUri(treeUri)
            val displayPath = AutoBackupManager.buildDisplayFolderPath(rawName)
            updateBackupConfig(
                backupConfig.copy(
                    treeUriString = treeUri.toString(),
                    displayFolderLabel = displayPath
                )
            )
            onShowMessage("Backup location set to $displayPath", false)
        }
    }

    if (showBackupTimePicker) {
        CycleTimePickerDialog(
            title = stringResource(R.string.label_backup_timer),
            subtitle = "Choose when CycleStreak runs your automatic ${backupConfig.frequency.label.lowercase()} backup",
            initialHour = backupConfig.hour,
            initialMinute = backupConfig.minute,
            confirmTestTag = "confirm_auto_backup_time_button",
            onDismiss = { showBackupTimePicker = false },
            onConfirmTime = { hour, minute ->
                showBackupTimePicker = false
                val updated = backupConfig.copy(hour = hour, minute = minute)
                updateBackupConfig(updated)
                onShowMessage(
                    "Auto backup timer set to ${AutoBackupScheduler.formatScheduleSummary(updated)}",
                    false
                )
            }
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (backupConfig.enabled) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (backupConfig.enabled) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Backup,
                            contentDescription = stringResource(R.string.cd_auto_backup_icon),
                            tint = if (backupConfig.enabled) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.section_auto_backup),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (backupConfig.enabled) {
                                "On · ${AutoBackupScheduler.formatScheduleSummary(backupConfig)}"
                            } else {
                                "Off · Tap to schedule Daily or Weekly backups"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (backupConfig.enabled) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = backupConfig.enabled,
                    onCheckedChange = { enabled ->
                        val updated = backupConfig.copy(enabled = enabled)
                        updateBackupConfig(updated)
                        if (enabled) {
                            onShowMessage(
                                "Auto backup scheduled: ${AutoBackupScheduler.formatScheduleSummary(updated)}",
                                false
                            )
                        }
                    },
                    modifier = Modifier.testTag("auto_backup_switch")
                )
            }

            Text(
                text = stringResource(R.string.auto_backup_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Frequency selector: Daily / Weekly
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.label_backup_frequency),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AutoBackupFrequency.entries.forEach { freq ->
                        FilterChip(
                            selected = backupConfig.frequency == freq,
                            onClick = { updateBackupConfig(backupConfig.copy(frequency = freq)) },
                            label = { Text(freq.label, fontWeight = FontWeight.SemiBold) },
                            modifier = Modifier.testTag("auto_backup_freq_${freq.name.lowercase()}")
                        )
                    }
                }
            }

            // Weekday selector when Weekly is chosen
            if (backupConfig.frequency == AutoBackupFrequency.WEEKLY) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AutoBackupConfig.WEEKDAYS.forEach { (calendarDay, shortLabel) ->
                        FilterChip(
                            selected = backupConfig.dayOfWeek == calendarDay,
                            onClick = { updateBackupConfig(backupConfig.copy(dayOfWeek = calendarDay)) },
                            label = { Text(shortLabel) },
                            modifier = Modifier.testTag("auto_backup_weekday_$calendarDay")
                        )
                    }
                }
            }

            // Timer Picker Row
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.label_backup_timer),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ReminderScheduler.formatTime12Hour(backupConfig.hour, backupConfig.minute),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = NumericFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = { showBackupTimePicker = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("auto_backup_pick_time_button")
                    ) {
                        Text("Pick Time")
                    }
                }
            }

            // Quick timer presets
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple(9, 0, "9:00 AM"),
                    Triple(13, 0, "1:00 PM"),
                    Triple(20, 0, "8:00 PM"),
                    Triple(23, 0, "11:00 PM")
                ).forEach { (h, m, label) ->
                    FilterChip(
                        selected = backupConfig.hour == h && backupConfig.minute == m,
                        onClick = { updateBackupConfig(backupConfig.copy(hour = h, minute = m)) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("auto_backup_preset_$h")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Changeable Backup Folder Location (Default: MyFolder/AppBackups/CycleStreak/)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = stringResource(R.string.cd_backup_folder_icon),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (backupConfig.treeUriString != null) {
                                    "${stringResource(R.string.label_backup_location)} (Connected)"
                                } else {
                                    "${stringResource(R.string.label_backup_location)} (Default Path)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = backupConfig.displayFolderLabel,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = NumericFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = { folderPickerLauncher.launch(null) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("auto_backup_change_folder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (backupConfig.treeUriString != null) {
                                    stringResource(R.string.btn_change_folder)
                                } else {
                                    stringResource(R.string.btn_select_folder)
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (backupConfig.treeUriString != null) {
                            TextButton(
                                onClick = {
                                    updateBackupConfig(
                                        backupConfig.copy(
                                            treeUriString = null,
                                            displayFolderLabel = AutoBackupConfig.DEFAULT_FOLDER_PATH
                                        )
                                    )
                                    onShowMessage(
                                        "Reset backup location to ${AutoBackupConfig.DEFAULT_FOLDER_PATH}",
                                        false
                                    )
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("auto_backup_reset_folder_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.btn_reset_default_folder))
                            }
                        }
                    }
                }
            }

            // Format Chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.label_backup_format),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AutoBackupFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = backupConfig.format == fmt,
                            onClick = { updateBackupConfig(backupConfig.copy(format = fmt)) },
                            label = { Text(fmt.label) },
                            modifier = Modifier.testTag("auto_backup_format_${fmt.name.lowercase()}")
                        )
                    }
                }
            }

            // Backup Now button
            OutlinedButton(
                onClick = {
                    if (!isBackingUp) {
                        isBackingUp = true
                        scope.launch {
                            val runRes = withContext(Dispatchers.IO) {
                                AutoBackupManager.performBackupNow(context, result, backupConfig)
                            }
                            isBackingUp = false
                            runRes.onSuccess { outcome ->
                                backupConfig = outcome.updatedConfig
                                onShowMessage(outcome.message, false)
                            }.onFailure { err ->
                                onShowMessage(
                                    err.localizedMessage ?: "Auto backup failed.",
                                    true
                                )
                            }
                        }
                    }
                },
                enabled = !isBackingUp,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("auto_backup_now_button")
            ) {
                if (isBackingUp) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Backing up…", fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(
                        imageVector = Icons.Filled.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_backup_now), fontWeight = FontWeight.SemiBold)
                }
            }

            // Last backup status footer
            val lastMillis = backupConfig.lastBackupMillis
            if (lastMillis != null) {
                val formattedTime = remember(lastMillis) {
                    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(lastMillis))
                }
                Text(
                    text = "Last backup: $formattedTime · ${backupConfig.lastBackupStatus ?: backupConfig.lastBackupFileName.orEmpty()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
