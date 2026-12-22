// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.vpn

import java.lang.reflect.InvocationTargetException

/** One process-wide Xray instance shared by the TUN and local-SOCKS services. */
internal object YunoXrayRuntime {
    private const val BINDING_CLASS = "go.xraybridge.Xraybridge"

    fun startTun(config: String, tunFd: Int) {
        invoke("start", config, tunFd)
    }

    fun startLocalProxy(config: String) {
        invoke("startLocalProxy", config)
    }

    fun stop() {
        invoke("stop")
    }

    fun isRunning(): Boolean = runCatching { invoke("isRunning") as? Boolean == true }
        .getOrDefault(false)

    private fun invoke(name: String, vararg args: Any): Any? {
        val binding = Class.forName(BINDING_CLASS)
        val method = binding.methods.firstOrNull {
            it.name == name && it.parameterCount == args.size
        } ?: error("Xray Android binding method '$name' is missing.")
        return try {
            method.invoke(null, *args)
        } catch (failure: InvocationTargetException) {
            throw (failure.targetException ?: failure)
        }
    }
}
