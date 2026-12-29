package com.sudhakar.meshlink.ui

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sudhakar.meshlink.R
import com.sudhakar.meshlink.data.ChatMessageEntity
import com.sudhakar.meshlink.nearby.DiscoveryStatus
import com.sudhakar.meshlink.nearby.RadioStatus
import com.sudhakar.meshlink.nearby.RoutingEvent
import com.sudhakar.meshlink.permissions.MeshPermissions
import com.sudhakar.meshlink.permissions.PermissionItemStatus
import com.sudhakar.meshlink.ui.theme.MeshLinkTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val StatusGreen = Color(0xFF1B873F)
private val StatusGreenContainer = Color(0xFFD9F3E0)
private val WarningAmberContainer = Color(0xFFFFF0C7)
private val WarningAmberContent = Color(0xFF5A3E00)
private val WarningAmberAccent = Color(0xFFB36B00)
private val LogSurface = Color(0xFF14181F)
private val LogText = Color(0xFFDCE3EC)

@Composable
fun MeshPeersRoute(
    viewModel: MeshViewModel = viewModel()
) {
    val context = LocalContext.current
    val aliasInput by viewModel.aliasInput.collectAsStateWithLifecycle()
    val messageInput by viewModel.messageInput.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val connectedPeers by viewModel.connectedPeers.collectAsStateWithLifecycle()
    val discoveryStatus by viewModel.discoveryStatus.collectAsStateWithLifecycle()
    val routingEvents by viewModel.routingEvents.collectAsStateWithLifecycle()
    val radioStatus by viewModel.radioStatus.collectAsStateWithLifecycle()
    val permissionStatuses by viewModel.permissionStatuses.collectAsStateWithLifecycle()
    val hasRequestedOnce by viewModel.hasRequestedPermissionsOnce.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsResult()
    }

    val allPermissionsGranted = permissionStatuses.all { it.isGranted }

    // Automatically prompt once on first launch when permissions are missing.
    LaunchedEffect(Unit) {
        if (!hasRequestedOnce && !MeshPermissions.hasAllPermissions(context)) {
            viewModel.markPermissionsRequested()
            val missing = MeshPermissions.missingPermissions(context)
            if (missing.isNotEmpty()) {
                permissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    // Keep the screen awake while Active so OEM power savers do not drop Nearby sockets.
    val isMeshActive = discoveryStatus == DiscoveryStatus.ACTIVE
    DisposableEffect(context, isMeshActive) {
        val window = context.findActivity()?.window
        if (isMeshActive) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Re-check permissions and radio states when returning from Settings or quick tiles.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
        viewModel.refreshRadios()
    }

    MeshPeersScreen(
        alias = aliasInput,
        messageInput = messageInput,
        messages = messages,
        connectedPeers = connectedPeers,
        discoveryStatus = discoveryStatus,
        routingEvents = routingEvents,
        radioStatus = radioStatus,
        permissionStatuses = permissionStatuses,
        allPermissionsGranted = allPermissionsGranted,
        onAliasChange = viewModel::onAliasChanged,
        onMessageInputChange = viewModel::onMessageInputChanged,
        onSendMessage = viewModel::sendMessage,
        onClearMessages = viewModel::clearMessages,
        onToggleMesh = viewModel::toggleMesh,
        onClearLogs = viewModel::clearEventLog,
        onRequestPermissions = {
            viewModel.markPermissionsRequested()
            val missing = MeshPermissions.missingPermissions(context)
            if (missing.isNotEmpty()) {
                permissionLauncher.launch(missing.toTypedArray())
            } else {
                viewModel.refreshPermissions()
            }
        },
        onOpenAppSettings = { MeshPermissions.openAppSettings(context) },
        onOpenWifiSettings = { openWifiSettings(context) },
        onOpenBluetoothSettings = { openBluetoothSettings(context) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeshPeersScreen(
    alias: String,
    messageInput: String,
    messages: List<ChatMessageEntity>,
    connectedPeers: Map<String, String>,
    discoveryStatus: DiscoveryStatus,
    routingEvents: List<RoutingEvent>,
    radioStatus: RadioStatus,
    permissionStatuses: List<PermissionItemStatus>,
    allPermissionsGranted: Boolean,
    onAliasChange: (String) -> Unit,
    onMessageInputChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onClearMessages: () -> Unit,
    onToggleMesh: () -> Unit,
    onClearLogs: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = discoveryStatus == DiscoveryStatus.ACTIVE

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Column {
                        Text(
                            text = "MeshLink",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Offline MANET • P2P_CLUSTER",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    StatusPill(
                        label = discoveryStatus.label,
                        isActive = isActive,
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AnimatedVisibility(visible = !allPermissionsGranted) {
                PermissionsBannerCard(
                    permissionStatuses = permissionStatuses,
                    onRequestPermissions = onRequestPermissions,
                    onOpenAppSettings = onOpenAppSettings
                )
            }

            RadioStatusBanner(
                radioStatus = radioStatus,
                onOpenWifiSettings = onOpenWifiSettings,
                onOpenBluetoothSettings = onOpenBluetoothSettings
            )

            MeshControlCard(
                alias = alias,
                isActive = isActive,
                canStartMesh = allPermissionsGranted,
                onAliasChange = onAliasChange,
                onToggleMesh = onToggleMesh
            )

            SavedMessagesCard(
                messages = messages,
                messageInput = messageInput,
                onMessageInputChange = onMessageInputChange,
                onSendMessage = onSendMessage,
                onClearMessages = onClearMessages,
                modifier = Modifier.fillMaxWidth()
            )

            ConnectedPeersCard(
                connectedPeers = connectedPeers,
                isActive = isActive,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            )

            LiveEventLogCard(
                events = routingEvents,
                onClearLogs = onClearLogs,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .padding(bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isActive) StatusGreenContainer else MaterialTheme.colorScheme.surfaceVariant
    val fgColor = if (isActive) StatusGreen else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = bgColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(fgColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = fgColor
            )
        }
    }
}

@Composable
private fun PermissionsBannerCard(
    permissionStatuses: List<PermissionItemStatus>,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val deniedCount = permissionStatuses.count { !it.isGranted }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_warning),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "$deniedCount required permission${if (deniedCount == 1) "" else "s"} missing",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                permissionStatuses.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (item.isGranted) "Granted" else "Denied",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (item.isGranted) StatusGreen else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onRequestPermissions,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(text = "Grant Permissions", maxLines = 1)
                }
                OutlinedButton(onClick = onOpenAppSettings) {
                    Text(text = "Settings", maxLines = 1)
                }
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
            color = StatusGreenContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check_circle),
                    contentDescription = null,
                    tint = StatusGreen,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Wi-Fi: ON  •  Bluetooth: ON",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = StatusGreen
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
            .border(1.dp, WarningAmberAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = WarningAmberContainer)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_warning),
                    contentDescription = null,
                    tint = WarningAmberAccent,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = missingLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = WarningAmberContent
                    )
                    Text(
                        text = "Nearby Connections requires you to turn BOTH Wi-Fi and Bluetooth on manually.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmberContent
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
    isActive: Boolean,
    canStartMesh: Boolean,
    onAliasChange: (String) -> Unit,
    onToggleMesh: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = alias,
                onValueChange = onAliasChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Node Alias") },
                placeholder = { Text("e.g. Sudhakar-Pixel") },
                singleLine = true,
                enabled = !isActive,
                supportingText = {
                    Text(
                        text = if (isActive) {
                            "Stop mesh to change your advertised alias"
                        } else {
                            "Broadcast name shown to nearby MeshLink nodes"
                        }
                    )
                }
            )

            Button(
                onClick = onToggleMesh,
                enabled = canStartMesh || isActive,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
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
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isActive) "Stop Mesh" else "Start Mesh",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun SavedMessagesCard(
    messages: List<ChatMessageEntity>,
    messageInput: String,
    onMessageInputChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onClearMessages: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Saved Messages (${messages.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = onClearMessages,
                    enabled = messages.isNotEmpty()
                ) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            HorizontalDivider()

            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No messages yet. Send a test message to verify relaying and Room persistence.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.messageId }) { message ->
                        SavedMessageRow(message = message)
                    }
                }
            }

            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = messageInput,
                    onValueChange = onMessageInputChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Type a mesh message…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSendMessage() })
                )
                Button(
                    onClick = onSendMessage,
                    enabled = messageInput.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(52.dp)
                ) {
                    Text("Send")
                }
            }
        }
    }
}

@Composable
private fun SavedMessageRow(message: ChatMessageEntity) {
    val hops = message.hopPathList()
    val relayLabel = when {
        message.isMine -> "Sent"
        message.hopCount <= 1 -> "Direct"
        else -> {
            val relays = hops.drop(1).joinToString(", ")
            if (relays.isNotEmpty()) "${message.hopCount} hops via $relays" else "${message.hopCount} hops"
        }
    }
    val containerColor = if (message.isMine) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val contentColor = if (message.isMine) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val timeText = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(message.timestamp))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        tonalElevation = if (message.isMine) 0.dp else 1.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (message.isMine) "${message.senderName} (You)" else message.senderName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "$relayLabel • $timeText",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.75f)
                )
            }
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor
            )
        }
    }
}

@Composable
private fun ConnectedPeersCard(
    connectedPeers: Map<String, String>,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val peerEntries = connectedPeers.entries.toList()

    Card(
        modifier = modifier.heightIn(min = 120.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Connected Peers",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = peerEntries.size.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
            }
            HorizontalDivider()

            if (peerEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isActive) {
                            "Scanning & advertising for nearby MeshLink nodes…"
                        } else {
                            "Mesh is idle. Tap Start Mesh to discover nearby peers."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(peerEntries, key = { it.key }) { (endpointId, peerName) ->
                        PeerRow(endpointId = endpointId, peerName = peerName)
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerRow(
    endpointId: String,
    peerName: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = peerName.firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peerName,
                    style = MaterialTheme.typography.bodyMedium,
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
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(StatusGreen)
            )
        }
    }
}

@Composable
private fun LiveEventLogCard(
    events: List<RoutingEvent>,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(events.size) {
        if (events.isNotEmpty()) {
            listState.animateScrollToItem(events.lastIndex)
        }
    }

    Card(
        modifier = modifier.heightIn(min = 140.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = LogSurface)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Event Log (${events.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = LogText
                )
                TextButton(
                    onClick = onClearLogs,
                    enabled = events.isNotEmpty()
                ) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (events.isNotEmpty()) Color(0xFF90CAF9) else Color(0xFF5D6673)
                    )
                }
            }

            if (events.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No events yet. Discovery and connection logs will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF8C96A6)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(events, key = { it.id }) { event ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = event.formattedTime(),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF7B8696)
                            )
                            Text(
                                text = "[${event.tag}]",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = tagColor(event.tag)
                            )
                            Text(
                                text = event.message,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = LogText,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tagColor(tag: String): Color = when (tag) {
    "CONNECTED", "PERMISSIONS", "SENT" -> Color(0xFF69DB7C)
    "DISCOVERED", "ADVERTISING", "DISCOVERY", "MESH", "FORWARDED", "DB" -> Color(0xFF74C0FC)
    "CONNECTING" -> Color(0xFFFFD43B)
    "DISCONNECTED", "LOST", "STOPPED", "WARNING", "DROPPED" -> Color(0xFFFFA94D)
    "ERROR", "REJECTED", "PERMISSION_DENIED" -> Color(0xFFFF8787)
    else -> Color(0xFFDCE3EC)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun openWifiSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        Intent(Settings.Panel.ACTION_WIFI)
    } else {
        Intent(Settings.ACTION_WIFI_SETTINGS)
    }.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
        .onFailure {
            context.startActivity(
                Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
}

private fun openBluetoothSettings(context: Context) {
    val canRequestEnable = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED

    val intent = if (canRequestEnable) {
        Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
    } else {
        Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    }.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    runCatching { context.startActivity(intent) }
        .onFailure {
            context.startActivity(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
}

@Preview(showBackground = true, name = "Mesh Active with Peers")
@Composable
private fun MeshPeersScreenActivePreview() {
    MeshLinkTheme {
        MeshPeersScreen(
            alias = "Node-Alpha",
            messageInput = "",
            messages = listOf(
                ChatMessageEntity(
                    messageId = "u1",
                    senderName = "Node-Bravo",
                    text = "Testing 2-hop offline relay!",
                    timestamp = 1735260005000L,
                    hopPathCsv = "Node-Bravo,Node-Relay",
                    hopCount = 2,
                    isMine = false
                ),
                ChatMessageEntity(
                    messageId = "u2",
                    senderName = "Node-Alpha",
                    text = "Copy that!",
                    timestamp = 1735260010000L,
                    hopPathCsv = "Node-Alpha",
                    hopCount = 1,
                    isMine = true
                )
            ),
            connectedPeers = mapOf(
                "EP01" to "Node-Bravo",
                "EP02" to "Node-Charlie"
            ),
            discoveryStatus = DiscoveryStatus.ACTIVE,
            routingEvents = listOf(
                RoutingEvent(1L, 1735260000000L, "MESH", "Starting mesh as \"Node-Alpha\""),
                RoutingEvent(2L, 1735260002000L, "DISCOVERED", "Found Node-Bravo (EP01)"),
                RoutingEvent(3L, 1735260004000L, "CONNECTED", "Node-Bravo (EP01)")
            ),
            radioStatus = RadioStatus(isWifiEnabled = true, isBluetoothEnabled = true),
            permissionStatuses = emptyList(),
            allPermissionsGranted = true,
            onAliasChange = {},
            onMessageInputChange = {},
            onSendMessage = {},
            onClearMessages = {},
            onToggleMesh = {},
            onClearLogs = {},
            onRequestPermissions = {},
            onOpenAppSettings = {},
            onOpenWifiSettings = {},
            onOpenBluetoothSettings = {}
        )
    }
}

@Preview(showBackground = true, name = "Missing Permissions & Radios Off")
@Composable
private fun MeshPeersScreenWarningPreview() {
    MeshLinkTheme {
        MeshPeersScreen(
            alias = "Pixel 8",
            messageInput = "",
            messages = emptyList(),
            connectedPeers = emptyMap(),
            discoveryStatus = DiscoveryStatus.IDLE,
            routingEvents = emptyList(),
            radioStatus = RadioStatus(isWifiEnabled = false, isBluetoothEnabled = false),
            permissionStatuses = listOf(
                PermissionItemStatus("p1", "Bluetooth Scan", "", true),
                PermissionItemStatus("p2", "Nearby Wi-Fi Devices", "", false)
            ),
            allPermissionsGranted = false,
            onAliasChange = {},
            onMessageInputChange = {},
            onSendMessage = {},
            onClearMessages = {},
            onToggleMesh = {},
            onClearLogs = {},
            onRequestPermissions = {},
            onOpenAppSettings = {},
            onOpenWifiSettings = {},
            onOpenBluetoothSettings = {}
        )
    }
}
