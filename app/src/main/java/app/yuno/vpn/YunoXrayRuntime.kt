// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.vpn

import java.lang.reflect.InvocationTargetException

/** One process-wide Xray instance shared by the TUN and local-SOCKS services. */
internal object YunoXrayRuntime {
    // gomobile derives the Java package from the Go package name (xraybridge),
    // not from a "go." prefix. Confirmed against the generated APK DEX:
    // Lxraybridge/Xraybridge;
    private const val BINDING_CLASS = "xraybridge.Xraybridge"

    fun startTun(config: String, tunFd: Int) {
        invoke("start", config, tunFd)
        requireRunning("TUN")
    }

    fun startLocalProxy(config: String) {
        invoke("startLocalProxy", config)
        requireRunning("локального SOCKS5-прокси")
    }

    fun stop() {
        invoke("stop")
    }

    fun isRunning(): Boolean = runCatching { invoke("isRunning") as? Boolean == true }
        .getOrDefault(false)

    private fun requireRunning(route: String) {
        check(invoke("isRunning") as? Boolean == true) {
            "Xray не подтвердил запуск $route. Маршрут не считается подключённым."
        }
    }

    private fun invoke(name: String, vararg args: Any): Any? {
        val binding = try {
            Class.forName(BINDING_CLASS)
        } catch (failure: ClassNotFoundException) {
            throw IllegalStateException(
                "Не найден Xray Android binding '$BINDING_CLASS'. " +
                    "Проверьте упаковку xray.aar и libgojni.so в APK.",
                failure
            )
        } catch (failure: LinkageError) {
            throw IllegalStateException(
                "Не удалось загрузить нативную библиотеку Xray. Проверьте libgojni.so и ABI устройства.",
                failure
            )
        }
        val method = binding.methods.firstOrNull {
            it.name == name && it.parameterCount == args.size
        } ?: error("Xray Android binding method '$name' is missing.")
        return try {
            method.invoke(null, *args)
        } catch (failure: InvocationTargetException) {
            val cause = failure.targetException ?: failure
            if (cause is LinkageError) {
                throw IllegalStateException(
                    "Не удалось связаться с нативным Xray. Проверьте libgojni.so и ABI устройства.",
                    cause
                )
            }
            throw cause
        } catch (failure: LinkageError) {
            throw IllegalStateException(
                "Ошибка загрузки нативного Xray. Проверьте libgojni.so и ABI устройства.",
                failure
            )
        }
    }
}
