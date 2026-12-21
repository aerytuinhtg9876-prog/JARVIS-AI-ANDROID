package com.ytdost.app.util

import java.util.Locale

fun formatCount(n: Long): String = when {
    n >= 1_000_000L -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000L -> String.format(Locale.US, "%.1fK", n / 1_000.0)
    else -> n.toString()
}

fun daysAgo(millis: Long, now: Long = System.currentTimeMillis()): Int =
    ((now - millis) / 86_400_000L).toInt().coerceAtLeast(0)
