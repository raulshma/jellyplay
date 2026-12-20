package com.raulshma.jellyplay.feature.admin.maintenance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.MaintenanceLockMode
import com.raulshma.jellyplay.core.model.MaintenanceMode
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_active
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_clear
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_daily_end
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_daily_start
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_duration_1h
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_duration_2h
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_duration_30m
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_duration_open
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_inactive
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_lock_accounts
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_lock_both
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_lock_remote
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_locked_count
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_message_hint
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_mode_daily
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_mode_manual
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_save
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_maintenance_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Admin → Maintenance Mode: the live window state plus manual /
 * daily window controls. Writes ride the plugin admin routes through the
 * repository; the scheduler applies and expires windows server-side.
 */
@Composable
fun AdminMaintenanceScreen(
    onBack: () -> Unit,
    viewModel: AdminMaintenanceViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current

    var message by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(MaintenanceMode.MANUAL) }
    var lockMode by remember { mutableStateOf(MaintenanceLockMode.BOTH) }
    var durationMinutes by remember { mutableStateOf<Long?>(60) }
    var dailyStart by remember { mutableStateOf("00:00") }
    var dailyEnd by remember { mutableStateOf("08:00") }
    var timeInvalid by remember { mutableStateOf(false) }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_maintenance_title),
        onBack = onBack,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = adaptiveInfo.contentPadding(isTv),
                end = adaptiveInfo.contentPadding(isTv),
                top = 16.dp,
                bottom = adaptiveInfo.bottomPadding(isTv),
            ),
        ) {
            item(key = "admin-maintenance-state") {
                Column {
                    Text(
                        text = stringResource(
                            if (state.maintenance.active) {
                                Res.string.admin_maintenance_active
                            } else {
                                Res.string.admin_maintenance_inactive
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (state.maintenance.active) {
                        Text(
                            text = state.maintenance.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            text = stringResource(
                                Res.string.admin_maintenance_locked_count,
                                state.maintenance.lockedCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "admin-maintenance-form") {
                Column(modifier = Modifier.padding(top = 24.dp)) {
                    Text(
                        stringResource(Res.string.admin_maintenance_mode_manual),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LazyRow(modifier = Modifier.padding(top = 8.dp)) {
                        items(MaintenanceMode.entries) { option ->
                            FilterChip(
                                colors = houseFilterChipColors(),
                                selected = mode == option,
                                onClick = { mode = option },
                                label = {
                                    Text(
                                        stringResource(
                                            if (option == MaintenanceMode.MANUAL) {
                                                Res.string.admin_maintenance_mode_manual
                                            } else {
                                                Res.string.admin_maintenance_mode_daily
                                            },
                                        ),
                                    )
                                },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    }

                    Text(
                        stringResource(Res.string.admin_maintenance_lock_both),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    LazyRow(modifier = Modifier.padding(top = 8.dp)) {
                        items(MaintenanceLockMode.entries) { option ->
                            FilterChip(
                                colors = houseFilterChipColors(),
                                selected = lockMode == option,
                                onClick = { lockMode = option },
                                label = {
                                    Text(
                                        stringResource(
                                            when (option) {
                                                MaintenanceLockMode.ACCOUNTS -> Res.string.admin_maintenance_lock_accounts
                                                MaintenanceLockMode.REMOTE -> Res.string.admin_maintenance_lock_remote
                                                MaintenanceLockMode.BOTH -> Res.string.admin_maintenance_lock_both
                                            },
                                        ),
                                    )
                                },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        placeholder = { Text(stringResource(Res.string.admin_maintenance_message_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        colors = houseTextFieldColors(),
                    )

                    if (mode == MaintenanceMode.MANUAL) {
                        LazyRow(modifier = Modifier.padding(top = 12.dp)) {
                            items(listOf(30L, 60L, 120L, null)) { preset ->
                                FilterChip(
                                    colors = houseFilterChipColors(),
                                    selected = durationMinutes == preset,
                                    onClick = { durationMinutes = preset },
                                    label = {
                                        Text(
                                            stringResource(
                                                when (preset) {
                                                    30L -> Res.string.admin_maintenance_duration_30m
                                                    60L -> Res.string.admin_maintenance_duration_1h
                                                    120L -> Res.string.admin_maintenance_duration_2h
                                                    else -> Res.string.admin_maintenance_duration_open
                                                },
                                            ),
                                        )
                                    },
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                        }
                    } else {
                        Row(modifier = Modifier.padding(top = 12.dp)) {
                            OutlinedTextField(
                                value = dailyStart,
                                onValueChange = { dailyStart = it; timeInvalid = false },
                                label = { Text(stringResource(Res.string.admin_maintenance_daily_start)) },
                                singleLine = true,
                                isError = timeInvalid,
                                modifier = Modifier.weight(1f),
                                colors = houseTextFieldColors(),
                            )
                            OutlinedTextField(
                                value = dailyEnd,
                                onValueChange = { dailyEnd = it; timeInvalid = false },
                                label = { Text(stringResource(Res.string.admin_maintenance_daily_end)) },
                                singleLine = true,
                                isError = timeInvalid,
                                modifier = Modifier.weight(1f).padding(start = 12.dp),
                                colors = houseTextFieldColors(),
                            )
                        }
                    }

                    Row(modifier = Modifier.padding(top = 20.dp)) {
                        Button(
                            colors = primaryButtonColors(),
                            onClick = {
                                if (mode == MaintenanceMode.MANUAL) {
                                    viewModel.applyManual(message, lockMode, durationMinutes)
                                } else {
                                    val start = parseMinuteOfDay(dailyStart)
                                    val end = parseMinuteOfDay(dailyEnd)
                                    if (start == null || end == null) {
                                        timeInvalid = true
                                    } else {
                                        viewModel.applyDaily(message, lockMode, start, end)
                                    }
                                }
                            },
                        ) {
                            Text(stringResource(Res.string.admin_maintenance_save))
                        }
                        TextButton(
                            onClick = { viewModel.clearWindow() },
                            modifier = Modifier.padding(start = 8.dp),
                        ) {
                            Text(stringResource(Res.string.admin_maintenance_clear))
                        }
                    }
                }
            }
        }
    }
}
