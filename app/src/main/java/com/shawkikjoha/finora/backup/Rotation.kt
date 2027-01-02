package com.shawkikjoha.finora.backup

import java.time.ZonedDateTime

internal enum class Interval(val label: String, private val days: Long) {
    DAILY("Daily", 1), THREE("Every 3 days", 3), WEEKLY("Weekly", 7), MONTHLY("Monthly", 0);

    fun after(start: ZonedDateTime): Long =
        (if (days == 0L) start.plusMonths(1) else start.plusDays(days)).toInstant().toEpochMilli()
}

internal data class CopyRecord(val uri: String, val name: String, val digest: Fingerprint)

// Journal the newly created URI before writing. Only a verified copy may displace an older one.
internal class Rotation(
    private val load: () -> List<CopyRecord>,
    private val save: (List<CopyRecord>) -> Unit,
    private val valid: (CopyRecord) -> Boolean,
    private val retire: (CopyRecord) -> Unit,
) {
    fun recover(): List<CopyRecord> {
        val records = load()
        require(records.size <= 3)
        // A missing or edited document no longer belongs to the rotation.
        val surviving = records.filter(valid)
        if (surviving.size == 3) retire(surviving.first())
        return surviving.takeLast(2).also { if (it != records) save(it) }
    }

    fun stage(previous: List<CopyRecord>, fresh: CopyRecord, write: () -> Unit) {
        require(previous.size <= 2 && previous.none { it.uri == fresh.uri })
        save(previous + fresh)
        write()
        check(valid(fresh))
        if (previous.size == 2 && valid(previous.first())) retire(previous.first())
        save((previous + fresh).takeLast(2))
    }
}

internal fun needsPublication(force: Boolean, latest: CopyRecord?, previousUri: String?,
    signature: String, previousSignature: String?): Boolean =
    force || latest == null || latest.uri != previousUri || signature != previousSignature
