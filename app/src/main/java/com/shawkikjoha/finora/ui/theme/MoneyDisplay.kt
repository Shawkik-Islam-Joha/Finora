package com.shawkikjoha.finora.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shawkikjoha.finora.domain.Bdt
import com.shawkikjoha.finora.domain.BaseCurrency
import java.math.BigInteger

// The preview can format its own amounts without changing these app-wide defaults.
internal var baseCurrency by mutableStateOf(BaseCurrency.BDT)
internal var currencyStyle by mutableStateOf(CurrencyStyle.SIGN)

internal fun Bdt.displayAmount() = format().displayCurrency()
internal fun displayPoisha(value: BigInteger) = Bdt.formatPoisha(value).displayCurrency()
private val formattedAmount = Regex("""৳([0-9][0-9,]*)\.([0-9]{2})""")

internal fun Bdt.previewAmount(appearance: Appearance) = format().displayCurrency(appearance.unit, appearance.currency)
internal fun String.displayCurrency(): String = displayCurrency(baseCurrency, currencyStyle)

private fun String.displayCurrency(unit: BaseCurrency, style: CurrencyStyle): String {
    val prefix = style.prefixFor(unit)
    if (unit.southAsian) return replace("৳", prefix)
    return formattedAmount.replace(this) { match ->
        val whole = match.groupValues[1].replace(",", "").reversed().chunked(3).joinToString(",").reversed()
        "$prefix$whole.${match.groupValues[2]}"
    }.replace("৳", prefix)
}
