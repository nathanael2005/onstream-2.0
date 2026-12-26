package com.nate.tv.presentation.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.nate.core.data.player.ProviderHealthTracker
import com.nate.core.domain.model.StreamLink
import com.nate.tv.ui.components.TvDialogSheet
import com.nate.tv.ui.components.TvOptionRow

@Composable
fun ServerSelectorDialog(
    embedServers: List<EmbedServerOption>,
    extractedStreams: List<StreamLink>,
    activeServerId: String?,
    onSelectServer: (EmbedServerOption) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            firstFocus.requestFocus()
        } catch (_: Exception) {}
    }

    // Merge extra direct/public-domain streams (e.g. Archive.org) that aren't in embedServers
    val extraDirectOptions = remember(embedServers, extractedStreams) {
        val knownIds = embedServers.map { it.serverId }.toSet()
        extractedStreams.filter { it.serverId !in knownIds }.map { s ->
            EmbedServerOption(serverId = s.serverId, serverName = s.serverName, embedUrl = s.url)
        }
    }
    val allOptions = remember(extraDirectOptions, embedServers) { extraDirectOptions + embedServers }

    TvDialogSheet(
        title = "Select Server",
        subtitle = "${allOptions.size} Sources",
        width = 480.dp,
        onDismiss = onDismiss
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
        ) {
            itemsIndexed(allOptions, key = { _, s -> s.serverId }) { index, server ->
                val extracted = extractedStreams.firstOrNull { it.serverId == server.serverId }
                val health = ProviderHealthTracker.getStats(server.serverId)
                val isCurrent = server.serverId == activeServerId
                val cooledDown = health != null && health.cooldownUntilMs > System.currentTimeMillis()
                val description = when {
                    extracted != null -> "${extracted.format} • Ready to play"
                    cooledDown -> "Temporarily unavailable (${health?.lastFailureReason ?: "slow"})"
                    health != null && health.successEwma >= 0.6 -> "Fast • ~${health.latencyEwmaMs.toInt()}ms"
                    else -> "Select to switch source"
                }
                val badge = when {
                    isCurrent -> "ACTIVE"
                    extracted != null -> "READY"
                    cooledDown -> "COOLDOWN"
                    else -> "SELECT"
                }

                TvOptionRow(
                    title = server.serverName,
                    description = description,
                    badge = badge,
                    isSelected = isCurrent,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    onClick = {
                        onSelectServer(server)
                        onDismiss()
                    }
                )
            }
        }
    }
}
