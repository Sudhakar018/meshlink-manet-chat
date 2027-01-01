package com.sudhakar.meshlink.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudhakar.meshlink.R
import com.sudhakar.meshlink.permissions.PermissionItemStatus

/**
 * Top-level destinations for the 3-tab MeshLink navigation bar.
 */
enum class MeshTab(
    val label: String,
    val title: String,
    @DrawableRes val iconRes: Int
) {
    CHAT(label = "Chat", title = "Mesh Chat", iconRes = R.drawable.ic_chat),
    PEERS(label = "Peers", title = "Nearby Peers", iconRes = R.drawable.ic_peers),
    LOGS(label = "Logs", title = "Routing Log", iconRes = R.drawable.ic_terminal)
}

internal object MeshUiColors {
    val StatusGreen = Color(0xFF1B873F)
    val StatusGreenContainer = Color(0xFFD9F3E0)
    val RelayBadgeContainer = Color(0xFFCCE8F4)
    val RelayBadgeContent = Color(0xFF0B4F6C)
    val WarningAmberContainer = Color(0xFFFFF0C7)
    val WarningAmberContent = Color(0xFF5A3E00)
    val WarningAmberAccent = Color(0xFFB36B00)
    val TerminalSurface = Color(0xFF11161D)
    val TerminalHeader = Color(0xFF1A222C)
    val TerminalText = Color(0xFFDCE3EC)
    val TerminalMuted = Color(0xFF8C96A6)
    val TerminalTime = Color(0xFF7B8696)
    val LogGreen = Color(0xFF69DB7C)
    val LogCyan = Color(0xFF4DD0E1)
    val LogBlue = Color(0xFF64B5F6)
    val LogTeal = Color(0xFF4DB6AC)
    val LogAmber = Color(0xFFFFD54F)
    val LogRed = Color(0xFFFF6B6B)
}

@Composable
internal fun StatusPill(
    isActive: Boolean,
    peerCount: Int,
    modifier: Modifier = Modifier
) {
    val label = if (isActive) {
        "Mesh Active ($peerCount ${if (peerCount == 1) "peer" else "peers"})"
    } else {
        "Offline / Idle"
    }
    val bgColor = if (isActive) {
        MeshUiColors.StatusGreenContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val fgColor = if (isActive) {
        MeshUiColors.StatusGreen
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = bgColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(fgColor)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = fgColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun PermissionsBannerCard(
    permissionStatuses: List<PermissionItemStatus>,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val deniedCount = permissionStatuses.count { !it.isGranted }

    Card(
        modifier = modifier.fillMaxWidth(),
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
                            text = if (item.isGranted) "Granted" else "Missing",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (item.isGranted) {
                                MeshUiColors.StatusGreen
                            } else {
                                MaterialTheme.colorScheme.error
                            }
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
