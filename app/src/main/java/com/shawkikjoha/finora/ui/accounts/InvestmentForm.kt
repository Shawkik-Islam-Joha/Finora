package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.displayFormats
import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.data.repository.RoomInvestmentRepository
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.InvestmentAction.*
import com.shawkikjoha.finora.ui.accounts.AssetMode.*
import com.shawkikjoha.finora.ui.components.DayPicker
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
internal fun InvestmentForm(
    mode: AssetMode, old: Investment?, data: FinanceOverview, repo: RoomInvestmentRepository,
    busy: Boolean, error: String?, close: () -> Unit, submit: (suspend () -> Unit) -> Unit,
) {
    val choices = when (mode) {
        NEW -> listOf(OPENING, PURCHASE, GIFT)
        ADD -> listOf(PURCHASE, GIFT)
        VALUE -> listOf(TOTAL, UNIT, STRAIGHT, DECLINING)
        SELL -> listOf(SALE, LOSS)
        PAYOUT -> listOf(DIVIDEND)
        EDIT, REVERSE -> emptyList()
    }
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val last = old?.entries?.last()
    val originalId = rememberSaveable { last?.id.orEmpty() }
    var action by rememberSaveable { mutableStateOf(choices.firstOrNull() ?: OPENING) }
    var name by rememberSaveable { mutableStateOf(old?.info?.name.orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(old?.info?.unit ?: "unit") }
    var type by rememberSaveable { mutableStateOf(old?.info?.type ?: AssetClass.PROPERTY) }
    var share by rememberSaveable { mutableStateOf(old?.info?.ownership?.plain() ?: "100") }
    var quantity by rememberSaveable { mutableStateOf(if (mode == NEW) "1" else "") }
    var full by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var fees by rememberSaveable { mutableStateOf("") }
    var rate by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var picker by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(day)
    val accounts = data.accounts.rows.filter { !it.account.archived && it.account.type != AccountType.DEPOSIT }
    var account by rememberSaveable { mutableStateOf(accounts.singleOrNull()?.account?.id) }
    val info = runCatching { AssetInfo(name.trim(), type, unit.trim(), metalNumber(share)!!) }.getOrNull()
    val money = when {
        action == LOSS || amount.isBlank() && (action == GIFT || action == OPENING) -> Bdt.ZERO
        else -> Bdt.parseOrNull(amount)
    }
    val charges = if (fees.isBlank() || !(action.acquisition || action == SALE)) Bdt.ZERO else Bdt.parseOrNull(fees)
    val units = when {
        full -> old!!.position.units
        action.acquisition || action.disposal -> metalNumber(quantity)
        else -> BigDecimal.ZERO
    }
    val annual = if (action.depreciates) metalNumber(rate) else BigDecimal.ZERO
    val entry = if (choices.isEmpty()) null else runCatching {
        InvestmentEntry(id, date, action, units!!, money!!, charges!!, annual!!, account.takeIf { action.posts }, notes.trim())
    }.getOrNull()
    val calculation by key(old, info, entry, mode) {
        produceState<Result<Investment>?>(null) {
            if (info != null && (entry != null || mode == REVERSE && old!!.entries.size > 1)) {
                val history = if (mode == REVERSE) old!!.entries.dropLast(1) else old?.entries.orEmpty() + entry!!
                value = withContext(Dispatchers.Default) {
                    runCatching { Investment(info, history, LocalDate.now()) }
                }
            }
        }
    }
    val preview = calculation?.getOrNull()
    val source = data.accounts.rows.find { it.account.id == if (mode == REVERSE) last?.account else account }
    val delta = if (mode == REVERSE) Bdt.ZERO - last!!.cash else entry?.cash ?: Bdt.ZERO
    val balance = source?.let { runCatching { it.balance + delta }.getOrNull() }
    val held = data.reservations.filter { it.accountId == source?.account?.id }.sumOf { it.amount.poisha.toBigInteger() }
    val problem = when {
        originalId != last?.id.orEmpty() -> "The asset changed. Reopen it to review."
        info == null -> "Enter a name and unit up to 60 characters each and ownership above 0% through 100%."
        mode == EDIT -> null
        choices.isNotEmpty() && (date > LocalDate.now() || last != null && date < last.day) ->
            "Choose a date from the last entry through today."
        choices.isNotEmpty() && (units == null || (action.acquisition || action.disposal) && units.signum() <= 0) ->
            "Enter a positive quantity with up to ten decimal places."
        mode == SELL && units!! > old!!.position.units -> "Only ${old.position.units.plain()} ${old.info.unit} remain."
        action.posts && accounts.none { it.account.id == account } -> "Select an active cash, bank, wallet or savings account."
        action.posts && source != null && date < source.account.openedOn -> "The account was not open on that date."
        action.depreciates && (annual == null || annual > BigDecimal(100)) -> "Annual depreciation must be between 0 and 100%."
        action == SALE && money != null && charges != null && money <= charges -> "Sale proceeds must exceed fees."
        choices.isNotEmpty() && entry == null -> "Check the amount and fees. Use up to two decimal places."
        calculation?.isFailure == true -> "The resulting position exceeds the supported range."
        (choices.isNotEmpty() || mode == REVERSE && old!!.entries.size > 1) && preview == null -> "Calculating…"
        delta != Bdt.ZERO && balance == null -> "Check the account balance."
        delta < Bdt.ZERO && held.signum() > 0 && balance!!.poisha.toBigInteger() < held ->
            "Release or move reserved savings first."
        else -> null
    }
    AlertDialog(onDismissRequest = close, title = { Text(mode.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == NEW || mode == EDIT) {
                    WealthField("Asset name", name, false) { name = it }
                    if (mode == NEW) {
                        WealthOptions("Asset class", AssetClass.entries.map { it.name to it.label }, type.name) {
                            type = AssetClass.valueOf(it)
                        }
                        WealthField("Ownership (%)", share) { share = it }
                    }
                    WealthField("Unit label", unit, false) { unit = it }
                }
                if (choices.isNotEmpty()) {
                    if (choices.size > 1) WealthOptions("Method", choices.map { it.name to it.label }, action.name) {
                        action = InvestmentAction.valueOf(it)
                    }
                    OutlinedButton({ picker = true }, Modifier.fillMaxWidth()) { Text("Date · ${date.format(displayFormats.date)}") }
                    if (mode == SELL) FilterChip(full, { full = !full }, { Text("All remaining · ${old!!.position.units.plain()}") })
                    if (!full && (action.acquisition || action.disposal)) WealthField("Quantity", quantity) { quantity = it }
                    if (action.valuation) {
                        Text("Enter the value at 100% ownership. Your $share% share applies once.")
                        if (action != UNIT) Text("Total for ${old!!.position.units.plain()} $unit on the selected date.")
                    }
                    else if (action != LOSS) Text("Enter your actual amounts after splitting ownership.")
                    if (action != LOSS) WealthField(when (action) {
                        SALE -> "Your gross proceeds (৳)"
                        DIVIDEND -> "Dividend received (৳)"
                        UNIT -> "Price per unit (৳)"
                        TOTAL -> "Current total (৳)"
                        STRAIGHT, DECLINING -> "Starting total (৳)"
                        else -> "Your cost (৳)"
                    }, amount) { amount = it }
                    if (action.depreciates) WealthField("Annual depreciation (%)", rate) { rate = it }
                    if (action.acquisition || action == SALE) WealthField("Your fees (৳)", fees) { fees = it }
                    if (action.posts) WealthOptions("Account", accounts.map { it.account.id to it.account.name }, account) { account = it }
                    WealthField("Notes", notes, false) { notes = it }
                }
                if (mode == REVERSE) {
                    Text("Reverse ${last!!.action.label} on ${last.day} for ${old!!.info.name}?")
                    if (old.entries.size == 1) Text("This removes the asset.")
                }
                if (preview != null) {
                    Text("After saving · ${preview.position.units.plain()} $unit · cost ${preview.position.basis.displayAmount()}")
                    preview.value?.let { Text("Your value  ${it.displayAmount()}") }
                    preview.disposals[id]?.let { Text("Realized gain or loss  ${it.realizedGain.displayAmount()}") }
                }
                if (delta == Bdt.ZERO) Text("No cash movement")
                else if (source != null && balance != null) {
                    Text("${source.account.name} · ${source.balance.displayAmount()} → ${balance.displayAmount()}")
                    if (balance < Bdt.ZERO) Text("Negative balance", color = MaterialTheme.colorScheme.error)
                }
                (problem ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            com.shawkikjoha.finora.ui.components.FormConfirmation(mode == REVERSE, enabled = !busy && problem == null, modifier = Modifier.testTag("save-investment"), onClick = {
                submit {
                    when (mode) {
                        EDIT -> repo.edit(old!!, name, unit)
                        REVERSE -> repo.reverse(old!!)
                        else -> repo.save(info!!, entry!!, old)
                    }
                }
            }) { Text(if (busy) "Saving…" else if (mode == REVERSE) "Confirm" else "Save") }
        },
        dismissButton = { TextButton(close, enabled = !busy) { Text("Cancel") } })
    if (picker) DayPicker(date, { picker = false }) { day = it.toEpochDay(); picker = false }
}
