// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data.source

import app.yuno.data.model.Video
import app.yuno.data.model.VideoSearchPage
import app.yuno.data.model.ExtractorPageCursor
import app.yuno.data.model.VideoSourceResult

/**
 * Provider boundary for video discovery and stream resolution.
 * Implementations must return real provider data and must not fabricate results.
 */
interface VideoSource {
    suspend fun search(query: String, pageToken: ExtractorPageCursor? = null): VideoSourceResult<VideoSearchPage>
    suspend fun getTrending(region: String, pageToken: String? = null): VideoSourceResult<VideoSearchPage>
    suspend fun getRelated(videoId: String): VideoSourceResult<List<Video>>
    suspend fun resolveStream(videoId: String): VideoSourceResult<Video>
}
