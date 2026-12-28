package com.shawkikjoha.finora.ui.accounts

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.AccountIssue
import com.shawkikjoha.finora.domain.AccountType

internal enum class AccountStyle(val key: String, val icon: Int, val label: Int) {
    CASH("cash", R.drawable.ic_account_money, R.string.type_cash),
    BANK("bank", R.drawable.ic_account_bank, R.string.type_bank),
    MOBILE_WALLET("mobile", R.drawable.ic_account_mobile, R.string.type_mobile),
    SAVINGS("savings", R.drawable.ic_account_savings, R.string.type_savings),
    DEPOSIT("deposit", R.drawable.ic_account_deposit, R.string.type_deposit),
    OTHER("wallet", R.drawable.ic_account_wallet, R.string.type_other),
}

internal fun AccountType.style() = AccountStyle.valueOf(name)

internal fun iconFor(key: String?, type: AccountType): AccountStyle =
    AccountStyle.entries.firstOrNull { it.key == key } ?: type.style()

internal val accents = listOf(
    null to R.string.accent_auto,
    0xFF006B58.toInt() to R.string.accent_teal,
    0xFF355CAD.toInt() to R.string.accent_blue,
    0xFF7647A7.toInt() to R.string.accent_violet,
    0xFFA03762.toInt() to R.string.accent_rose,
    0xFF945006.toInt() to R.string.accent_amber,
)

@Composable
internal fun AccountAvatar(style: AccountStyle, accent: Int?) {
    Surface(
        shape = CircleShape,
        color = accent?.let { Color(it) } ?: MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (accent == null) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(style.icon), contentDescription = null)
        }
    }
}

internal fun AccountIssue.message() = when (this) {
    AccountIssue.NAME -> R.string.invalid_name
    AccountIssue.NOTES -> R.string.invalid_notes
    AccountIssue.AMOUNT -> R.string.invalid_amount
    AccountIssue.FUTURE_DATE -> R.string.invalid_opening_date
    AccountIssue.AFTER_POSTING -> R.string.after_posting
    AccountIssue.DUPLICATE_NAME -> R.string.duplicate_account
    AccountIssue.CHANGED -> R.string.account_changed
    AccountIssue.OVERFLOW -> R.string.balance_overflow
    AccountIssue.STORAGE -> R.string.account_save_failed
}
