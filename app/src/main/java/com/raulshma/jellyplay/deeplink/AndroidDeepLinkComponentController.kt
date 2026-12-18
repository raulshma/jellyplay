package com.raulshma.jellyplay.deeplink

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.raulshma.jellyplay.core.datastore.security.SecuritySlice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Reconciles the Android manifest `<activity-alias>` deep-link components with
 * [SecuritySlice] (`deepLinksEnabled`, `externalWebDeepLinksEnabled`) via
 * [PackageManager.setComponentEnabledSetting], so disabling deep links in
 * Security settings removes JellyPlay from the OS "Open with" / Share choosers
 * without affecting the launcher, widgets, notifications, or TV Watch Next.
 */
class AndroidDeepLinkComponentController(
    private val context: Context,
) {
    fun apply(deepLinksEnabled: Boolean, externalWebDeepLinksEnabled: Boolean) {
        val pm = context.packageManager
        setEnabled(pm, ALIAS_CUSTOM, deepLinksEnabled)
        setEnabled(pm, ALIAS_WEB, deepLinksEnabled)
        setEnabled(pm, ALIAS_SHARE, deepLinksEnabled)
        setEnabled(pm, ALIAS_EXTERNAL_WEB, deepLinksEnabled && externalWebDeepLinksEnabled)
    }

    fun observe(security: Flow<SecuritySlice>, scope: CoroutineScope) {
        scope.launch {
            security
                .map { it.deepLinksEnabled to it.externalWebDeepLinksEnabled }
                .distinctUntilChanged()
                .collect { (deepLinks, externalWeb) ->
                    apply(deepLinksEnabled = deepLinks, externalWebDeepLinksEnabled = externalWeb)
                }
        }
    }

    private fun setEnabled(pm: PackageManager, className: String, enabled: Boolean) {
        val component = ComponentName(context.packageName, className)
        val desiredState = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        try {
            if (pm.getComponentEnabledSetting(component) != desiredState) {
                pm.setComponentEnabledSetting(component, desiredState, PackageManager.DONT_KILL_APP)
            }
        } catch (_: Exception) {
            // Component may not exist in test/isolated manifest contexts.
        }
    }

    companion object {
        const val ALIAS_CUSTOM = "com.raulshma.jellyplay.deeplink.DeepLinkCustomAlias"
        const val ALIAS_WEB = "com.raulshma.jellyplay.deeplink.DeepLinkWebAlias"
        const val ALIAS_EXTERNAL_WEB = "com.raulshma.jellyplay.deeplink.DeepLinkExternalWebAlias"
        const val ALIAS_SHARE = "com.raulshma.jellyplay.deeplink.DeepLinkShareAlias"
    }
}
