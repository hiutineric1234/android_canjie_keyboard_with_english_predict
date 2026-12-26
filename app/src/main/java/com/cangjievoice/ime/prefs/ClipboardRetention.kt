package com.cangjievoice.ime.prefs

enum class ClipboardRetention(val millis: Long) {
    FIFTEEN_MINUTES(900_000L),
    THIRTY_MINUTES(1_800_000L),
    ONE_HOUR(3_600_000L),
    SIX_HOURS(21_600_000L),
    ONE_DAY(86_400_000L),
    NEVER(Long.MAX_VALUE),
}

// Changing the timer cannot restore clips that expired while Android deferred cleanup.
internal fun clipboardCutoff(previous: Long, now: Long, from: Long, to: Long): Long =
    maxOf(previous, now - minOf(from, to))

internal fun clipboardWindow(now: Long, retention: Long, cutoff: Long): Long =
    if (cutoff > 0L) minOf(retention, (now - cutoff).coerceAtLeast(0L)) else retention
