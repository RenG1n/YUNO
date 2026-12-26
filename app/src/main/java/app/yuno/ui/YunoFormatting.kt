// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import android.text.format.DateUtils
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Formats YouTube upload metadata for compact video rows.
 * Prefer the extractor timestamp so ISO strings never leak into the UI.
 */
internal fun formatUploadAge(timestampMs: Long?, sourceText: String?): String? {
    timestampMs?.takeIf { it > 0L }?.let { timestamp ->
        return DateUtils.getRelativeTimeSpanString(
            timestamp,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }

    val raw = sourceText?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val isoDate = raw.take(10)
    if (isoDate.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) {
        val parsed = runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(isoDate)
        }.getOrNull()
        if (parsed != null) {
            return SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(parsed)
        }
    }
    return raw
}
