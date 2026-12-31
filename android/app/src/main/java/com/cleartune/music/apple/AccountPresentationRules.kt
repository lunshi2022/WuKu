package com.cleartune.music.apple

/** Official VIP expiry ("2030-01-01 00:00:00") reduced to the calendar date, or null when unusable. */
internal fun vipExpiryDate(expiresAt: String?): String? {
    val raw = expiresAt?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val date = raw.substringBefore(' ').substringBefore('T')
    if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(date)) return null
    return runCatching { java.time.LocalDate.parse(date).toString() }.getOrNull()
}
