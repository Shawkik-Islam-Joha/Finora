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
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.data.repository.RoomMetalRepository
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.MetalAction.*
import com.shawkikjoha.finora.ui.components.DayPicker
import java.time.LocalDate
import java.util.UUID

private fun String.money() = if (isBlank()) Bdt.ZERO else Bdt.parseOrNull(this)?.takeIf { it >= Bdt.ZERO }

@Composable
internal fun MetalForm(
    mode: String, old: MetalRecord?, data: FinanceOverview, repo: RoomMetalRepository,
    busy: Boolean, error: String?, close: () -> Unit, submit: (suspend () -> Unit) -> Unit,
) {
    val new = mode == "Add holding"
    val pricing = mode == "Price"
    val disposal = mode == "Disposal"
    val reverse = mode == "Reverse"
    val id = rememberSaveable { UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf(old?.lot?.name.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(old?.lot?.notes.orEmpty()) }
    var action by rememberSaveable { mutableStateOf(if (disposal) SALE else OPENING) }
    var metal by rememberSaveable { mutableStateOf("Gold") }
    var other by rememberSaveable { mutableStateOf("") }
    var form by rememberSaveable { mutableStateOf("Jewelry") }
    var purity by rememberSaveable { mutableStateOf("22") }
    var custom by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf(old?.lot?.unit ?: WeightUnit.BHORI) }
    var gross by rememberSaveable { mutableStateOf("") }
    var stones by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var making by rememberSaveable { mutableStateOf("") }
    var extra by rememberSaveable { mutableStateOf("") }
    var deduction by rememberSaveable { mutableStateOf("") }
    var full by rememberSaveable { mutableStateOf(false) }
    var day by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var picker by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(day)
    val accounts = data.accounts.rows.filter { !it.account.archived && it.account.type != AccountType.DEPOSIT }
    var account by rememberSaveable { mutableStateOf(accounts.singleOrNull()?.account?.id) }
    val cash = action == PURCHASE || action == SALE
    val source = data.accounts.rows.find { it.account.id == if (reverse) old?.steps?.last()?.account else account }
    val cost = amount.money()
    val fees = if (new || action == SALE) extra.money() else Bdt.ZERO
    val validName = name.trim().length in 1..60 && name.none(Char::isISOControl)
    val lot = if (!new) null else runCatching {
        MetalLot(name.trim(), if (metal == "Other") other.trim() else metal, form,
            metalNumber(if (purity == "Custom") custom else purity)!!, metalNumber(gross)!!,
            metalNumber(stones.ifBlank { "0" })!!, unit, cost!!, making.money()!!, fees!!, notes.trim())
    }.getOrNull()
    val grams = if (!disposal) null else if (full) old!!.position.units else metalNumber(gross)?.let(unit::weight)
    val proceeds = if (action == SALE) cost else Bdt.ZERO
    val sale = if (!disposal) null else runCatching { old!!.position.sell(grams!!, proceeds!!, fees!!) }.getOrNull()
    val rate = if (!pricing) null else runCatching {
        MetalRate(id, old!!.lot.metal, old.lot.karats.plain(), 0, unit, cost!!,
            metalNumber(deduction.ifBlank { "0" })!!).also { it.value(old.position.units) }
    }.getOrNull()
    val delta = when {
        reverse -> Bdt.ZERO - old!!.steps.last().cash
        action == PURCHASE -> lot?.let { Bdt.ZERO - it.basis }
        action == SALE -> if (cost != null && fees != null) cost - fees else null
        else -> Bdt.ZERO
    }
    val after = if (source == null || delta == null) null else runCatching { source.balance + delta }.getOrNull()
    val reserved = data.reservations.filter { it.accountId == source?.account?.id }
        .sumOf { it.amount.poisha.toBigInteger() }
    val lastStep = rememberSaveable { old?.steps?.lastOrNull()?.id.orEmpty() }
    val lastPrice = rememberSaveable { old?.rate?.id.orEmpty() }
    val problem = when {
        lastStep != old?.steps?.lastOrNull()?.id.orEmpty() || lastPrice != old?.rate?.id.orEmpty() -> "Holding changed. Close and reopen to review."
        (new || mode == "Edit") && !validName -> "Enter a name of up to 60 characters."
        (new || disposal || pricing) && date > LocalDate.now() -> "Select today or an earlier date."
        disposal && date < old!!.steps.last().day -> "Choose a date on or after the last entry."
        new && lot == null -> "Check the metal, purity (0–24K, above zero), weights and costs. Stones must weigh less than gross."
        action == PURCHASE && (cost == null || cost <= Bdt.ZERO) -> "Enter a positive purchase cost."
        disposal && sale == null -> "Check the weight and amounts. You can remove at most ${old!!.position.units.plain()} g."
        action == SALE && (delta == null || delta <= Bdt.ZERO) -> "Proceeds must exceed selling fees."
        pricing && rate == null -> "Enter a positive price and a deduction from 0 to 100%."
        cash && accounts.none { it.account.id == account } -> "Select an active payment account."
        cash && source != null && date < source.account.openedOn -> "This account was not yet open."
        (cash || reverse && delta != Bdt.ZERO) && after == null -> "Check the account balance."
        after != null && delta != null && delta < Bdt.ZERO && reserved.signum() > 0 &&
            after.poisha.toBigInteger() < reserved -> "Release or move the goal allocation before using these funds."
        else -> null
    }
    AlertDialog(onDismissRequest = close, title = { Text(mode) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (new || mode == "Edit") WealthField("Name", name, false) { name = it }
                if (new || disposal) {
                    val choices = if (new) listOf(OPENING, GIFT, PURCHASE) else listOf(SALE, LOSS, DAMAGE)
                    WealthOptions("Action", choices.map { it.name to it.name.lowercase().replaceFirstChar(Char::uppercase) },
                        action.name) { action = MetalAction.valueOf(it) }
                }
                if (new) {
                    WealthOptions("Metal", listOf("Gold", "Silver", "Platinum", "Other").map { it to it }, metal) { metal = it }
                    if (metal == "Other") WealthField("Metal name", other, false) { other = it }
                    WealthOptions("Form", listOf("Jewelry", "Bar", "Coin", "Other").map { it to it }, form) { form = it }
                    WealthOptions("Purity", listOf("24", "22", "21", "18", "14").map { it to "${it}K" } +
                        ("Custom" to "Custom"), purity) { purity = it }
                    if (purity == "Custom") WealthField("Karats · 24 = pure", custom) { custom = it }
                }
                if (new || disposal || pricing) {
                    OutlinedButton({ picker = true }, Modifier.fillMaxWidth()) { Text("Date · ${date.format(displayFormats.date)}") }
                    if (action == DAMAGE) Text("Enter only the unusable weight to write off. The rest keeps its proportional cost.")
                    if (disposal) FilterChip(full, { full = !full }, { Text("All remaining · ${old!!.position.units.plain()} g") })
                    if (!full) WealthOptions(if (pricing) "Price per" else "Weight unit",
                        WeightUnit.entries.map { it.name to it.label }, unit.name) { unit = WeightUnit.valueOf(it) }
                    if (!pricing && !full) WealthField(if (new) "Gross weight" else "Net weight removed", gross) { gross = it }
                    if (new) WealthField("Stone weight (optional)", stones) { stones = it }
                    if (new || pricing || action == SALE) WealthField(when {
                        pricing -> "Price (৳)"
                        action == SALE -> "Gross proceeds (৳)"
                        else -> "Purchase cost (৳)"
                    }, amount) { amount = it }
                    if (new) WealthField("Making charges (৳)", making) { making = it }
                    if (new || action == SALE) WealthField(if (new) "Additional costs (৳)" else "Selling fees (৳)", extra) { extra = it }
                    if (pricing) {
                        Text("Applies to all ${old!!.lot.karats.plain()}K ${old.lot.metal} holdings.")
                        WealthField("Resale deduction (%)", deduction) { deduction = it }
                        if (rate != null) Text("Resale estimate  ${rate.value(old.position.units, true).displayAmount()}")
                    }
                    if (cash) WealthOptions("Account", accounts.map { it.account.id to it.account.name }, account) { account = it }
                }
                if (new || mode == "Edit") WealthField("Notes", notes, false) { notes = it }
                if (lot != null) Text("Net ${lot.net.plain()} g · basis ${lot.basis.displayAmount()}")
                if (sale != null) Text("Remaining ${sale.remaining.units.plain()} g · basis ${sale.remaining.basis.displayAmount()}\nRealized change ${sale.realizedGain.displayAmount()}")
                if (reverse) {
                    val step = old!!.steps.last()
                    Text("Reverse ${step.action.name.lowercase()} on ${step.day} · ${step.grams.plain()} g?")
                    if (old.steps.size == 1) Text("This removes the holding. Shared prices remain.")
                    else Text("Restores ${(old.position.units + step.grams).plain()} g.")
                }
                if (mode == "Remove price") Text("Remove the ${old!!.rate?.date()?.format(displayFormats.date)} price for all ${old.lot.karats.plain()}K ${old.lot.metal} holdings? The previous price will apply if available.")
                if (delta == Bdt.ZERO) Text("No cash movement")
                else if (source != null && after != null) {
                    Text("${source.account.name} · ${source.balance.displayAmount()} → ${after.displayAmount()}")
                    if (after < Bdt.ZERO) Text("Negative balance", color = MaterialTheme.colorScheme.error)
                }
                (problem ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            com.shawkikjoha.finora.ui.components.FormConfirmation(reverse || mode == "Remove price", enabled = !busy && problem == null, onClick = {
                submit {
                    when (mode) {
                        "Add holding" -> repo.acquire(id, lot!!, date, action, account.takeIf { cash })
                        "Edit" -> repo.edit(old!!, name, notes)
                        "Price" -> repo.price(old!!, id, date, unit, rate!!.price, rate.deduction)
                        "Remove price" -> repo.removePrice(old!!)
                        "Reverse" -> repo.reverse(old!!)
                        "Disposal" -> repo.dispose(old!!, id, date, action, grams!!, proceeds!!, fees!!, account.takeIf { cash })
                    }
                }
            }) { Text(if (busy) "Saving…" else if (reverse || mode == "Remove price") "Confirm" else "Save") }
        },
        dismissButton = { TextButton(close, enabled = !busy) { Text("Cancel") } })
    if (picker) DayPicker(date, { picker = false }) { day = it.toEpochDay(); picker = false }
}
