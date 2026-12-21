// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data.model

data class LocalVideoPlaylist(
    val id: String,
    val name: String,
    val videos: List<Video>,
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    init {
        require(id.isNotBlank()) { "Playlist id must not be blank" }
        require(name.isNotBlank()) { "Playlist name must not be blank" }
        require(videos.map { it.id }.distinct().size == videos.size) {
            "A local playlist cannot contain duplicate video IDs"
        }
    }
}
