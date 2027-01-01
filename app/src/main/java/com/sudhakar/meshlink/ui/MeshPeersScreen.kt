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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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

@Composable
fun MeshPeersRoute(
    viewModel: MeshViewModel = viewModel()
) {
    val context = LocalContext.current
    val aliasInput by viewModel.aliasInput.collectAsStateWithLifecycle()
    val savedAlias by viewModel.savedAlias.collectAsStateWithLifecycle()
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
        savedAlias = savedAlias,
        messageInput = messageInput,
        messages = messages,
        connectedPeers = connectedPeers,
        discoveryStatus = discoveryStatus,
        routingEvents = routingEvents,
        radioStatus = radioStatus,
        permissionStatuses = permissionStatuses,
        allPermissionsGranted = allPermissionsGranted,
        onAliasChange = viewModel::onAliasChanged,
        onSaveAlias = viewModel::saveAlias,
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
    savedAlias: String,
    messageInput: String,
    messages: List<ChatMessageEntity>,
    connectedPeers: Map<String, String>,
    discoveryStatus: DiscoveryStatus,
    routingEvents: List<RoutingEvent>,
    radioStatus: RadioStatus,
    permissionStatuses: List<PermissionItemStatus>,
    allPermissionsGranted: Boolean,
    onAliasChange: (String) -> Unit,
    onSaveAlias: () -> Unit,
    onMessageInputChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onClearMessages: () -> Unit,
    onToggleMesh: () -> Unit,
    onClearLogs: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    modifier: Modifier = Modifier,
    initialTab: MeshTab = MeshTab.CHAT
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    var showClearChatDialog by rememberSaveable { mutableStateOf(false) }
    val isActive = discoveryStatus == DiscoveryStatus.ACTIVE
    val peerCount = connectedPeers.size

    if (showClearChatDialog) {
        ClearChatConfirmationDialog(
            messageCount = messages.size,
            onConfirm = {
                showClearChatDialog = false
                onClearMessages()
            },
            onDismiss = { showClearChatDialog = false }
        )
    }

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
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = selectedTab.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    StatusPill(
                        isActive = isActive,
                        peerCount = peerCount,
                        modifier = Modifier.padding(
                            end = if (selectedTab == MeshTab.CHAT) 2.dp else 12.dp
                        )
                    )
                    if (selectedTab == MeshTab.CHAT) {
                        IconButton(
                            onClick = { showClearChatDialog = true },
                            enabled = messages.isNotEmpty()
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_delete),
                                contentDescription = "Clear chat"
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                MeshTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = tab },
                        icon = {
                            if (tab == MeshTab.PEERS && !allPermissionsGranted) {
                                BadgedBox(
                                    badge = {
                                        Badge(containerColor = MaterialTheme.colorScheme.error) {
                                            Text("!")
                                        }
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(id = tab.iconRes),
                                        contentDescription = tab.title,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            } else if (tab == MeshTab.PEERS && peerCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = MeshUiColors.StatusGreen,
                                            contentColor = Color.White
                                        ) {
                                            Text(peerCount.toString())
                                        }
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(id = tab.iconRes),
                                        contentDescription = tab.title,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    painter = painterResource(id = tab.iconRes),
                                    contentDescription = tab.title,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        label = { Text(tab.label, maxLines = 1) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            when (selectedTab) {
                MeshTab.CHAT -> MeshChatTab(
                    messages = messages,
                    messageInput = messageInput,
                    isMeshActive = isActive,
                    connectedPeerCount = peerCount,
                    allPermissionsGranted = allPermissionsGranted,
                    onMessageInputChange = onMessageInputChange,
                    onSendMessage = onSendMessage,
                    onOpenPeersTab = { selectedTab = MeshTab.PEERS },
                    onRequestPermissions = onRequestPermissions
                )

                MeshTab.PEERS -> NearbyPeersTab(
                    alias = alias,
                    savedAlias = savedAlias,
                    connectedPeers = connectedPeers,
                    isActive = isActive,
                    radioStatus = radioStatus,
                    permissionStatuses = permissionStatuses,
                    allPermissionsGranted = allPermissionsGranted,
                    onAliasChange = onAliasChange,
                    onSaveAlias = onSaveAlias,
                    onToggleMesh = onToggleMesh,
                    onRequestPermissions = onRequestPermissions,
                    onOpenAppSettings = onOpenAppSettings,
                    onOpenWifiSettings = onOpenWifiSettings,
                    onOpenBluetoothSettings = onOpenBluetoothSettings
                )

                MeshTab.LOGS -> RoutingLogTab(
                    events = routingEvents,
                    onClearLogs = onClearLogs
                )
            }
        }
    }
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

private val PreviewMessages = listOf(
    ChatMessageEntity(
        messageId = "u1",
        senderName = "PhoneA",
        text = "Direct 1-hop broadcast test!",
        timestamp = 1735260000000L,
        hopPathCsv = "PhoneA",
        hopCount = 1,
        isMine = false
    ),
    ChatMessageEntity(
        messageId = "u2",
        senderName = "PhoneA",
        text = "Relayed across PhoneB!",
        timestamp = 1735260060000L,
        hopPathCsv = "PhoneA,PhoneB",
        hopCount = 2,
        isMine = false
    ),
    ChatMessageEntity(
        messageId = "u3",
        senderName = "PhoneC",
        text = "Copy that, received loud and clear.",
        timestamp = 1735260120000L,
        hopPathCsv = "PhoneC",
        hopCount = 1,
        isMine = true
    )
)

private val PreviewEvents = listOf(
    RoutingEvent(1L, 1735260000000L, "DISCOVERED", "Found PhoneB (EP01)"),
    RoutingEvent(2L, 1735260002000L, "CONNECTED", "PhoneB (EP01)"),
    RoutingEvent(3L, 1735260005000L, "RECEIVED", "Packet id=u1 ttl=3 from EP01"),
    RoutingEvent(4L, 1735260005100L, "FORWARDED", "FORWARDED id=u1 ttl=2 to 1 peers"),
    RoutingEvent(5L, 1735260006000L, "DROPPED", "DROPPED (Duplicate) id=u1"),
    RoutingEvent(6L, 1735260010000L, "STOPPED", "STOPPED (TTL Expired) id=u2"),
    RoutingEvent(7L, 1735260015000L, "DISCONNECTED", "PhoneB (EP01)"),
    RoutingEvent(8L, 1735260016000L, "ERROR", "Endpoint I/O error (8012)")
)

@Preview(showBackground = true, name = "Tab 1 — Mesh Chat")
@Composable
private fun MeshChatTabPreview() {
    MeshLinkTheme {
        MeshPeersScreen(
            alias = "PhoneC",
            savedAlias = "PhoneC",
            messageInput = "",
            messages = PreviewMessages,
            connectedPeers = mapOf("EP01" to "PhoneB", "EP02" to "PhoneD"),
            discoveryStatus = DiscoveryStatus.ACTIVE,
            routingEvents = PreviewEvents,
            radioStatus = RadioStatus(isWifiEnabled = true, isBluetoothEnabled = true),
            permissionStatuses = emptyList(),
            allPermissionsGranted = true,
            onAliasChange = {},
            onSaveAlias = {},
            onMessageInputChange = {},
            onSendMessage = {},
            onClearMessages = {},
            onToggleMesh = {},
            onClearLogs = {},
            onRequestPermissions = {},
            onOpenAppSettings = {},
            onOpenWifiSettings = {},
            onOpenBluetoothSettings = {},
            initialTab = MeshTab.CHAT
        )
    }
}

@Preview(showBackground = true, name = "Tab 2 — Nearby Peers (Warning)")
@Composable
private fun MeshPeersTabPreview() {
    MeshLinkTheme {
        MeshPeersScreen(
            alias = "PhoneB",
            savedAlias = "PhoneB",
            messageInput = "",
            messages = PreviewMessages,
            connectedPeers = mapOf("EP01" to "PhoneA"),
            discoveryStatus = DiscoveryStatus.IDLE,
            routingEvents = PreviewEvents,
            radioStatus = RadioStatus(isWifiEnabled = true, isBluetoothEnabled = false),
            permissionStatuses = listOf(
                PermissionItemStatus("p1", "Bluetooth Scan", "", true),
                PermissionItemStatus("p2", "Nearby Wi-Fi Devices", "", false)
            ),
            allPermissionsGranted = false,
            onAliasChange = {},
            onSaveAlias = {},
            onMessageInputChange = {},
            onSendMessage = {},
            onClearMessages = {},
            onToggleMesh = {},
            onClearLogs = {},
            onRequestPermissions = {},
            onOpenAppSettings = {},
            onOpenWifiSettings = {},
            onOpenBluetoothSettings = {},
            initialTab = MeshTab.PEERS
        )
    }
}

@Preview(showBackground = true, name = "Tab 3 — Routing Log")
@Composable
private fun MeshLogsTabPreview() {
    MeshLinkTheme {
        MeshPeersScreen(
            alias = "PhoneB",
            savedAlias = "PhoneB",
            messageInput = "",
            messages = PreviewMessages,
            connectedPeers = mapOf("EP01" to "PhoneA"),
            discoveryStatus = DiscoveryStatus.ACTIVE,
            routingEvents = PreviewEvents,
            radioStatus = RadioStatus(isWifiEnabled = true, isBluetoothEnabled = true),
            permissionStatuses = emptyList(),
            allPermissionsGranted = true,
            onAliasChange = {},
            onSaveAlias = {},
            onMessageInputChange = {},
            onSendMessage = {},
            onClearMessages = {},
            onToggleMesh = {},
            onClearLogs = {},
            onRequestPermissions = {},
            onOpenAppSettings = {},
            onOpenWifiSettings = {},
            onOpenBluetoothSettings = {},
            initialTab = MeshTab.LOGS
        )
    }
}
