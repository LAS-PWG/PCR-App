package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DailyDataUsageState

@Composable
fun DailyDataUsageCard(
    usage: DailyDataUsageState,
    networkTransportLabel: String,
    isDeviceOnline: Boolean,
    onUpdateLimitMb: (Int) -> Unit,
    onResetToday: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expandedSettings by remember { mutableStateOf(false) }

    val statusColor = when {
        usage.isOverLimit -> MaterialTheme.colorScheme.error
        usage.isNearLimit -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.tertiary
    }
    val statusContainer = when {
        usage.isOverLimit -> MaterialTheme.colorScheme.errorContainer
        usage.isNearLimit -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }

    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("daily_data_usage_card"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DataUsage,
                        contentDescription = "Daily data usage",
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Daily App Data Monitor",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${usage.dateKey} • ${if (isDeviceOnline) networkTransportLabel else "Offline"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    label = when {
                        usage.isOverLimit -> "Cap Reached"
                        usage.isNearLimit -> "Near Cap"
                        else -> "${usage.remainingFormatted} left"
                    },
                    color = statusColor,
                    containerColor = statusContainer
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "${usage.totalFormatted} / ${usage.dailyLimitMb} MB",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "↑ ${usage.uploadedFormatted}  •  ↓ ${usage.downloadedFormatted}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LinearProgressIndicator(
                progress = { usage.usageFraction },
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${usage.photoUploadsToday} photo upload(s) • ${usage.syncCallsToday} sheet sync(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { expandedSettings = !expandedSettings },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("data_limit_settings_btn")
                ) {
                    Text(if (expandedSettings) "Hide Cap" else "Set Cap")
                }
            }

            if (expandedSettings) {
                HorizontalDivider()
                Text(
                    text = "Daily Data Allocation Cap",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(15, 30, 50, 100, 200).forEach { capMb ->
                        FilterChip(
                            selected = usage.dailyLimitMb == capMb,
                            onClick = { onUpdateLimitMb(capMb) },
                            label = { Text("${capMb}M") },
                            modifier = Modifier.testTag("data_cap_${capMb}")
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onResetToday,
                        modifier = Modifier.testTag("reset_daily_data_btn")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset Today's Counter")
                    }
                }
            }
        }
    }
}

@Composable
fun OfflineFilingControlCard(
    offlineFilingMode: Boolean,
    isDeviceOnline: Boolean,
    networkTransportLabel: String,
    isGoogleConnected: Boolean,
    isSyncing: Boolean,
    hasPendingSync: Boolean,
    pendingPhotoUploadsCount: Int,
    dailyUsageLabel: String,
    onToggleOfflineFiling: (Boolean) -> Unit,
    onManualPushSync: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasQueue = hasPendingSync || pendingPhotoUploadsCount > 0
    val cardColor = when {
        offlineFilingMode || !isDeviceOnline -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        hasQueue -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.surface
    }

    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("offline_filing_control_card"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (offlineFilingMode || !isDeviceOnline) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
        ),
        colors = CardDefaults.outlinedCardColors(containerColor = cardColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when {
                            !isDeviceOnline -> Icons.Filled.WifiOff
                            offlineFilingMode -> Icons.Filled.CloudOff
                            else -> Icons.Filled.CloudDone
                        },
                        contentDescription = "Filing mode status",
                        tint = if (offlineFilingMode || !isDeviceOnline) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        }
                    )
                    Column {
                        Text(
                            text = if (offlineFilingMode) "Offline Filing Mode (Manual Sync)" else "Online Filing Mode (Default)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = buildString {
                                append(if (isDeviceOnline) networkTransportLabel else "No Signal")
                                append(" • Today: ")
                                append(dailyUsageLabel)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = offlineFilingMode,
                    onCheckedChange = onToggleOfflineFiling,
                    modifier = Modifier.testTag("offline_filing_switch")
                )
            }

            Text(
                text = if (offlineFilingMode) {
                    "New updates & watermarked photos save directly on your phone using zero mobile data. Tap Push Sync when you have good signal or Wi-Fi."
                } else if (!isDeviceOnline) {
                    "Internet dropped — you can keep filing inspections and photos safely on-device. They will sync automatically once connection returns."
                } else {
                    "Default Online Mode: submissions upload immediately. Turn ON Offline Filing if signal is weak or to conserve mobile data."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (hasQueue) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pending Offline Queue",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = buildString {
                                    if (pendingPhotoUploadsCount > 0) {
                                        append("$pendingPhotoUploadsCount watermarked photo(s) queued")
                                        if (hasPendingSync) append(" • ")
                                    }
                                    if (hasPendingSync) append("Sheet updates ready to push")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = onManualPushSync,
                            enabled = !isSyncing && isDeviceOnline,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("manual_push_sync_btn")
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Syncing...")
                            } else {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isGoogleConnected) "Push Sync" else "Connect & Sync")
                            }
                        }
                    }
                }
            }
        }
    }
}
