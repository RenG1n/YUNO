// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno

import android.app.Application
import android.util.Log
import app.yuno.vpn.YunoProxyRouting

class YunoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (!YunoProxyRouting.installProcessProxySelector()) {
            Log.e(TAG, "Unable to install YUNO's process-local proxy selector.")
        }
    }

    private companion object {
        const val TAG = "YUNO"
    }
}
