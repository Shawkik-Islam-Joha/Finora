package com.shawkikjoha.finora.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shawkikjoha.finora.domain.Bdt
import java.math.BigInteger

// One ledger per application. Only the saved setting drives UI formatters, never a preview.
internal var currencyStyle by mutableStateOf(CurrencyStyle.SIGN)

internal fun Bdt.displayAmount() = format().displayCurrency()
internal fun displayPoisha(value: BigInteger) = Bdt.formatPoisha(value).displayCurrency()
internal fun String.displayCurrency() = if (currencyStyle == CurrencyStyle.SIGN) this else replace("৳", "BDT ")
