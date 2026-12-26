// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.content.Context

enum class VpnRoutingMode { YUNO_ONLY, SELECTED_APPS }

/** Persists the user's per-app VPN allow-list policy. */
class VpnRoutingStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    fun mode(): VpnRoutingMode = runCatching {
        VpnRoutingMode.valueOf(preferences.getString(KEY_MODE, null) ?: VpnRoutingMode.YUNO_ONLY.name)
    }.getOrDefault(VpnRoutingMode.YUNO_ONLY)
    fun setMode(mode: VpnRoutingMode) { preferences.edit().putString(KEY_MODE, mode.name).apply() }
    fun selectedPackages(): Set<String> = preferences.getStringSet(KEY_PACKAGES, emptySet())?.toSet().orEmpty()
    fun setPackageSelected(packageName: String, selected: Boolean) {
        if (packageName.isBlank()) return
        val packages = selectedPackages().toMutableSet()
        if (selected) packages.add(packageName) else packages.remove(packageName)
        preferences.edit().putStringSet(KEY_PACKAGES, packages).apply()
    }
    /** Empty manual selection stays empty; it never silently routes all apps. */
    fun allowedPackages(ownPackageName: String): Set<String> = when (mode()) {
        VpnRoutingMode.YUNO_ONLY -> setOf(ownPackageName)
        VpnRoutingMode.SELECTED_APPS -> selectedPackages()
    }
    private companion object {
        const val PREFERENCES = "yuno_vpn_routing"
        const val KEY_MODE = "routing_mode"
        const val KEY_PACKAGES = "selected_packages"
    }
}