package com.reclack.walletkit.model

import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * RFC 3339 as Reclack writes it, with or without fractional seconds. Kept as
 * the string it arrived as and parsed on demand, so a round trip through the
 * session store cannot reformat a timestamp into something else.
 */
object Timestamps {
    /** Milliseconds since the epoch, or 0 for anything unparseable, which reads
     * as "already expired" and is the safe direction to fail. */
    fun parse(value: String): Long = try {
        Instant.parse(value).toEpochMilli()
    } catch (_: DateTimeParseException) {
        0L
    }
}
