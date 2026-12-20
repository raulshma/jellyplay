package com.raulshma.jellyplay.feature.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.PublicUser
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.components.JellyPlayCircularProgressIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.PasswordTextField
import com.raulshma.jellyplay.core.ui.components.UserAvatar
import com.raulshma.jellyplay.core.ui.components.avatarColorPair
import com.raulshma.jellyplay.core.ui.components.avatarColorsFor
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.core.ui.message.asText
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.auth.generated.resources.Res
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_error_username_required
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_maintenance_heading
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_password
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_quick_connect
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_sign_in
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_sign_in_title
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_signing_in
import com.raulshma.jellyplay.feature.auth.generated.resources.auth_username
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoginScreen(
    serverAddress: String,
    onLoginSuccess: () -> Unit,
    onQuickConnect: () -> Unit,
    onBack: () -> Unit,
    viewModel: AuthViewModel = koinViewModel(),
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    // The login machine is VM-owned (AuthViewModel.loginPhase / loginError) —
    // NOT a screen-local saveable. The former `isLoggingIn` rememberSaveable
    // flag's only writer lived inside the login result callback, so a process
    // death mid-login restored a stuck `true` that disabled the submit button
    // forever (the recorded `pinVerifying` bug shape, worse because saveable
    // persisted it). A fresh ViewModel constructs at Idle with no error; a
    // config change keeps the surviving VM's phase.
    val loginPhase by viewModel.loginPhase.collectAsStateWithLifecycle()
    val isLoggingIn = loginPhase is LoginPhase.Submitting
    val error by viewModel.loginError.collectAsStateWithLifecycle()
    // The server's public-user directory — the avatar strip and the header's
    // matched profile picture. Decoration, never a gate: before it lands, and
    // whenever the server hides or refuses it, the form renders as it did.
    val publicUsersPhase by viewModel.publicUsersPhase.collectAsStateWithLifecycle()
    val maintenancePhase by viewModel.maintenancePhase.collectAsStateWithLifecycle()
    val maintenanceState = (maintenancePhase as? MaintenancePhase.Ready)?.state
    // Server branding: anonymous probe — decoration, never a gate.
    val brandingPhase by viewModel.brandingPhase.collectAsStateWithLifecycle()
    val branding = (brandingPhase as? BrandingPhase.Ready)?.branding?.takeIf { it.enabled }
    val publicUsers = (publicUsersPhase as? PublicUsersPhase.Ready)?.users.orEmpty()
    val matchedUser = matchedPublicUser(username, publicUsers)
    var contentVisible by rememberSaveable { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        contentVisible = true
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.auth_sign_in_title),
        onBack = onBack,
    ) { padding ->
        val adaptiveInfo = LocalAdaptiveInfo.current
        val isTv = LocalTvMode.current
        val contentPad = adaptiveInfo.contentPadding(isTv)
        val usernameFocusRequester = remember { FocusRequester() }
        val passwordFocusRequester = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            if (isTv) usernameFocusRequester.tryRequestFocus("login_username")
        }

        LaunchedEffect(serverAddress) {
            viewModel.loadPublicUsers(serverAddress)
            viewModel.loadMaintenance(serverAddress)
            viewModel.loadBranding(serverAddress)
        }

        /**
         * A tap on a public-user avatar names that user on the form. A tap on
         * ANOTHER account drops the typed password (it was the previous
         * account's); re-picking the same one keeps it. An account WITH a
         * password lands focus on the password field — the next thing to
         * type; one without leaves focus where it is (Sign in submits it with
         * an empty password).
         */
        fun selectPublicUser(user: PublicUser) {
            if (!username.equals(user.name, ignoreCase = true)) password = ""
            username = user.name
            viewModel.clearLoginError()
            if (user.hasPassword) passwordFocusRequester.tryRequestFocus("login_password")
        }

        fun submit() {
            if (username.isBlank()) {
                viewModel.setLoginFieldError(
                    LoginFieldError.USERNAME,
                    UiMessage.Resource(Res.string.auth_error_username_required),
                )
                return
            }
            keyboardController?.hide()
            viewModel.login(serverAddress, username, password) { result ->
                result.onSuccess {
                    onLoginSuccess()
                }
                // Failure: the VM parked the typed error (SERVER + the
                // exception-vs-fallback message) and settled the phase to
                // Idle — nothing left for the screen to do here.
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = contentPad, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                visible = contentVisible,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(
                    initialOffsetY = { it / 20 },
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it / 20 })
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Branding splash: the configured splash image
                    // crowns the form when the server enables branding.
                    branding?.splashUrl?.let { splashUrl ->
                        com.raulshma.jellyplay.core.ui.image.MediaImage(
                            url = splashUrl,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .clip(ShapeCache.smooth16),
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    // The 72 dp header slot: the profile picture of the public
                    // user the typed username names, else the generic icon
                    // (no match, or the match has no picture).
                    val matchedAvatarUrl = remember(matchedUser, serverAddress) {
                        matchedUser?.let { publicUserAvatarUrl(serverAddress, it) }
                    }
                    if (matchedUser != null && matchedAvatarUrl != null) {
                        val colorScheme = MaterialTheme.colorScheme
                        val (containerTriplet, onContainerTriplet) = remember(colorScheme) {
                            avatarColorPair(colorScheme)
                        }
                        val (avatarColor, onAvatarColor) =
                            remember(matchedUser.name, containerTriplet, onContainerTriplet) {
                                avatarColorsFor(matchedUser.name, containerTriplet, onContainerTriplet)
                            }
                        UserAvatar(
                            name = matchedUser.name,
                            size = 72.dp,
                            avatarColor = avatarColor,
                            onAvatarColor = onAvatarColor,
                            imageUrl = matchedAvatarUrl,
                            textStyle = MaterialTheme.typography.displaySmall,
                            modifier = Modifier.semantics { contentDescription = matchedUser.name },
                        )
                    } else if (branding?.logoUrl != null) {
                        // Branding logo takes the header slot when set.
                        val logoUrl = branding.logoUrl.orEmpty()
                        com.raulshma.jellyplay.core.ui.image.MediaImage(
                            url = logoUrl,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier.size(72.dp),
                        )
                    } else {
                        Icon(
                            Tabler.Outline.User,
                            contentDescription = null,
                            modifier = Modifier.size(72.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        branding?.serverName ?: serverAddress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Maintenance banner: the anonymous public state —
            // decoration, never a gate (the form stays fully usable).
            AnimatedVisibility(
                visible = maintenanceState?.active == true,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), shrinkTowards = Alignment.Top)
            ) {
                Surface(
                    shape = ShapeCache.smooth16,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Icon(Tabler.Outline.Tool, contentDescription = null)
                        Column(modifier = Modifier.padding(start = 12.dp)) {
                            Text(
                                text = stringResource(Res.string.auth_maintenance_heading),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            )
                            Text(
                                text = maintenanceState?.message.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = publicUsers.isNotEmpty(),
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), shrinkTowards = Alignment.Top)
            ) {
                PublicUserStrip(
                    serverAddress = serverAddress,
                    users = publicUsers,
                    selectedUser = matchedUser,
                    onSelect = { user -> selectPublicUser(user) },
                )
            }

            Spacer(modifier = Modifier.height(if (publicUsers.isEmpty()) 32.dp else 16.dp))

            AnimatedVisibility(
                visible = contentVisible,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(
                    initialOffsetY = { it / 20 },
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it / 20 })
            ) {
                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it
                        viewModel.clearLoginError()
                    },
                    label = { Text(stringResource(Res.string.auth_username)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(usernameFocusRequester)
                        .semantics { contentType = ContentType.Username },
                    isError = error?.field == LoginFieldError.USERNAME,
                    colors = houseTextFieldColors(),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            AnimatedVisibility(
                visible = contentVisible,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(
                    initialOffsetY = { it / 20 },
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it / 20 })
            ) {
                PasswordTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        viewModel.clearLoginError()
                    },
                    label = { Text(stringResource(Res.string.auth_password)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(passwordFocusRequester),
                    isError = error?.field == LoginFieldError.PASSWORD,
                    imeAction = ImeAction.Done,
                    keyboardActions = KeyboardActions(onDone = { submit(); keyboardController?.hide() }),
                    contentType = ContentType.Password,
                )
            }

            if (error != null) {
                Spacer(modifier = Modifier.height(8.dp))
                AnimatedVisibility(
                    visible = error != null,
                    enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = ShapeCache.smooth8,
                    ) {
                        Text(
                            error!!.message.asText(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            AnimatedVisibility(
                visible = contentVisible,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(
                    initialOffsetY = { it / 20 },
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it / 20 })
            ) {
                val signInFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
                Button(
                    colors = primaryButtonColors(),
                    onClick = { submit() },
                    enabled = !isLoggingIn,
                    modifier = Modifier.fillMaxWidth()
                        .then(signInFocusState.focusModifier)
                        .tvFocusIndicator(signInFocusState, ShapeCache.smooth12),
                ) {
                    if (isLoggingIn) {
                        JellyPlayCircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (isLoggingIn) stringResource(Res.string.auth_signing_in) else stringResource(Res.string.auth_sign_in))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedVisibility(
                visible = contentVisible,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(
                    initialOffsetY = { it / 20 },
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                ),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it / 20 })
            ) {
                val quickConnectFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
                OutlinedButton(
                    onClick = onQuickConnect,
                    enabled = !isLoggingIn,
                    modifier = Modifier.fillMaxWidth()
                        .then(quickConnectFocusState.focusModifier)
                        .tvFocusIndicator(quickConnectFocusState, ShapeCache.smooth12),
                ) {
                    Icon(Tabler.Outline.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(Res.string.auth_quick_connect))
                }
            }
        }
    }
}
