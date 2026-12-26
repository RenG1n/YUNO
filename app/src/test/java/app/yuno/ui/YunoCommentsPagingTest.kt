// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import app.yuno.data.model.VideoComment
import org.junit.Assert.assertEquals
import org.junit.Test

class YunoCommentsPagingTest {
    @Test
    fun mergesPagesWithoutDuplicateCommentIds() {
        val first = comment("first")
        val duplicate = comment("duplicate")
        val incomingDuplicate = comment("duplicate", text = "Updated content")
        val next = comment("next")

        val merged = mergeCommentPage(
            existing = listOf(first, duplicate),
            incoming = listOf(incomingDuplicate, next)
        )

        assertEquals(listOf("first", "duplicate", "next"), merged.map { it.id })
        assertEquals("Comment duplicate", merged[1].text)
    }

    @Test
    fun rejectsRepeatedContinuationToken() {
        assertEquals(null, nextCommentPageToken("page-2", "page-2"))
        assertEquals("page-3", nextCommentPageToken("page-2", "page-3"))
        assertEquals(null, nextCommentPageToken("page-2", null))
    }

    private fun comment(id: String, text: String = "Comment $id") = VideoComment(
        id = id,
        authorName = "Author",
        authorAvatarUrl = null,
        authorUrl = null,
        text = text,
        publishedText = null,
        likeCountText = null,
        verifiedAuthor = false,
        pinned = false,
        heartedByCreator = false,
        replyCount = null
    )
}
