package com.raulshma.jellyplay.core.data.remote

import android.util.Log
import com.raulshma.jellyplay.core.data.util.DataBuildFlags

/**
 * Android wiring for the ONE shared video remote-control executor
 * ([SharedVideoRemoteControlDispatcher], jvmShared beside
 * [RemoteControlReceiver]): the near-verbatim Android/desktop twins
 * collapsed into that fold, and this class is only its Android port
 * adapter — the bound-engine read off [ActivePlayerController] plus the
 * debug-guarded logger (the former twin's `DataBuildFlags.debugBuild`
 * gate on every `Log.d` line, tag preserved).
 *
 * The public name/constructor are unchanged (Koin + the androidHostTest
 * suite construct it exactly as before); all routing lives in the shared
 * executor.
 */
class AndroidVideoRemoteControlDispatcher(
    activePlayerController: ActivePlayerController,
    remoteNavigationBridge: RemoteNavigationBridge,
) : VideoRemoteControlDispatcher by SharedVideoRemoteControlDispatcher(
    engineProvider = { activePlayerController.engine },
    remoteNavigationBridge = remoteNavigationBridge,
    log = { message ->
        if (DataBuildFlags.debugBuild) {
            Log.d(TAG, message)
        }
    },
) {
    companion object {
        private const val TAG = "VideoRemoteCtrl"
    }
}
