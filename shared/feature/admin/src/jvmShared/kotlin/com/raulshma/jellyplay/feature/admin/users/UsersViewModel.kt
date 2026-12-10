package com.raulshma.jellyplay.feature.admin.users

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.error.UserErrorMessages
import com.raulshma.jellyplay.core.data.log.Log
import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.model.ManagedUser
import com.raulshma.jellyplay.core.ui.viewmodel.ConfirmationHost
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import com.raulshma.jellyplay.core.ui.viewmodel.loadInto

/**
 * The users admin load phase — the sealed machine that replaced the former
 * `isLoading` / `isRefreshing` / `error` / `users` (+ `currentUserId` /
 * `adminCount`) boolean-and-nullable soup (convention §1; the
 * Analytics/Transcodes precedent shape): those fields could hold
 * combinations the screen never meant to render (a shown `error` over a
 * stale list during a refresh, `isLoading` beside fresh rows) and every
 * render site re-derived which one won. One phase, one render decision.
 */
@Immutable
sealed interface UsersLoadPhase {
    /** The cold (re)load is in flight — the full-screen spinner. */
    data object Loading : UsersLoadPhase

    /**
     * A manual refresh is in flight — the pre-refresh payload stays visible
     * underneath. Raised ONLY from [Loaded]: a retry from [Failed] keeps the
     * error face until the fetch settles, matching the former behavior where
     * a refresh raised nothing over a shown error (the start arm was a no-op
     * when refreshing), so the ErrorScreen kept replacing the list for the
     * whole refresh — the faithful encoding, no behavior delta (pinned in
     * UsersViewModelTest). A refresh FAILURE from here settles [Failed]
     * carrying the stale triple: the former failure arm set `error` and
     * cleared both flags, dropping the stale list behind the full-screen
     * error face while the retained payload fields stood (invisible, as
     * HEAD retained them). A null-message failure mints no [Failed] — the
     * former `error = null` fell through to the content face, so it settles
     * [Loaded] over the stale payload instead.
     */
    data class Refreshing(
        val staleUsers: List<ManagedUser>,
        val staleCurrentUserId: String?,
        val staleAdminCount: Int,
    ) : UsersLoadPhase

    /** The last fetch settled — the overview payload ([UsersOverview] fields) as the screen renders it. */
    data class Loaded(
        val users: List<ManagedUser>,
        val currentUserId: String?,
        val adminCount: Int,
    ) : UsersLoadPhase

    /**
     * A load (or a create/delete verb) failed — the full-screen error;
     * [UsersViewModel.loadUsers] retries it. Carries the stale triple the
     * failure retained (the SyncPlay `Failed(message, staleGroups)` /
     * Devices precedent): invisible behind the error face, exactly as HEAD
     * retained its `users` / `currentUserId` / `adminCount` fields through
     * failures, but it is what a null-message refresh failure settles
     * against — [Loaded] over the stale payload (the triple-failure chain).
     */
    data class Failed(
        val message: String?,
        val staleUsers: List<ManagedUser> = emptyList(),
        val staleCurrentUserId: String? = null,
        val staleAdminCount: Int = 0,
    ) : UsersLoadPhase
}

/**
 * The overview payload the phase currently holds (Loaded data, or the
 * Refreshing/Failed arms' stale triples as a Loaded); an empty payload
 * under Loading — the arm that carries none.
 */
internal fun UsersLoadPhase.payloadOrEmpty(): UsersLoadPhase.Loaded = when (val phase = this) {
    is UsersLoadPhase.Loaded -> phase
    is UsersLoadPhase.Refreshing -> UsersLoadPhase.Loaded(
        users = phase.staleUsers,
        currentUserId = phase.staleCurrentUserId,
        adminCount = phase.staleAdminCount,
    )
    is UsersLoadPhase.Failed -> UsersLoadPhase.Loaded(
        users = phase.staleUsers,
        currentUserId = phase.staleCurrentUserId,
        adminCount = phase.staleAdminCount,
    )
    UsersLoadPhase.Loading -> UsersLoadPhase.Loaded(emptyList(), null, 0)
}

data class UsersState(
    val loadPhase: UsersLoadPhase = UsersLoadPhase.Loading,
    val showCreateDialog: Boolean = false,
    /** True while a delete request is in flight — also the dialog's confirmLoading and the delete-confirmation host's in-flight fact. */
    val isDeleting: Boolean = false,
)

/** Decode cap for the 40 dp row avatar (128 px covers ~3.2x density). */
internal const val AVATAR_MAX_WIDTH = 128

class UsersViewModel(
    private val adminRepository: AdminRepository,
) : JellyPlayViewModel() {

    private val _state = composeState(UsersState())
    val state: UsersState get() = _state.value

    /**
     * Delete-confirmation host (replaces the old showDeleteDialog +
     * selectedUser state pair). Settle arm: clears on SUCCESS only — a
     * failed delete keeps the dialog open over the error. Guard source: the
     * host's dismiss/confirm rule; [UsersState.isDeleting] is the
     * caller-owned in-flight fact it reads.
     */
    val deleteConfirmation = ConfirmationHost<ManagedUser>()

    /**
     * Avatar URL for a list row: the repository's bearer-less
     * `/Users/{id}/Images/Primary` builder, or null (initials fallback) when
     * no server is active or the id is not a GUID.
     */
    fun avatarUrl(user: ManagedUser): String? =
        adminRepository.getUserImageUrl(user.id, user.primaryImageTag, maxWidth = AVATAR_MAX_WIDTH)
            .ifEmpty { null }

    init {
        loadUsers()
    }

    /**
     * Manual refresh: raises [UsersLoadPhase.Refreshing] ONLY from
     * [UsersLoadPhase.Loaded] (the stale payload stays visible underneath);
     * from [UsersLoadPhase.Failed] the phase is untouched here — the error
     * face kept showing for the whole refresh under the former flags (the
     * refresh start arm was a no-op and a shown error was deliberately
     * kept), and the fetch settles the phase directly (success →
     * [UsersLoadPhase.Loaded], the former `error = null` write; failure →
     * [UsersLoadPhase.Failed] with the new message carrying the stale triple
     * retained beneath the error face — the former failure arm set `error`
     * and left the payload fields standing behind it).
     */
    fun refresh() {
        launch {
            val priorPhase = _state.value.loadPhase
            if (priorPhase is UsersLoadPhase.Loaded) {
                _state.value = _state.value.copy(
                    loadPhase = UsersLoadPhase.Refreshing(
                        staleUsers = priorPhase.users,
                        staleCurrentUserId = priorPhase.currentUserId,
                        staleAdminCount = priorPhase.adminCount,
                    ),
                )
            }
            loadUsers(refreshing = true)
        }
    }

    fun loadUsers() {
        launch { loadUsers(refreshing = false) }
    }

    private suspend fun loadUsers(refreshing: Boolean) {
        // Access control is enforced by AdminRouteContainer before this screen
        // is reached; the server still 403s as a backstop if state is stale.
        // Flavour start (see loadInto): the cold load raises Loading, a
        // refresh raises nothing here (refresh() raised Refreshing from
        // Loaded already, and a shown error is deliberately kept).
        //
        // The payload in flight when this load started (Loaded data /
        // Refreshing stale / Failed stale; empty under Loading, which
        // carries none — the former retained `users` field is exactly this
        // payload for every arm that had one). A null-message failure settles
        // Loaded over it: the former `error = null` write fell through the
        // error rung to the content face, minting no error at all.
        val priorPayload = _state.value.loadPhase.payloadOrEmpty()
        loadInto(
            start = {
                if (!refreshing) {
                    _state.value = _state.value.copy(loadPhase = UsersLoadPhase.Loading)
                }
            },
            fetch = { adminRepository.getUsersOverview() },
            onSuccess = { overview ->
                _state.value = _state.value.copy(
                    loadPhase = UsersLoadPhase.Loaded(
                        users = overview.users,
                        currentUserId = overview.currentUserId,
                        adminCount = overview.adminCount,
                    ),
                )
            },
            onFailure = { e ->
                Log.e("Users", "Failed to fetch users", e)
                val message = e.message
                _state.value = _state.value.copy(
                    loadPhase = if (message != null) {
                        UsersLoadPhase.Failed(
                            message,
                            staleUsers = priorPayload.users,
                            staleCurrentUserId = priorPayload.currentUserId,
                            staleAdminCount = priorPayload.adminCount,
                        )
                    } else {
                        UsersLoadPhase.Loaded(
                            users = priorPayload.users,
                            currentUserId = priorPayload.currentUserId,
                            adminCount = priorPayload.adminCount,
                        )
                    },
                )
            },
        )
    }

    fun showCreateDialog() {
        _state.value = _state.value.copy(showCreateDialog = true)
    }

    fun dismissCreateDialog() {
        _state.value = _state.value.copy(showCreateDialog = false)
    }

    fun createUser(name: String, password: String?) {
        launch {
            val result = adminRepository.createUser(name, password)
            if (result.isSuccess) {
                _state.value = _state.value.copy(showCreateDialog = false)
                loadUsers()
            } else {
                Log.e("Users", "Failed to create user", result.exceptionOrNull())
                // The former `error =` write over whatever face was showing —
                // under Loaded/Refreshing/Failed that is the full-screen
                // error face (the dialog stays open over it); under a cold
                // Loading the spinner won and the in-flight load's settle
                // always overwrote the parked error (success cleared it,
                // failure replaced it), so Loading keeps its phase.
                _state.value = _state.value.copy(
                    loadPhase = verbFailurePhase(UserErrorMessages.resolve(result, "Failed to create user")),
                )
            }
        }
    }

    /**
     * The create/delete verb-failure phase: the resolved message over the
     * current face, except under [UsersLoadPhase.Loading] where the former
     * parked `error` was invisible under the spinner and always overwritten
     * by the in-flight load's settle — preserving that arm verbatim.
     * Otherwise the message rides over the payload the current face holds
     * (the former verb-failure `error =` writes left the retained payload
     * fields standing; under [UsersLoadPhase.Failed] that is its stale
     * triple, carried through unchanged).
     */
    private fun verbFailurePhase(message: String): UsersLoadPhase {
        val phase = _state.value.loadPhase
        if (phase is UsersLoadPhase.Loading) return phase
        val payload = phase.payloadOrEmpty()
        return UsersLoadPhase.Failed(
            message,
            staleUsers = payload.users,
            staleCurrentUserId = payload.currentUserId,
            staleAdminCount = payload.adminCount,
        )
    }

    /** Opens the delete-confirm dialog for [user]. */
    fun showDeleteDialog(user: ManagedUser) = deleteConfirmation.show(user)

    /**
     * Refused while a delete is in flight (host rule; [UsersState.isDeleting]
     * is the caller-owned fact) — the dialog stays open until the request settles.
     */
    fun dismissDeleteDialog() = deleteConfirmation.dismiss(inFlight = _state.value.isDeleting)

    /**
     * Deletes the pending user. Settle arm: clears on SUCCESS only — the
     * failure arm leaves the pending user held so the dialog stays open over
     * the error. [UsersState.isDeleting] spans the request so a second
     * confirm and a dismiss are refused.
     */
    fun deleteUser() {
        val user = deleteConfirmation.confirm(inFlight = _state.value.isDeleting) ?: return
        launch {
            _state.value = _state.value.copy(isDeleting = true)
            val result = adminRepository.deleteUser(user.id)
            if (result.isSuccess) {
                _state.value = _state.value.copy(isDeleting = false)
                deleteConfirmation.clear()
                loadUsers()
            } else {
                Log.e("Users", "Failed to delete user", result.exceptionOrNull())
                _state.value = _state.value.copy(
                    isDeleting = false,
                    loadPhase = verbFailurePhase(UserErrorMessages.resolve(result, "Failed to delete user")),
                )
            }
        }
    }
}
