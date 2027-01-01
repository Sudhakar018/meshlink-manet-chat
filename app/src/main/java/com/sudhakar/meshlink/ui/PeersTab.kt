package com.sudhakar.meshlink.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sudhakar.meshlink.R
import com.sudhakar.meshlink.nearby.RadioStatus
import com.sudhakar.meshlink.permissions.PermissionItemStatus

@Composable
internal fun NearbyPeersTab(
    alias: String,
    savedAlias: String,
    connectedPeers: Map<String, String>,
    isActive: Boolean,
    radioStatus: RadioStatus,
    permissionStatuses: List<PermissionItemStatus>,
    allPermissionsGranted: Boolean,
    onAliasChange: (String) -> Unit,
    onSaveAlias: () -> Unit,
    onToggleMesh: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val peerEntries = connectedPeers.entries.toList()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "permissions_banner") {
            AnimatedVisibility(visible = !allPermissionsGranted) {
                PermissionsBannerCard(
                    permissionStatuses = permissionStatuses,
                    onRequestPermissions = onRequestPermissions,
                    onOpenAppSettings = onOpenAppSettings
                )
            }
        }

        item(key = "radio_banner") {
            RadioStatusBanner(
                radioStatus = radioStatus,
                onOpenWifiSettings = onOpenWifiSettings,
                onOpenBluetoothSettings = onOpenBluetoothSettings
            )
        }

        item(key = "mesh_control") {
            MeshControlCard(
                alias = alias,
                savedAlias = savedAlias,
                isActive = isActive,
                canStartMesh = allPermissionsGranted,
                onAliasChange = onAliasChange,
                onSaveAlias = onSaveAlias,
                onToggleMesh = onToggleMesh
            )
        }

        item(key = "peers_header") {
            ConnectedPeersHeader(count = peerEntries.size)
        }

        if (peerEntries.isEmpty()) {
            item(key = "peers_empty") {
                ConnectedPeersEmptyCard(isActive = isActive)
            }
        } else {
            items(peerEntries, key = { it.key }) { (endpointId, peerName) ->
                PeerRow(endpointId = endpointId, peerName = peerName)
            }
        }
    }
}

@Composable
private fun RadioStatusBanner(
    radioStatus: RadioStatus,
    onOpenWifiSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit
) {
    if (radioStatus.areBothRadiosEnabled) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MeshUiColors.StatusGreenContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check_circle),
                    contentDescription = null,
                    tint = MeshUiColors.StatusGreen,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Wi-Fi: ON  •  Bluetooth: ON",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MeshUiColors.StatusGreen
                )
            }
        }
        return
    }

    val missingLabel = when {
        !radioStatus.isWifiEnabled && !radioStatus.isBluetoothEnabled ->
            if (radioStatus.isBluetoothSupported) "Wi-Fi and Bluetooth are OFF"
            else "Wi-Fi is OFF and Bluetooth is unavailable"
        !radioStatus.isWifiEnabled -> "Wi-Fi is OFF"
        else -> if (radioStatus.isBluetoothSupported) "Bluetooth is OFF"
            else "Bluetooth is unavailable on this device"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MeshUiColors.WarningAmberAccent.copy(alpha = 0.55f),
                shape = RoundedCornerShape(16.dp)
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MeshUiColors.WarningAmberContainer)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_warning),
                    contentDescription = null,
                    tint = MeshUiColors.WarningAmberAccent,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = missingLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MeshUiColors.WarningAmberContent
                    )
                    Text(
                        text = "Turn on both Wi-Fi and Bluetooth manually so Nearby Connections can discover and relay across phones.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MeshUiColors.WarningAmberContent
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!radioStatus.isWifiEnabled) {
                    FilledTonalButton(
                        onClick = onOpenWifiSettings,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(text = "Turn on Wi-Fi", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (!radioStatus.isBluetoothEnabled && radioStatus.isBluetoothSupported) {
                    FilledTonalButton(
                        onClick = onOpenBluetoothSettings,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Turn on Bluetooth",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MeshControlCard(
    alias: String,
    savedAlias: String,
    isActive: Boolean,
    canStartMesh: Boolean,
    onAliasChange: (String) -> Unit,
    onSaveAlias: () -> Unit,
    onToggleMesh: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val trimmedAlias = alias.trim()
    val hasChanges = trimmedAlias != savedAlias

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Local Node Identity",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                OutlinedTextField(
                    value = alias,
                    onValueChange = onAliasChange,
                    modifier = Modifier.weight(1f),
                    label = { Text("Local Alias") },
                    placeholder = { Text("e.g. PhoneA") },
                    singleLine = true,
                    enabled = !isActive,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            onSaveAlias()
                            focusManager.clearFocus()
                        }
                    ),
                    supportingText = {
                        Text(
                            text = if (isActive) {
                                "Stop mesh to change your advertised alias"
                            } else {
                                "Saved locally as \"$savedAlias\""
                            }
                        )
                    }
                )

                FilledTonalButton(
                    onClick = {
                        onSaveAlias()
                        focusManager.clearFocus()
                    },
                    enabled = !isActive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .height(56.dp)
                ) {
                    Text(
                        text = if (hasChanges) "Save" else "Saved",
                        maxLines = 1
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Button(
                onClick = onToggleMesh,
                enabled = canStartMesh || isActive,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(14.dp),
                colors = if (isActive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_radar),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (isActive) "Stop Mesh" else "Start Mesh",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ConnectedPeersHeader(count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Connected Peers",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Surface(
            shape = RoundedCornerShape(50),
            color = if (count > 0) {
                MeshUiColors.StatusGreenContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (count > 0) {
                    MeshUiColors.StatusGreen
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun ConnectedPeersEmptyCard(isActive: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_peers),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Text(
                text = "No peers connected yet — tap Start Mesh on nearby phones",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            if (isActive) {
                Text(
                    text = "Scanning & advertising via P2P_CLUSTER…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MeshUiColors.StatusGreen,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun PeerRow(
    endpointId: String,
    peerName: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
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
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = peerName.firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peerName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Endpoint ID: $endpointId",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = MeshUiColors.StatusGreenContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MeshUiColors.StatusGreen)
                    )
                    Text(
                        text = "Connected",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MeshUiColors.StatusGreen
                    )
                }
            }
        }
    }
}
