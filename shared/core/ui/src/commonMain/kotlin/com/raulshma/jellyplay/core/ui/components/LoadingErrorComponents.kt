package com.raulshma.jellyplay.core.ui.components

import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_retry

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp

import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingScreen(modifier: Modifier = Modifier) {
    val isTv = LocalTvMode.current
    val focusRequester = remember { FocusRequester() }
    // On TV the spinner must hold focus while real data is unavailable, otherwise focus is orphaned
    // (nothing else on the screen is focusable until the list/grid composes).
    if (isTv) {
        LaunchedEffect(Unit) { focusRequester.tryRequestFocus("loading") }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (isTv) Modifier.focusRequester(focusRequester).focusable() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        JellyPlayLoadingIndicator(
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * TV-friendly loading page that grabs focus IMMEDIATELY but only shows the spinner after [delay].
 * Avoids flicker on fast loads while still preventing the D-pad from navigating to nonexistent
 * elements behind the loading state.
 *
 * The focus grab is unconditional on TV — even if the spinner never appears, focus is held so the
 * D-pad cannot drift to a stale screen underneath. The visible spinner is gated by [delay] (default
 * 300ms) so loads that complete in <300ms show nothing at all.
 */
@Composable
fun DelayedLoadingScreen(
    modifier: Modifier = Modifier,
    delay: Duration = 300.milliseconds,
) {
    val isTv = LocalTvMode.current
    val focusRequester = remember { FocusRequester() }
    var showSpinner by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (isTv) focusRequester.tryRequestFocus("delayed_loading")
        kotlinx.coroutines.delay(delay)
        showSpinner = true
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (isTv) Modifier.focusRequester(focusRequester).focusable() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = showSpinner,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            JellyPlayLoadingIndicator(
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * Full-screen error state. On TV, focus is deterministic: the Retry button when
 * present, otherwise the screen itself as a focus sink, so an error never leaves
 * the D-pad orphaned.
 *
 * @param message localized error description.
 * @param onRetry retry callback; when null, the Retry button is hidden.
 * @param icon    optional error icon (e.g. `Tabler.Outline.AlertTriangle`) drawn
 *                above the message; null keeps the text-only layout.
 */
@Composable
fun ErrorScreen(
    message: String,
    onRetry: (() -> Unit)? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    val isTv = LocalTvMode.current
    val focusRequester = remember { FocusRequester() }
    // On TV, deterministically focus the Retry button when present so an error screen is never
    // left without an actionable focus target. Without a retry action the box itself becomes a
    // focus sink so focus can't fall through to the navigation drawer rail.
    if (isTv) {
        LaunchedEffect(Unit) {
            focusRequester.tryRequestFocus(if (onRetry != null) "error_retry" else "error_sink")
        }
    }
    val entrance = rememberDetailEntrance()
    Box(
        modifier = modifier
            .fillMaxSize()
            .detailEntrance(progress = { entrance.value })
            .then(if (isTv && onRetry == null) Modifier.focusRequester(focusRequester).focusable() else Modifier)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
            if (!detail.isNullOrBlank() && detail != message) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
            if (onRetry != null) {
                Spacer(modifier = Modifier.height(16.dp))
                val retryFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                androidx.compose.material3.TextButton(
                    onClick = onRetry,
                    shape = ShapeCache.smooth12,
                    modifier = (if (isTv) Modifier.focusRequester(focusRequester) else Modifier)
                        .then(retryFocusState.focusModifier)
                        .tvFocusIndicator(retryFocusState, ShapeCache.smooth12),
                ) {
                    Text(stringResource(Res.string.core_retry))
                }
            }
        }
    }
}

@Composable
fun AppendErrorFooter(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val retryFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(modifier = Modifier.width(8.dp))
        TextButton(
            onClick = onRetry,
            shape = ShapeCache.smooth12,
            modifier = Modifier
                .then(retryFocusState.focusModifier)
                .tvFocusIndicator(retryFocusState, ShapeCache.smooth12),
        ) {
            Text(stringResource(Res.string.core_retry))
        }
    }
}
