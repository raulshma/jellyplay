package com.raulshma.jellyplay.feature.admin.ops

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.navigation.Route
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_ops_whatsnew_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_ops_usage_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_ops_usage_send
import com.raulshma.jellyplay.core.model.AdminWhatsNewEntry

/**
 * Route-kind → destination mapping for What's New jumps: known kinds open
 * their leaf; everything else lands on the settings root.
 */
internal fun whatsNewDestination(routeKind: String): Route = when (routeKind) {
    "media_tag_settings" -> Route.MediaTagSettings()
    "catchup" -> Route.CatchUp
    "home" -> Route.Home
    else -> Route.Settings
}

/** Admin What's New (Wave 4.4): per-setting jump entries from the plugin. */
@Composable
fun AdminWhatsNewScreen(
    onBack: () -> Unit,
    onNavigate: (Route) -> Unit = {},
    viewModel: AdminWhatsNewViewModel = koinViewModel(),
) {
    val entries = viewModel.entries
    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_ops_whatsnew_title),
        onBack = onBack,
        backgroundColorState = rememberScreenBackgroundColorState(),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(entries, key = { it.id }) { entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigate(whatsNewDestination(entry.routeKind)) }
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = listOfNotNull(entry.settingKey, entry.version).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Admin Usage Stats (Wave 4.4): the local preview + send-now. */
@Composable
fun AdminUsageStatsScreen(
    onBack: () -> Unit,
    viewModel: AdminUsageStatsViewModel = koinViewModel(),
) {
    val preview = viewModel.preview
    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_ops_usage_title),
        onBack = onBack,
        backgroundColorState = rememberScreenBackgroundColorState(),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "usage-send") {
                OutlinedButton(onClick = { viewModel.sendNow() }) {
                    Text(stringResource(Res.string.admin_ops_usage_send))
                }
            }
            preview?.let { current ->
                items(current.events, key = { "${it.eventName}-${it.day}" }) { counter ->
                    Text(
                        text = "${counter.eventName} · ${counter.day} · ${counter.count}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                item(key = "usage-payload") {
                    Text(
                        text = current.payloadJson,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
