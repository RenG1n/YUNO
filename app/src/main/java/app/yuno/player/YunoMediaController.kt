// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.player

import android.content.ComponentName
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

/** Connects the Compose UI to the player owned by YunoPlaybackService. */
@Composable
fun rememberYunoMediaController(): MediaController? {
    val context = LocalContext.current.applicationContext
    var controller by remember(context) { mutableStateOf<MediaController?>(null) }

    DisposableEffect(context) {
        var disposed = false
        val token = SessionToken(context, ComponentName(context, YunoPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()

        future.addListener(
            {
                val connected = runCatching { future.get() }.getOrNull()
                if (!disposed) controller = connected
            },
            ContextCompat.getMainExecutor(context)
        )

        onDispose {
            disposed = true
            MediaController.releaseFuture(future)
            controller = null
        }
    }
    return controller
}
