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
import com.shawkikjoha.finora.data.repository.RoomDebtRepository
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.accounts.DebtMode.*
import com.shawkikjoha.finora.ui.components.DayPicker
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun String.optionalMoney() = if (isBlank()) Bdt.ZERO else Bdt.parseOrNull(this)

@Composable
internal fun DebtForm(
    mode: DebtMode, direction: LoanDirection, old: Debt?, data: FinanceOverview, repo: RoomDebtRepository,
    busy: Boolean, error: String?, close: () -> Unit, submit: (suspend () -> Unit) -> Unit,
) {
    val today = LocalDate.now()
    val new = mode == NEW
    val editing = mode == EDIT
    val paying = mode in listOf(EDIT, PAY, SETTLE, NEXT, WRITE_OFF)
    val writeOff = mode == WRITE_OFF
    val next = old?.next?.takeIf { mode == NEXT }
    val last = old?.history?.lastOrNull()
    val prior = if (editing) old!!.history.dropLast(1).lastOrNull() else last
    val corrected = last?.takeIf { editing }
    val initial = rememberSaveable { last?.id.orEmpty() }
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val active = data.accounts.rows.filter { !it.account.archived && it.account.type != AccountType.DEPOSIT }
    var account by rememberSaveable { mutableStateOf(corrected?.account ?: old?.terms?.account ?: active.singleOrNull()?.account?.id) }
    var party by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf(if (mode == NOTES) old!!.terms.notes else corrected?.note.orEmpty()) }
    var funded by rememberSaveable { mutableStateOf(false) }
    var principal by rememberSaveable { mutableStateOf(when (mode) {
        EDIT -> corrected?.principal?.decimal().orEmpty()
        NEXT -> next?.left?.decimal().orEmpty()
        SETTLE, WRITE_OFF -> old!!.remaining.decimal()
        else -> ""
    }) }
    var outstanding by rememberSaveable { mutableStateOf("") }
    var interest by rememberSaveable { mutableStateOf((corrected?.interest ?: next?.interest)?.decimal().orEmpty()) }
    var fee by rememberSaveable { mutableStateOf((corrected?.fee ?: next?.fee)?.decimal().orEmpty()) }
    var method by rememberSaveable { mutableStateOf(LoanMethod.PERSONAL) }
    var frequency by rememberSaveable { mutableStateOf(LoanFrequency.MONTHLY) }
    var count by rememberSaveable { mutableStateOf("12") }
    var rate by rememberSaveable { mutableStateOf("") }
    var manual by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableLongStateOf((corrected?.day ?: today).toEpochDay()) }
    var dueDay by rememberSaveable { mutableLongStateOf(today.plusMonths(1).toEpochDay()) }
    var dueSet by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    val day = if (new && funded) today else LocalDate.ofEpochDay(date)
    val due = LocalDate.ofEpochDay(dueDay)
    val formal = method != LoanMethod.PERSONAL
    val manualPlan = method == LoanMethod.MANUAL
    val amount = principal.optionalMoney()
    val opening = if (!funded && outstanding.isNotBlank()) Bdt.parseOrNull(outstanding) else amount
    val annual = if (method in listOf(LoanMethod.PERSONAL, LoanMethod.FREE)) BigDecimal.ZERO
        else metalNumber(rate.ifBlank { "0" })
    val fees = if (writeOff || new && (!formal || manualPlan)) Bdt.ZERO else fee.optionalMoney()
    val periods = count.wholeWithin(1200)
    val plan by key(method, opening, due, periods, frequency, annual, fees, manual) {
        produceState<List<LoanDue>?>(if (formal) null else emptyList()) {
            if (formal) value = withContext(Dispatchers.Default) {
                runCatching {
                    if (manualPlan) parseLoanSchedule(manual)
                    else loanSchedule(opening!!, due, periods!!, frequency, method, annual!!, fees!!)
                }.getOrNull()
            }
        }
    }
    val terms = if (!new) null else runCatching {
        val rows = requireNotNull(plan)
        DebtTerms(id, party.trim(), direction, amount!!, opening!!, day,
            if (formal) rows.last().date else due.takeIf { dueSet }, account, funded,
            notes.trim(), method, frequency, annual!!, rows)
    }.getOrNull()
    val payment = if (!paying) null else runCatching {
        DebtPayment(id, day, amount!!, if (writeOff) Bdt.ZERO else interest.optionalMoney()!!,
            fees!!, account.takeUnless { writeOff }, notes.trim(), writeOff, next?.number ?: corrected?.takeIf { amount == it.principal }?.installment)
    }.getOrNull()
    val reverse = mode == REVERSE
    val sourceId = if (reverse) last?.account ?: old?.terms?.account else account
    val source = data.accounts.rows.find { it.account.id == sourceId }
    val needsAccount = new && funded || paying && !writeOff
    val delta = when {
        new -> terms?.cash
        paying -> payment?.cash(direction)
        reverse -> Bdt.ZERO - (last?.cash(direction) ?: old!!.terms.cash)
        else -> Bdt.ZERO
    }
    val previousAccount = corrected?.account?.let { id -> data.accounts.rows.find { it.account.id == id } }
    val undo = corrected?.cash(direction) ?: Bdt.ZERO
    val same = previousAccount?.account?.id == sourceId
    val restored = if (previousAccount == null || same) null else runCatching { previousAccount.balance - undo }.getOrNull()
    val after = if (source == null || delta == null) null else runCatching {
        val value = source.balance.poisha.toBigInteger() + delta.poisha.toBigInteger() -
            (if (same) undo.poisha.toBigInteger() else java.math.BigInteger.ZERO)
        check(value.bitLength() <= 63)
        Bdt(value.toLong())
    }.getOrNull()
    val remaining = when {
        new -> terms?.opening
        reverse && last == null -> Bdt.ZERO
        reverse -> old!!.remaining + last!!.principal
        paying && payment != null -> old!!.remaining + (corrected?.principal ?: Bdt.ZERO) - payment.principal
        else -> old?.remaining
    }
    val held = data.reservations.filter { it.accountId == sourceId }.sumOf { it.amount.poisha.toBigInteger() }
    val problem = when {
        editing && corrected?.account == null -> "Reopen the record to refresh this payment."
        editing && previousAccount != null && !same && restored == null -> "Check the original account balance."
        initial != last?.id.orEmpty() -> "The history changed. Reopen this record."
        new && party.trim().length !in 1..80 -> "Enter a person or institution, up to 80 characters."
        (new || paying) && day > today -> "Select today or an earlier date."
        new && (opening == null || amount == null || opening <= Bdt.ZERO || opening > amount) ->
            "Opening principal must be positive and no higher than original principal."
        new && !formal && dueSet && due < day -> "The due date precedes the issue date."
        needsAccount && active.none { it.account.id == account } -> "Choose an active payment account."
        needsAccount && source != null && day < source.account.openedOn -> "This account was not open on that date."
        new && terms == null && manualPlan -> "Use increasing dates after issue. Principal amounts must sum to the opening balance."
        new && terms == null -> "Check the first due date, term, rate and fees. Installments must start after issue."
        paying && day < (prior?.day ?: old!!.terms.issue) -> "Choose a date on or after the most recent entry."
        writeOff && notes.isBlank() -> "Give a reason for this write-off."
        paying && payment == null -> "Enter a positive total with nonnegative amounts and up to two decimal places."
        paying && remaining!! < Bdt.ZERO -> "Principal exceeds the outstanding balance."
        reverse && last == null && !old!!.managed -> "This historical record cannot be removed."
        delta != null && delta != Bdt.ZERO && after == null -> "Check the account balance or amount."
        delta != null && delta < Bdt.ZERO && held.signum() > 0 && after!!.poisha.toBigInteger() < held ->
            "Release or move reserved savings first."
        else -> null
    }
    AlertDialog(onDismissRequest = close,
        title = { Text(if (new) direction.title else mode.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (new) {
                    WealthField("Person or institution", party, false) { party = it }
                    WealthOptions("Opening", listOf("false" to "Existing balance", "true" to
                        if (direction == LoanDirection.LENT) "Lend today" else "Borrow today"), funded.toString()) {
                        funded = it.toBoolean()
                    }
                    WealthField("Original principal (৳)", principal) { principal = it }
                    if (!funded) {
                        WealthField("Outstanding now (blank = original)", outstanding) { outstanding = it }
                        OutlinedButton({ picker = "date" }, Modifier.fillMaxWidth()) { Text("Issued · ${day.format(displayFormats.date)}") }
                    }
                    WealthOptions("Schedule", LoanMethod.entries.map { it.name to it.label }, method.name) {
                        method = LoanMethod.valueOf(it)
                    }
                    if (!formal) {
                        OutlinedButton({ picker = "due" }, Modifier.fillMaxWidth()) { Text(if (dueSet) "Due · ${due.format(displayFormats.date)}" else "Add due date") }
                        if (dueSet) TextButton({ dueSet = false }) { Text("Clear due date") }
                    } else {
                        WealthOptions("Frequency", LoanFrequency.entries.map { it.name to it.label }, frequency.name) {
                            frequency = LoanFrequency.valueOf(it)
                        }
                        if (method != LoanMethod.FREE) WealthField("Annual rate (%)", rate) { rate = it }
                        if (manualPlan) {
                            Text("One line per installment. Enter date, principal, interest and fee in taka. Example\n2030-01-31 1000 50 10")
                            OutlinedTextField(manual, { if (it.length <= 100000) manual = it }, Modifier.fillMaxWidth(),
                                minLines = 3, maxLines = 7, label = { Text("Lender schedule") })
                        } else {
                            CountField("Installments (1–1200)", count) { count = it }
                            OutlinedButton({ picker = "due" }, Modifier.fillMaxWidth()) { Text("First due · ${due.format(displayFormats.date)}") }
                            WealthField("Estimated fee per installment (৳)", fee) { fee = it }
                        }
                        terms?.schedule?.let {
                            Text("${it.size} installments through ${it.last().date.format(displayFormats.date)} · first estimate ${it.first().total.displayAmount()}")
                            Text("Only confirmed payments affect cash.")
                        }
                    }
                }
                if (paying) {
                    Text("${old!!.terms.party} · outstanding ${old.remaining.displayAmount()}")
                    OutlinedButton({ picker = "date" }, Modifier.fillMaxWidth()) { Text("Date · ${day.format(displayFormats.date)}") }
                    if (mode == NEXT || mode == SETTLE) Text("Principal · ${amount?.displayAmount()}")
                    else WealthField("Principal (৳)", principal) { principal = it }
                    if (!writeOff) {
                        WealthField("Interest (৳)", interest) { interest = it }
                        WealthField("Fees paid (৳)", fee) { fee = it }
                    }
                }
                if (needsAccount || new) {
                    val options = active.map { it.account.id to it.account.name }
                    WealthOptions("Payment account", if (needsAccount) options else listOf("" to "Choose later") + options,
                        account.orEmpty()) { account = it.ifEmpty { null } }
                }
                if (new || paying || mode == NOTES) WealthField(if (writeOff) "Reason" else "Notes", notes, false) { notes = it }
                if (reverse) Text(if (last == null) "Remove the original record for ${old!!.terms.party}?"
                    else "Reverse the entry from ${last.day}? Principal ${last.principal.displayAmount()}, interest ${last.interest.displayAmount()}, fees ${last.fee.displayAmount()}.")
                if (mode == ARCHIVE || mode == RESTORE) Text("${mode.label} ${old!!.terms.party}? History stays available.")
                if (remaining != null && remaining >= Bdt.ZERO) Text("Remaining principal · ${remaining.displayAmount()}")
                if (restored != null && previousAccount != null) {
                    Text("${previousAccount.account.name} · ${previousAccount.balance.displayAmount()} → ${restored.displayAmount()}")
                }
                if (!editing && delta == Bdt.ZERO) Text("No net cash change")
                else if (source != null && after != null) {
                    Text("${source.account.name} · ${source.balance.displayAmount()} → ${after.displayAmount()}")
                    if (after < Bdt.ZERO) Text("Negative balance", color = MaterialTheme.colorScheme.error)
                }
                (problem ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            com.shawkikjoha.finora.ui.components.FormConfirmation(reverse, enabled = !busy && problem == null, modifier = Modifier.testTag("save-debt"), onClick = {
                submit {
                    when (mode) {
                        NEW -> repo.open(terms!!)
                        PAY, SETTLE, WRITE_OFF, NEXT -> repo.pay(old!!, payment!!)
                        EDIT -> repo.correct(old!!, payment!!)
                        REVERSE -> repo.reverse(old!!)
                        NOTES -> repo.update(old!!, notes, old.archived)
                        ARCHIVE, RESTORE -> repo.update(old!!, old.terms.notes, mode == ARCHIVE)
                    }
                }
            }) { Text(if (busy) "Saving…" else if (reverse || writeOff) "Confirm" else "Save") }
        },
        dismissButton = { TextButton(close, enabled = !busy) { Text("Cancel") } })
    picker?.let { field ->
        DayPicker(if (field == "date") day else due, { picker = null }) {
            if (field == "date") date = it.toEpochDay() else { dueDay = it.toEpochDay(); dueSet = true }
            picker = null
        }
    }
}
