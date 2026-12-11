package com.raulshma.jellyplay.feature.admin.plugins

import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.model.PluginInfo
import com.raulshma.jellyplay.core.model.PluginInstallationInfo
import com.raulshma.jellyplay.core.model.PluginPackage
import com.raulshma.jellyplay.core.model.PluginRepository
import com.raulshma.jellyplay.core.data.repository.PluginAdminRepository
import com.raulshma.jellyplay.core.concurrency.PollSpec
import com.raulshma.jellyplay.core.concurrency.RefreshCycle
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto
import kotlinx.coroutines.flow.MutableStateFlow

data class PluginsState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val isRefreshing: Boolean = false,
    val selectedTabIndex: Int = 0,
    val installedPlugins: List<PluginInfo> = emptyList(),
    val availablePackages: List<PluginPackage> = emptyList(),
    val repositories: List<PluginRepository> = emptyList(),
    val activeInstallations: List<PluginInstallationInfo> = emptyList(),
    val catalogSearchQuery: String = "",
    val isCatalogLoading: Boolean = false,
    val isReposLoading: Boolean = false,
    /** Catalog status filter, mirroring jellyfin-web's status chips. */
    val catalogStatusFilter: PluginStatusFilter = PluginStatusFilter.INSTALLED,
    /** Catalog category filter, mirroring jellyfin-web's category chips. */
    val catalogCategoryFilter: PluginCategory = PluginCategory.ALL,
) {
    /** GUIDs of installed plugins, used by the Available/Installed status filter. */
    val installedGuids: Set<String> get() = installedPlugins.map { it.id }.toSet()

    val filteredPackages: List<PluginPackage>
        get() {
            var result: Iterable<PluginPackage> = availablePackages

            // Status filter: All / Installed / Available (jellyfin-web default = Installed).
            result = when (catalogStatusFilter) {
                PluginStatusFilter.ALL -> result
                PluginStatusFilter.INSTALLED -> result.filter { it.guid in installedGuids }
                PluginStatusFilter.AVAILABLE -> result.filter { it.guid !in installedGuids }
            }

            // Category filter.
            if (catalogCategoryFilter != PluginCategory.ALL) {
                result = result.filter {
                    PluginCategory.fromServer(it.category) == catalogCategoryFilter
                }
            }

            // Free-text search over name/description/category/owner.
            if (catalogSearchQuery.isNotBlank()) {
                val query = catalogSearchQuery.lowercase()
                result = result.filter { pkg ->
                    pkg.name.lowercase().contains(query) ||
                        pkg.description.lowercase().contains(query) ||
                        pkg.category.lowercase().contains(query) ||
                        pkg.owner.lowercase().contains(query)
                }
            }
            return result.toList()
        }
}

/** Catalog status filter options (mirror `pluginStatusOption.ts`). */
enum class PluginStatusFilter(val displayName: String) {
    ALL("All"),
    INSTALLED("Installed"),
    AVAILABLE("Available"),
}

class PluginsViewModel(
    private val pluginAdminRepository: PluginAdminRepository,
) : JellyPlayViewModel() {

    private companion object {
        /** Cadence of the installation-progress poll. */
        const val INSTALL_POLL_INTERVAL_MS = 5_000L
    }

    private val _state = composeState(PluginsState())
    val state: PluginsState get() = _state.value

    private val hasActiveInstalls = MutableStateFlow(false)

    init {
        loadInstalledPlugins()
    }

    fun loadInstalledPlugins() {
        launch {
            loadInstalledPluginsLadder(
                start = { _state.value = _state.value.copy(isLoading = true, error = null) },
            )
            // Final-update settle, the VM's legacy shape: the arms never touch
            // the loading flag. Declared timing unification (see loadInto):
            // the old ladder fired the fetch fire-and-forget, so this flag
            // cleared before the fetch landed; the folded ladder awaits it.
            _state.value = _state.value.copy(isLoading = false)
        }
    }

    fun refresh() {
        launch {
            _state.value = _state.value.copy(isRefreshing = true)
            fetchInstalledPlugins()
            when (_state.value.selectedTabIndex) {
                1 -> fetchCatalog()
                2 -> fetchRepositories()
            }
            _state.value = _state.value.copy(isRefreshing = false)
        }
    }

    private fun fetchInstalledPlugins() {
        launch {
            // No start flags: the refresh/polling-drain callers raise none (and
            // refresh raises its own isRefreshing around this call).
            loadInstalledPluginsLadder(start = { })
        }
    }

    /** The shared (fetch, arms) triple both installed-plugins ladders dispatch. */
    private suspend fun loadInstalledPluginsLadder(start: () -> Unit) {
        loadInto(
            start = start,
            fetch = { pluginAdminRepository.getInstalledPlugins() },
            onSuccess = ::applyInstalledPlugins,
            onFailure = ::logInstalledPluginsFailure,
        )
    }

    private fun applyInstalledPlugins(plugins: List<PluginInfo>) {
        _state.value = _state.value.copy(installedPlugins = plugins.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }))
    }

    private fun logInstalledPluginsFailure(e: Throwable) {
        Log.e("Plugins", "Failed to fetch plugins", e)
        _state.value = _state.value.copy(error = e.message)
    }

    fun loadCatalog() {
        if (_state.value.availablePackages.isNotEmpty()) return
        fetchCatalog()
    }

    private fun fetchCatalog() {
        launch {
            // Canonical per-arm settle (the installed leg's sibling shape):
            // start raises only the catalog flag — the former ladder cleared
            // no error — and each arm drops the flag itself.
            loadInto(
                start = { _state.value = _state.value.copy(isCatalogLoading = true) },
                fetch = { pluginAdminRepository.getAvailablePackages() },
                onSuccess = { packages ->
                    _state.value = _state.value.copy(
                        availablePackages = packages.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
                        isCatalogLoading = false,
                    )
                },
                onFailure = { e ->
                    Log.e("Plugins", "Failed to fetch catalog", e)
                    _state.value = _state.value.copy(
                        error = e.message,
                        isCatalogLoading = false,
                    )
                },
            )
        }
    }

    fun loadRepositories() {
        if (_state.value.repositories.isNotEmpty()) return
        fetchRepositories()
    }

    private fun fetchRepositories() {
        launch {
            // Canonical per-arm settle, as the catalog leg above: the flag
            // rises alone at start and each arm drops it.
            loadInto(
                start = { _state.value = _state.value.copy(isReposLoading = true) },
                fetch = { pluginAdminRepository.getRepositories() },
                onSuccess = { repos ->
                    _state.value = _state.value.copy(
                        repositories = repos,
                        isReposLoading = false,
                    )
                },
                onFailure = { e ->
                    Log.e("Plugins", "Failed to fetch repositories", e)
                    _state.value = _state.value.copy(
                        error = e.message,
                        isReposLoading = false,
                    )
                },
            )
        }
    }

    fun selectTab(index: Int) {
        _state.value = _state.value.copy(selectedTabIndex = index)
        when (index) {
            1 -> loadCatalog()
            2 -> loadRepositories()
        }
    }

    fun enablePlugin(plugin: PluginInfo) {
        launch {
            pluginAdminRepository.setPluginEnabled(plugin.id, plugin.version, enabled = true)
            settleThenRefetch(delayMs = 500) { fetchInstalledPlugins() }
        }
    }

    fun disablePlugin(plugin: PluginInfo) {
        launch {
            pluginAdminRepository.setPluginEnabled(plugin.id, plugin.version, enabled = false)
            settleThenRefetch(delayMs = 500) { fetchInstalledPlugins() }
        }
    }

    fun uninstallPlugin(pluginId: String) {
        launch {
            pluginAdminRepository.uninstallPlugin(pluginId)
            settleThenRefetch(delayMs = 500) { fetchInstalledPlugins() }
        }
    }

    fun installPackage(
        name: String,
        assemblyGuid: String? = null,
        version: String? = null,
        repositoryUrl: String? = null,
    ) {
        launch {
            pluginAdminRepository.installPackage(
                name = name,
                assemblyGuid = assemblyGuid,
                version = version,
                repositoryUrl = repositoryUrl,
            ).onSuccess {
                hasActiveInstalls.value = true
                settleThenRefetch(delayMs = 1000) { fetchActiveInstallations() }
            }.onFailure { e ->
                Log.e("Plugins", "Failed to install package", e)
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun cancelInstallation(packageId: String) {
        launch {
            pluginAdminRepository.cancelPackageInstallation(packageId)
            settleThenRefetch(delayMs = 500) { fetchActiveInstallations() }
        }
    }

    private fun fetchActiveInstallations() {
        launch {
            pluginAdminRepository.getPackageInstallations().onSuccess { installations ->
                _state.value = _state.value.copy(activeInstallations = installations)
                hasActiveInstalls.value = installations.isNotEmpty()
                if (installations.isEmpty()) {
                    fetchInstalledPlugins()
                }
            }
        }
    }

    /**
     * The installation-progress poll, registered once and bound to screen
     * visibility by [startInstallationPolling]/[stopInstallationPolling]
     * (the LogsViewModel/JellyPlayTranscodesViewModel shape — the
     * refresh-cycle module's gate/poll/fetch split, not a hand-rolled
     * `collectLatest { while (active) { delay(5000); fetch } }` loop). The
     * gate is "installations are active": a closed round fetches nothing. The
     * fetch arm stays the fire-and-forget [fetchActiveInstallations] launch,
     * so a thrown fetch cannot kill the loop.
     */
    private val installationPollCycle = RefreshCycle(
        scope = scope,
        poll = PollSpec(intervalMs = INSTALL_POLL_INTERVAL_MS),
        gate = { hasActiveInstalls.value },
        fetch = { fetchActiveInstallations() },
    )

    /**
     * Screen-visibility hook: arms the installation poll (the screen calls
     * this from its `LifecycleStartEffect`). Safe to call on every entry into
     * START — a repeated call replaces the running loop ([RefreshCycle.start]).
     */
    fun startInstallationPolling() {
        installationPollCycle.start()
    }

    /** Stops the poll started by [startInstallationPolling]; the VM owner kills it for good. */
    fun stopInstallationPolling() {
        installationPollCycle.stop()
    }

    fun addRepository(name: String, url: String) {
        launch {
            val current = _state.value.repositories.toMutableList()
            current.add(PluginRepository(name = name, url = url, isEnabled = true))
            pluginAdminRepository.setRepositories(current).onSuccess {
                _state.value = _state.value.copy(repositories = current)
            }.onFailure { e ->
                Log.e("Plugins", "Failed to add repository", e)
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun removeRepository(index: Int) {
        launch {
            val current = _state.value.repositories.toMutableList()
            if (index in current.indices) {
                current.removeAt(index)
                pluginAdminRepository.setRepositories(current).onSuccess {
                    _state.value = _state.value.copy(repositories = current)
                }.onFailure { e ->
                    Log.e("Plugins", "Failed to remove repository", e)
                    _state.value = _state.value.copy(error = e.message)
                }
            }
        }
    }

    fun toggleRepository(index: Int, enabled: Boolean) {
        launch {
            val current = _state.value.repositories.toMutableList()
            if (index in current.indices) {
                current[index] = current[index].copy(isEnabled = enabled)
                pluginAdminRepository.setRepositories(current).onSuccess {
                    _state.value = _state.value.copy(repositories = current)
                }.onFailure { e ->
                    Log.e("Plugins", "Failed to toggle repository", e)
                    _state.value = _state.value.copy(error = e.message)
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _state.value = _state.value.copy(catalogSearchQuery = query)
    }

    fun updateStatusFilter(filter: PluginStatusFilter) {
        _state.value = _state.value.copy(catalogStatusFilter = filter)
    }

    fun updateCategoryFilter(category: PluginCategory) {
        _state.value = _state.value.copy(catalogCategoryFilter = category)
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }
}
