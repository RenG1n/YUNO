// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno

import android.app.Application
import android.util.Log
import app.yuno.vpn.YunoProxyRouting
import coil.ImageLoader
import coil.ImageLoaderFactory
import okhttp3.OkHttpClient

class YunoApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        if (!YunoProxyRouting.installProcessProxySelector()) {
            Log.e(TAG, "Unable to install YUNO's process-local proxy selector.")
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient {
                OkHttpClient.Builder()
                    .proxySelector(YunoProxyRouting.proxySelector)
                    .build()
            }
            .build()

    private companion object {
        const val TAG = "YUNO"
    }
}
