package com.shawkikjoha.finora.domain

// Display labels for a single ledger with two fractional digits. No exchange rates.
internal enum class BaseCurrency(val title: String, val symbol: String, val southAsian: Boolean = false) {
    BDT("Bangladeshi taka", "৳", true),
    USD("US dollar", "$"),
    EUR("Euro", "€"),
    GBP("British pound", "£"),
    INR("Indian rupee", "₹", true),
    PKR("Pakistani rupee", "₨", true),
    NPR("Nepalese rupee", "रू", true),
    LKR("Sri Lankan rupee", "Rs", true),
    AED("UAE dirham", "د.إ"),
    SAR("Saudi riyal", "ر.س"),
    MYR("Malaysian ringgit", "RM"),
    SGD("Singapore dollar", "S$"),
    AUD("Australian dollar", "A$"),
    CAD("Canadian dollar", "C$"),
    CNY("Chinese yuan", "¥"),
    THB("Thai baht", "฿")
}
