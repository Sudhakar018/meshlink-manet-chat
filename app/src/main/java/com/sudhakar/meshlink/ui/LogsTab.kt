package com.sudhakar.meshlink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudhakar.meshlink.R
import com.sudhakar.meshlink.nearby.RoutingEvent
import java.util.Locale

@Composable
internal fun RoutingLogTab(
    events: List<RoutingEvent>,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var autoScrollEnabled by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(events.size, autoScrollEnabled) {
        if (autoScrollEnabled && events.isNotEmpty()) {
            listState.animateScrollToItem(events.lastIndex)
        }
    }

    Card(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MeshUiColors.TerminalSurface)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MeshUiColors.TerminalHeader)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_terminal),
                    contentDescription = null,
                    tint = MeshUiColors.LogCyan,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Log (${events.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MeshUiColors.TerminalText,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )

                FilterChip(
                    selected = autoScrollEnabled,
                    onClick = { autoScrollEnabled = !autoScrollEnabled },
                    label = {
                        Text(
                            text = "Auto-scroll",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.Transparent,
                        labelColor = MeshUiColors.TerminalMuted,
                        selectedContainerColor = MeshUiColors.LogBlue.copy(alpha = 0.22f),
                        selectedLabelColor = MeshUiColors.LogBlue
                    )
                )

                TextButton(
                    onClick = onClearLogs,
                    enabled = events.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Clear Logs",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        color = if (events.isNotEmpty()) {
                            MeshUiColors.LogRed
                        } else {
                            Color(0xFF56606D)
                        }
                    )
                }
            }

            HorizontalDivider(color = Color(0xFF283240))

            if (events.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$ awaiting mesh discovery & packet events…\n\n" +
                            "Start the mesh on nearby phones to monitor CONNECTED, FORWARDED, DROPPED, and DISCONNECTED events live.",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MeshUiColors.TerminalMuted,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(events, key = { it.id }) { event ->
                        RoutingLogLine(event = event)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutingLogLine(event: RoutingEvent) {
    val accentColor = remember(event.tag, event.message) {
        logEventColor(event)
    }
    val formattedTime = remember(event.timestampMillis) {
        event.formattedTime()
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = formattedTime,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontFamily = FontFamily.Monospace,
            color = MeshUiColors.TerminalTime
        )
        Text(
            text = "[${event.tag}]",
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = accentColor
        )
        Text(
            text = event.message,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontFamily = FontFamily.Monospace,
            color = MeshUiColors.TerminalText,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun logEventColor(event: RoutingEvent): Color {
    val tag = event.tag.uppercase(Locale.ROOT)
    when (tag) {
        "CONNECTED", "SENT", "PERMISSIONS" -> return MeshUiColors.LogGreen
        "DISCOVERED", "ADVERTISING", "DISCOVERY" -> return MeshUiColors.LogCyan
        "FORWARDED", "MESH", "ALIAS", "DB" -> return MeshUiColors.LogBlue
        "RECEIVED" -> return MeshUiColors.LogTeal
        "DROPPED", "STOPPED", "WARNING", "CONNECTING" -> return MeshUiColors.LogAmber
        "ERROR", "DISCONNECTED", "REJECTED", "PERMISSION_DENIED", "LOST" -> return MeshUiColors.LogRed
    }

    val text = event.message.uppercase(Locale.ROOT)
    return when {
        "ERROR" in text || "DISCONNECTED" in text -> MeshUiColors.LogRed
        "DROPPED" in text || "STOPPED" in text -> MeshUiColors.LogAmber
        "FORWARDED" in text -> MeshUiColors.LogBlue
        "RECEIVED" in text -> MeshUiColors.LogTeal
        "CONNECTED" in text -> MeshUiColors.LogGreen
        "DISCOVERED" in text -> MeshUiColors.LogCyan
        else -> MeshUiColors.TerminalText
    }
}
