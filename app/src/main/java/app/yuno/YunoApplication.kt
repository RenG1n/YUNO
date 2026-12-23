// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno

import android.app.Application
import android.util.Log
import app.yuno.vpn.YunoProxyRouting
import coil.ImageLoader
import coil.ImageLoaderFactory
import app.yuno.vpn.YunoHttpClient
import app.yuno.vpn.VpnRoutingMode
import app.yuno.vpn.VpnRoutingStore
import app.yuno.vpn.XrayConfigBuilder
import app.yuno.vpn.YunoVpnService

class YunoApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        if (!YunoProxyRouting.installProcessProxySelector()) {
            Log.e(TAG, "Unable to install YUNO's process-local proxy selector.")
            return
        }

        // If Android killed the process while YUNO-only routing was active,
        // restore the loopback guard before any app HTTP clients are created.
        val routingMode = VpnRoutingStore(this).mode()
        val savedState = getSharedPreferences(
            YunoVpnService.STATE_PREFS,
            MODE_PRIVATE
        ).getString(YunoVpnService.KEY_STATE, YunoVpnService.STATE_DISCONNECTED)
        val routeWasRequested = savedState in setOf(
            YunoVpnService.STATE_CONNECTING,
            YunoVpnService.STATE_CONNECTED,
            YunoVpnService.STATE_RECONNECTING,
            YunoVpnService.STATE_ERROR
        )
        if (routingMode == VpnRoutingMode.YUNO_ONLY && routeWasRequested) {
            runCatching {
                YunoProxyRouting.activateLocalProxy(XrayConfigBuilder.LOCAL_PROXY_PORT)
            }.onFailure { failure ->
                Log.e(TAG, "Unable to restore YUNO's fail-closed local proxy route.", failure)
            }
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient { YunoHttpClient.client }
            .build()

    private companion object {
        const val TAG = "YUNO"
    }
}
