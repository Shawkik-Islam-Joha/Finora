package com.shawkikjoha.finora.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.domain.BaseCurrency
import java.math.BigInteger

// One ledger per application. Only the saved setting drives UI formatters, never a preview.
internal var baseCurrency by mutableStateOf(BaseCurrency.BDT)
internal var currencyStyle by mutableStateOf(CurrencyStyle.SIGN)

internal fun Bdt.displayAmount() = format().displayCurrency()
internal fun displayPoisha(value: BigInteger) = Bdt.formatPoisha(value).displayCurrency()
private val formattedAmount = Regex("""৳([0-9][0-9,]*)\.([0-9]{2})""")

internal fun String.displayCurrency(): String {
    val unit = baseCurrency
    val prefix = currencyStyle.prefixFor(unit)
    if (unit.southAsian) return replace("৳", prefix)
    return formattedAmount.replace(this) { match ->
        val whole = match.groupValues[1].replace(",", "").reversed().chunked(3).joinToString(",").reversed()
        "$prefix$whole.${match.groupValues[2]}"
    }.replace("৳", prefix)
}
