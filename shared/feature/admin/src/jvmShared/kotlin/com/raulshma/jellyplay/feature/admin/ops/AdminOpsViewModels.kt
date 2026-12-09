package com.raulshma.jellyplay.feature.admin.ops

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.raulshma.jellyplay.core.data.repository.OpsRepository
import com.raulshma.jellyplay.core.model.UsagePreview
import com.raulshma.jellyplay.core.model.AdminWhatsNewEntry
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.launch

/** Admin What's New (Wave 4.4): loads the plugin's jump entries once. */
class AdminWhatsNewViewModel(
    private val opsRepository: OpsRepository,
) : JellyPlayViewModel() {

    var entries: List<AdminWhatsNewEntry> by mutableStateOf(emptyList())
        private set

    init {
        launch { entries = opsRepository.whatsNew() }
    }
}

/** Admin Usage Stats (Wave 4.4): local preview + send-now. */
class AdminUsageStatsViewModel(
    private val opsRepository: OpsRepository,
) : JellyPlayViewModel() {

    var preview: UsagePreview? by mutableStateOf(null)
        private set

    init {
        launch { preview = opsRepository.usagePreview() }
    }

    fun sendNow() {
        launch {
            opsRepository.sendUsage()
            preview = opsRepository.usagePreview()
        }
    }
}
