package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import java.io.File

@Composable
fun TechCodeChip(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    containerColor: Color,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        contentColor = color,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, color.copy(alpha = 0.28f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .heightIn(min = 48.dp)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun GoogleSyncBanner(
    isConnected: Boolean,
    isSyncing: Boolean,
    hasPendingSync: Boolean,
    lastSyncedAt: String,
    onConnectOrSync: () -> Unit,
    onOpenSyncSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        isConnected && !hasPendingSync -> MaterialTheme.colorScheme.tertiaryContainer
        isConnected && hasPendingSync -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fgColor = when {
        isConnected && !hasPendingSync -> MaterialTheme.colorScheme.onTertiaryContainer
        isConnected && hasPendingSync -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = bgColor,
        contentColor = fgColor,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable { onOpenSyncSheet() }
            .testTag("google_sync_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = fgColor
                    )
                } else {
                    Icon(
                        imageVector = if (isConnected) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                        contentDescription = "Google sync status",
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = when {
                            isSyncing -> "Syncing with Google Sheets & Drive..."
                            isConnected && hasPendingSync -> "Live Connected • Pending Sheet Push"
                            isConnected -> "Google Sheets & Drive Connected"
                            else -> "Offline Cache • Sign In Online to Sync"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (lastSyncedAt.isNotBlank()) "Last sync: $lastSyncedAt" else "Tap to manage Google Sheets & Drive sync",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            FilledTonalButton(
                onClick = onConnectOrSync,
                enabled = !isSyncing,
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("quick_sync_button"),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Sync", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun PhotoPreviewThumbnail(
    localPath: String,
    driveUrl: String,
    caption: String,
    onOpenFull: () -> Unit,
    modifier: Modifier = Modifier
) {
    val file = remember(localPath) { if (localPath.isNotBlank()) File(localPath) else null }
    val model: Any? = when {
        file != null && file.exists() -> file
        driveUrl.isNotBlank() -> driveUrl
        else -> null
    }
    if (model == null) return

    Card(
        modifier = modifier
            .clickable { onOpenFull() }
            .height(92.dp)
            .width(124.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = model,
                contentDescription = caption,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = caption,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun FullPhotoDialog(
    localPath: String,
    driveUrl: String,
    title: String,
    context: Context,
    onDismiss: () -> Unit
) {
    val file = remember(localPath) { if (localPath.isNotBlank()) File(localPath) else null }
    val model: Any? = if (file != null && file.exists()) file else driveUrl.takeIf { it.isNotBlank() }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close preview")
                    }
                }
                if (model != null) {
                    AsyncImage(
                        model = model,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 380.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                    )
                }
                if (driveUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            openExternalUrl(context, driveUrl)
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Open in Google Drive")
                    }
                }
            }
        }
    }
}

@Composable
fun GoogleWorkspaceSyncDialog(
    spreadsheetId: String,
    driveFolderId: String,
    isConnected: Boolean,
    isAppsScriptConnected: Boolean = false,
    isSyncing: Boolean,
    googleEmail: String,
    lastSyncedAt: String,
    context: Context,
    onAuthorizeGoogle: () -> Unit,
    onPullSheets: () -> Unit,
    onPushSheets: () -> Unit,
    onDisconnect: () -> Unit,
    onManualTokenSubmit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showTokenInput by remember { mutableStateOf(false) }
    var manualToken by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Google Sheets & Drive Sync")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val statusText = when {
                            isAppsScriptConnected -> "Connected (Live Sheet & Drive API)"
                            isConnected -> "Connected via Google OAuth ($googleEmail)"
                            else -> "Offline / Sign In Online to Connect"
                        }
                        Text("Status: $statusText", style = MaterialTheme.typography.titleSmall)
                        Text("Sheet ID: $spreadsheetId", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Drive Folder: $driveFolderId", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (lastSyncedAt.isNotBlank()) {
                            Text("Last Synced: $lastSyncedAt", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                if (isConnected) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onPullSheets,
                            enabled = !isSyncing,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text("Pull Sheet")
                        }
                        Button(
                            onClick = onPushSheets,
                            enabled = !isSyncing,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text("Push & Sync")
                        }
                    }
                }

                if (!isAppsScriptConnected) {
                    FilledTonalButton(
                        onClick = onAuthorizeGoogle,
                        enabled = !isSyncing,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dialog_authorize_google_btn")
                    ) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isConnected) "Re-authorize Google OAuth" else "Optional: Direct Google OAuth")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { openExternalUrl(context, "https://docs.google.com/spreadsheets/d/$spreadsheetId/edit") },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Open Sheet")
                    }
                    OutlinedButton(
                        onClick = { openExternalUrl(context, "https://drive.google.com/drive/folders/$driveFolderId") },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Open Drive")
                    }
                }

                TextButton(
                    onClick = { showTokenInput = !showTokenInput },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (showTokenInput) "Hide Manual OAuth Token" else "Emulator Fallback: Paste OAuth Token")
                }

                if (showTokenInput) {
                    OutlinedTextField(
                        value = manualToken,
                        onValueChange = { manualToken = it },
                        label = { Text("Google OAuth 2.0 Access Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (manualToken.isNotBlank()) {
                                onManualTokenSubmit(manualToken.trim())
                                manualToken = ""
                                showTokenInput = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Connect with Token")
                    }
                }

                if (isConnected && !isAppsScriptConnected) {
                    TextButton(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Disconnect Google OAuth Session")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

fun openExternalUrl(context: Context, url: String) {
    val clean = url.trim()
    if (!clean.startsWith("https://") && !clean.startsWith("http://")) return
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean))
        context.startActivity(intent)
    }
}
