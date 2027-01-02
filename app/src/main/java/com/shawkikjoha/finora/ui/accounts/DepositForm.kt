package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.displayFormats
import com.shawkikjoha.finora.ui.components.ChoiceLabel

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.currencyStyle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.DayPicker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun WealthField(label: String, value: String, numeric: Boolean = true, set: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 500) set(it) }, Modifier.fillMaxWidth().testTag(label),
        label = { Text(label.replace("(BDT)", "(${currencyStyle.mark})").replace("(৳)", "(${currencyStyle.mark})")) }, singleLine = numeric,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WealthOptions(title: String, values: List<Pair<String, String>>, current: String?, choose: (String) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    if (values.size > 16) {
        LongChoiceList(values, current, choose)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEach { (key, label) -> FilterChip(key == current, { choose(key) }, { ChoiceLabel(label) }, Modifier.weight(1f)) }
    }
}

private fun String.amount() = if (isBlank()) Bdt.ZERO else Bdt.parseOrNull(this)

@Composable
internal fun DepositForm(
    mode: String, record: DepositRecord?, data: FinanceOverview, free: List<AccountBalance>, repo: DepositRepository,
    busy: Boolean, error: Boolean, close: () -> Unit, submit: (suspend () -> Unit) -> Unit,
) {
    val old = record?.terms
    val renew = mode == "Renew"
    val new = old == null || renew
    val dps = old?.dps ?: (mode == "DPS")
    val reverse = mode.startsWith("Reverse-")
    val payments = data.accounts.rows.filter { !it.account.archived && it.account.type != AccountType.DEPOSIT }
    val today = LocalDate.now()
    val id = rememberSaveable { UUID.randomUUID().toString() }
    var bank by rememberSaveable { mutableStateOf(old?.bank.orEmpty()) }
    var account by rememberSaveable { mutableStateOf(old?.account ?: free.singleOrNull()?.account?.id) }
    var payment by rememberSaveable { mutableStateOf(old?.payment ?: payments.singleOrNull()?.account?.id) }
    var start by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var end by rememberSaveable { mutableStateOf(today.plusYears(1).toEpochDay()) }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    var term by rememberSaveable { mutableStateOf(old?.months?.toString() ?: "12") }
    var due by rememberSaveable { mutableStateOf(old?.dueDay?.toString() ?: today.dayOfMonth.toString()) }
    var amount by rememberSaveable { mutableStateOf(when {
        mode == "Close" || renew && !dps -> record!!.outstanding.decimal()
        renew && dps -> old!!.principal.decimal()
        mode == "Payment" -> record!!.schedule.firstOrNull { it.paid < it.amount }
            ?.let { (it.amount - it.paid).decimal() }.orEmpty()
        else -> ""
    }) }
    var rate by rememberSaveable { mutableStateOf(old?.rate ?: "0") }
    var quote by rememberSaveable { mutableStateOf("") }
    var tax by rememberSaveable { mutableStateOf("") }
    var fees by rememberSaveable { mutableStateOf("") }
    var adjustment by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var frequency by rememberSaveable { mutableStateOf(old?.frequency ?: 0) }
    var compounds by rememberSaveable { mutableStateOf(old?.compounds ?: 0) }
    var auto by rememberSaveable { mutableStateOf(old?.renew ?: false) }
    var funding by rememberSaveable { mutableStateOf(DepositOperation.PAY) }
    var match by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    val from = LocalDate.ofEpochDay(start)
    val money = amount.amount()
    val fee = fees.amount()
    val terms = if (new) runCatching {
        val months = if (dps) requireNotNull(term.wholeWithin(1200)) else 1
        val day = if (dps) requireNotNull(due.wholeWithin(31)) else 0
        require(months in 1..1200)
        DepositTerms(id, requireNotNull(account), requireNotNull(payment), bank.trim(), from,
            if (dps) from.plusMonths(months.toLong()) else LocalDate.ofEpochDay(end),
            requireNotNull(money), day, months, rate.latinDigits(), if (quote.isBlank()) null else requireNotNull(quote.amount()),
            requireNotNull(tax.amount()), requireNotNull(fee), requireNotNull(adjustment.amount()),
            frequency, compounds, auto, notes.trim(), old?.id)
    }.getOrNull() else null
    val fundingNeeded = mode == "Payment" || new && !dps && !renew
    fun day(row: PostedTransaction) = Instant.ofEpochMilli(row.entry.occurredAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    val earliest = old?.start ?: from
    // Clear previous results as soon as any input changes. A stale transfer cannot be submitted.
    val matching by key(data, account, payment, money, fundingNeeded, earliest) {
        produceState<List<PostedTransaction>?>(null) {
            value = if (!fundingNeeded || money == null || money <= Bdt.ZERO) emptyList()
            else withContext(Dispatchers.Default) {
                data.history.filter {
                    it.entry.kind == TransactionKind.TRANSFER && it.entry.accountId == payment &&
                        it.entry.destinationAccountId == account && it.entry.amount == money &&
                        it.entry.id !in data.linkedTransfers && day(it) >= earliest
                }
            }
        }
    }
    val matches = matching.orEmpty()
    val existing = if (funding == DepositOperation.LINK) matches.find { it.entry.id == match } else null
    val eventDay = existing?.let { day(it) } ?: from
    val valid = when {
        reverse -> true
        new -> terms != null && (!renew || record!!.outstanding <= terms.total) && (dps && !renew || from <= today)
        else -> money != null && fee != null && fee >= Bdt.ZERO && from <= today && eventDay >= old!!.start &&
            (mode == "Close" || money > Bdt.ZERO) && when (mode) {
                "Payment" -> money <= old!!.total - record!!.paid && (dps || money == old.total)
                "Settlement" -> money < record!!.outstanding
                "Close" -> money == record!!.outstanding
                else -> true
            }
    } && (!fundingNeeded || when (funding) {
        DepositOperation.IMPORT -> confirmed
        DepositOperation.LINK -> existing != null && (!new || eventDay >= from)
        else -> true
    })
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (reverse) "Reverse entry" else mode) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (reverse) Text("This removes the payment and any postings made by this entry. A linked pre-existing transfer stays in your ledger. Record the corrected entry afterward.")
                else {
                    if (new) {
                        WealthField("Institution", bank, false) { bank = it }
                        if (!renew) WealthOptions("Deposit account", free.map { it.account.id to (it.account.name + " · " + it.balance.displayAmount()) }, account) {
                            account = it; confirmed = false
                        }
                        WealthOptions("Payment account", payments.map { it.account.id to it.account.name }, payment) { payment = it }
                        if (renew) Text("Carry forward " + record!!.outstanding.displayAmount() + " without posting another transfer.")
                    }
                    OutlinedButton({ picker = "start" }, Modifier.fillMaxWidth()) { Text((if (new) "Start · " else "Date · ") + from.format(displayFormats.date)) }
                    if (mode == "Close") Text("Return principal · " + record!!.outstanding.displayAmount())
                    else if (!(renew && !dps)) WealthField(when {
                        new && dps -> "Monthly installment (BDT)"
                        new -> "Principal (BDT)"
                        mode == "Interest" -> "Gross interest received (BDT)"
                        else -> "Amount (BDT)"
                    }, amount) { amount = it; confirmed = false }
                    if (new) {
                        if (dps) {
                            CountField("Term in months", term) { term = it }
                            CountField("Due day (1–31)", due, 31) { due = it }
                        } else {
                            OutlinedButton({ picker = "end" }, Modifier.fillMaxWidth()) { Text("Maturity · " + LocalDate.ofEpochDay(end)) }
                            val periods = listOf("1" to "Monthly", "3" to "Quarterly", "6" to "Half-yearly", "12" to "Yearly")
                            WealthOptions("Interest payout", listOf("0" to "At maturity") + periods, frequency.toString()) { frequency = it.toInt() }
                            WealthOptions("Compounding", listOf("0" to "Simple") + periods, compounds.toString()) { compounds = it.toInt() }
                        }
                        WealthField("Annual rate (%)", rate) { rate = it }
                        WealthField("Gross maturity quote (optional)", quote) { quote = it }
                        WealthField("Expected tax (BDT)", tax) { tax = it }
                        WealthField("Expected fees (BDT)", fees) { fees = it }
                        WealthField("Signed estimate adjustment", adjustment, false) { adjustment = it }
                        FilterChip(auto, { auto = !auto }, { Text("Prefer renewal") })
                        WealthField("Notes", notes, false) { notes = it }
                        if (terms != null) Text("Scheduled principal · " + terms.total.displayAmount() + " · " + terms.maturity.format(displayFormats.date))
                        if (dps && !renew) Text("After saving, reconcile historical installments from opening funds or link existing transfers.")
                    } else {
                        if (mode == "Payment") Text("Remaining · " + (old!!.total - record!!.paid).displayAmount() + ". Payments fill the earliest unpaid dates first.")
                        WealthField("Actual fees or withholding (BDT)", fees) { fees = it }
                    }
                    if (fundingNeeded) {
                        WealthOptions("Funding", listOf("PAY" to "New transfer", "IMPORT" to "Opening balance", "LINK" to "Link transfer"), funding.name) {
                            funding = DepositOperation.valueOf(it); confirmed = false
                        }
                        if (funding == DepositOperation.IMPORT) {
                            val opening = data.accounts.rows.find { it.account.id == account }?.account?.opening
                            Text("Opening balance · " + opening?.displayAmount().orEmpty() + ". No new transfer will be posted.")
                            FilterChip(confirmed, { confirmed = !confirmed }, { Text("Already included in opening balance") })
                        }
                        if (matches.isNotEmpty() && funding != DepositOperation.LINK)
                            TextButton({ funding = DepositOperation.LINK }) { Text("Matching transfer found · Link instead") }
                        if (funding == DepositOperation.LINK) {
                            if (matching == null) Text("Checking transfers…")
                            else if (matches.isEmpty()) Text("No matching transfer for these accounts and amount.")
                            WealthOptions("Use original transfer date", matches.map { it.entry.id to
                                (day(it).format(displayFormats.date) + " · " + it.entry.amount.displayAmount() + " · " + (it.description ?: it.entry.id.takeLast(6))) }, match) { match = it }
                        }
                    }
                    if (valid && money != null) {
                        val principalDelta = when {
                            mode == "Settlement" || mode == "Close" -> -money.poisha.toBigInteger()
                            fundingNeeded && funding == DepositOperation.PAY -> money.poisha.toBigInteger()
                            else -> java.math.BigInteger.ZERO
                        }
                        val income = if (mode == "Interest") money.poisha.toBigInteger() else java.math.BigInteger.ZERO
                        val charges = if (new) java.math.BigInteger.ZERO else fee!!.poisha.toBigInteger()
                        if (principalDelta.signum() != 0 || income.signum() != 0 || charges.signum() != 0) {
                            HorizontalDivider()
                            Text("After saving", style = MaterialTheme.typography.titleMedium)
                            data.accounts.rows.filter { it.account.id == account || it.account.id == payment }.forEach { row ->
                                val delta = if (row.account.id == account) principalDelta else income - charges - principalDelta
                                val projected = row.balance.poisha.toBigInteger() + delta
                                Text(row.account.name + " → " + displayPoisha(projected))
                                if (projected.signum() < 0) Text("Negative balance", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    if (!valid) Text("Check the accounts, dates, funding and amounts.", style = MaterialTheme.typography.bodySmall)
                }
                if (error) Text("Couldn’t save. Check available funds, payment dates and existing links.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            com.shawkikjoha.finora.ui.components.FormConfirmation(reverse, textOnly = true, enabled = valid && !busy, modifier = Modifier.testTag("deposit-save"), onClick = {
                val op = when (mode) {
                    "Interest" -> DepositOperation.INTEREST
                    "Settlement" -> DepositOperation.SETTLE
                    "Close" -> DepositOperation.CLOSE
                    else -> funding
                }
                val event = if (reverse || new && !fundingNeeded) null else
                    DepositEvent("event-" + id, op, eventDay, money!!, if (new) Bdt.ZERO else fee!!, existing)
                submit {
                    when {
                        reverse -> repo.reverse(old!!.id, mode.removePrefix("Reverse-"))
                        new -> repo.open(terms!!, event)
                        else -> repo.post(old!!.id, event!!)
                    }
                }
            }) { Text(if (reverse) "Reverse" else "Save") }
        },
        dismissButton = { TextButton(close, enabled = !busy) { Text("Cancel") } },
    )
    picker?.let { field ->
        DayPicker(if (field == "start") from else LocalDate.ofEpochDay(end), { picker = null }) {
            if (field == "start") start = it.toEpochDay() else end = it.toEpochDay()
            picker = null
        }
    }
}
