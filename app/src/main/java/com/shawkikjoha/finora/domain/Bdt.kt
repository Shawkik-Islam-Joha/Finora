package com.shawkikjoha.finora.domain

import java.math.BigDecimal

/** Signed BDT in poisha. A negative balance is valid, a negative entry amount isn't. */
data class Bdt(val poisha: Long) : Comparable<Bdt> {
    override fun compareTo(other: Bdt): Int = poisha.compareTo(other.poisha)
    operator fun plus(other: Bdt) = Bdt(Math.addExact(poisha, other.poisha))
    operator fun minus(other: Bdt) = Bdt(Math.subtractExact(poisha, other.poisha))

    /** Plain, editable amount. Safe even for Long.MIN_VALUE. */
    fun decimal(): String = BigDecimal.valueOf(poisha, 2).toPlainString()

    /** Taka sign, Bangladeshi digit grouping and two decimal places. */
    fun format(): String = formatPoisha(poisha.toBigInteger())

    companion object {
        internal fun formatPoisha(poisha: java.math.BigInteger): String {
            val digits = BigDecimal(poisha, 2).toPlainString().removePrefix("-")
            val whole = digits.substringBefore('.')
            val grouped = if (whole.length <= 3) whole else {
                val prefix = whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
                prefix + "," + whole.takeLast(3)
            }
            val sign = if (poisha.signum() < 0) "-" else ""
            return sign + "৳" + grouped + "." + digits.substringAfter('.')
        }

        val ZERO = Bdt(0)
        private val plainAmount = Regex("""[+-]?[0-9]+(?:\.[0-9]{1,2})?""")

        /** Accept plain Latin or Bengali digits. Reject grouping, exponents and rounding. */
        fun parseOrNull(input: String): Bdt? {
            val trimmed = input.trim()
            if (trimmed.length !in 1..64) return null
            val normalized = buildString {
                for (char in trimmed) {
                    append(if (char in '০'..'৯') '0' + (char - '০') else char)
                }
            }
            if (!plainAmount.matches(normalized)) return null
            return try {
                Bdt(BigDecimal(normalized).movePointRight(2).longValueExact())
            } catch (_: ArithmeticException) {
                null
            }
        }
    }
}
