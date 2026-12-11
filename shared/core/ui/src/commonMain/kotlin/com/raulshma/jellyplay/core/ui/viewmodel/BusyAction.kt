package com.raulshma.jellyplay.core.ui.viewmodel

/**
 * The ONE busy-action runner (the busy twin of [loadInto]): raise the caller's
 * busy flag(s) via [start], run the single [action], dispatch its [Result] to
 * EXACTLY ONE arm — never both, never neither — and settle via [settle] in a
 * `finally`, so the flag drops on success, on failure, on a throw, and on
 * cancellation alike.
 *
 * Deliberately small, and deliberately STATELESS, exactly like [loadInto]: the
 * helper owns only the raise/dispatch/settle choreography, while each caller
 * keeps mapping Success payloads (and Failure messages, side-effects, and any
 * optimistic pre-writes) into its own state. The settle arms genuinely drifted
 * across the folded sites and that drift is DECLARED at the call sites, not
 * flattened into a one-size settle: sites whose arms already compose the flag
 * drop into their own writes (the same-write atomic settle) find the finally
 * settle a conflated no-op on the happy path — it exists for the throw path —
 * while sites whose arms publish payload/error only settle solely here.
 *
 * The defect this makes unrepresentable is the wedged busy flag: the
 * hand-written ladders settled the flag on a line AFTER the fold, so a
 * throwing [action] (or a throwing arm, or cancellation of the launch) skipped
 * that line and latched the flag forever — the spinner never stopped and the
 * guard refused every retry. Here [settle] rides a `finally`: a throwing
 * action/arm rethrows AFTER [settle] has run, so the flag always drops while
 * the exception keeps propagating exactly as the hand-written ladder let it.
 *
 * [start] runs first, OUTSIDE the try (the [loadInto] shape): sites whose raise
 * must be synchronous — composed into a pre-launch write so an optimistic
 * command's write stays the single update it was, or raising a guard the UI
 * reads before the launch even starts — pass the default empty [start] and
 * raise before the launch themselves; sites whose raise already lived inside
 * the launch pass it as [start]. A throwing [start] settles nothing: at those
 * sites the flag was never raised.
 *
 * The returned [Result] is the action's own result AFTER its arm has run, so a
 * caller whose choreography continues past the runner can leg-gate the
 * continuation on it without re-deciding the dispatch; call sites that don't
 * leg-gate ignore it.
 *
 * Cancellation is never masked: there is no catch anywhere in the runner — the
 * action is awaited bare inside the try — so a cancelled action propagates,
 * NO arm runs, and [settle] still runs in the finally on its way out.
 */
suspend fun <T> runBusyAction(
    start: () -> Unit = {},
    action: suspend () -> Result<T>,
    onSuccess: suspend (T) -> Unit = {},
    onFailure: suspend (Throwable) -> Unit = {},
    settle: () -> Unit = {},
): Result<T> {
    start()
    try {
        val result = action()
        // The arms may suspend, so they ride fold's inline lambdas rather than
        // being passed as function values directly.
        result.fold(
            onSuccess = { onSuccess(it) },
            onFailure = { onFailure(it) },
        )
        return result
    } finally {
        settle()
    }
}
