package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.baseCurrency
import com.shawkikjoha.finora.ui.components.ChoiceLabel

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.ColorPicker
import com.shawkikjoha.finora.ui.components.DayPicker
import java.time.LocalDate
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(values: List<Pair<String, String>>, selected: String?, select: (String) -> Unit) {
    if (values.size > 16) {
        LongChoiceList(values, selected, select)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { (id, name) ->
            FilterChip(selected == id, { select(id) }, { ChoiceLabel(name) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun GoalField(label: Int, text: String, limit: Int, numeric: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(text, { if (it.length <= limit) change(it) }, Modifier.fillMaxWidth().testTag("goal-field-" + label),
        label = { Text(stringResource(label).replace("BDT", baseCurrency.name)) }, singleLine = limit < 500,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text))
}

@Composable
internal fun GoalForm(
    action: GoalAction, record: GoalRecord?, records: List<GoalRecord>, data: FinanceOverview,
    goals: GoalRepository, wealth: WealthRepository, busy: Boolean, error: Boolean, close: () -> Unit,
    submit: (suspend () -> Unit) -> Unit,
) {
    val goal = record?.goal
    val creating = action == GoalAction.NEW
    val editing = creating || action == GoalAction.EDIT
    val adding = action == GoalAction.ADD || creating
    val deduct = action in listOf(GoalAction.MOVE, GoalAction.RELEASE, GoalAction.WITHDRAW)
    val rows = data.accounts.rows.filterNot { it.account.archived }
    val savings = rows.filter { it.account.type == AccountType.SAVINGS && (!deduct || it.account.id in record!!.balances) }
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val event = rememberSaveable { UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf(goal?.name.orEmpty()) }
    var target by rememberSaveable { mutableStateOf(goal?.target?.decimal().orEmpty()) }
    var type by rememberSaveable { mutableStateOf(goal?.type ?: GoalType.CUSTOM) }
    var priority by rememberSaveable { mutableStateOf(goal?.priority ?: Priority.NORMAL) }
    var day by rememberSaveable { mutableStateOf(goal?.deadline?.toEpochDay()) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf(goal?.notes.orEmpty()) }
    var icon by rememberSaveable { mutableStateOf(goal?.icon ?: AccountStyle.SAVINGS.key) }
    var color by rememberSaveable { mutableStateOf(goal?.color) }
    var account by rememberSaveable {
        mutableStateOf(goal?.preferred?.takeIf { id -> savings.any { it.account.id == id } }
            ?: savings.singleOrNull()?.account?.id)
    }
    var amount by rememberSaveable { mutableStateOf("") }
    var transfer by rememberSaveable { mutableStateOf(false) }
    var other by rememberSaveable { mutableStateOf<String?>(null) }
    val active = savings.find { it.account.id == account }
    val candidates = rows.filter { it.account.id != account && it.account.type != AccountType.DEPOSIT }
    val peers = remember(records, goal?.id, action) {
        if (action != GoalAction.MOVE) emptyList() else records.filter {
            it.goal.id != goal?.id && !it.goal.archived && it.goal.status == GoalStatus.ACTIVE
        }.map { it.goal.id to it.goal.name }
    }
    val money = Bdt.parseOrNull(amount)
    val price = Bdt.parseOrNull(target)
    val funded = !creating || amount.isNotBlank()
    val needsAmount = deduct || adding && funded
    val needsAccount = action == GoalAction.WITHDRAW || adding && transfer && needsAmount
    val available = if (deduct) record!!.balances[account] else active?.withdrawable(data.reservations)?.let { Bdt(it.toLong()) }
    val counter = candidates.find { it.account.id == other }
    val valid = (!editing || (name.isNotBlank() && price != null && price > Bdt.ZERO)) &&
        (!needsAmount || (active != null && money != null && money > Bdt.ZERO &&
            (adding && transfer || available != null && money <= available))) &&
        (!needsAccount || counter != null) &&
        (action != GoalAction.MOVE || peers.any { it.first == other })
    val deadline = day?.let(LocalDate::ofEpochDay)
    AlertDialog(
        onDismissRequest = close,
        title = { Text(action.label()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editing) {
                    GoalField(R.string.goal_name, name, 60) { name = it }
                    GoalField(R.string.goal_target, target, 64, true) { target = it }
                    Choices(GoalType.entries.map { it.name to it.label() }, type.name) { type = GoalType.valueOf(it) }
                    Text(stringResource(R.string.goal_priority))
                    Choices(Priority.entries.map { it.name to it.label() }, priority.name) { priority = Priority.valueOf(it) }
                    OutlinedButton({ picker = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.goal_deadline) + (deadline?.let { " · " + it } ?: "")) }
                    if (deadline != null) TextButton({ day = null }) { Text(stringResource(R.string.goal_clear_date)) }
                }
                if (editing || adding || deduct) {
                    Text(stringResource(if (editing) R.string.goal_link else R.string.goal_account))
                    Choices(savings.map { it.account.id to it.account.name }, account) {
                        account = if (editing && account == it) null else it
                        other = null
                    }
                    if (savings.isEmpty()) Text(stringResource(R.string.goal_need_account))
                }
                if (adding || deduct) {
                    if (adding) Choices(listOf("local" to stringResource(R.string.goal_allocate),
                        "cash" to stringResource(R.string.goal_fund)), if (transfer) "cash" else "local") {
                        transfer = it == "cash"
                    }
                    if (available != null) Text(stringResource(if (deduct) R.string.goal_held else R.string.goal_free, available.displayAmount()))
                    GoalField(if (creating) R.string.goal_initial else R.string.goal_amount, amount, 64, true) { amount = it }
                    if (needsAccount || adding && transfer) {
                        Text(stringResource(if (adding) R.string.tx_from else R.string.goal_to))
                        Choices(candidates.map { it.account.id to (it.account.name + " · " + it.balance.displayAmount()) }, other) { other = it }
                        if (candidates.isEmpty()) Text(stringResource(R.string.sv_need_account))
                    }
                    if (action == GoalAction.MOVE) {
                        Text(stringResource(R.string.goal_destination))
                        Choices(peers, other) { other = it }
                        if (peers.isEmpty()) Text(stringResource(R.string.goal_need_peer))
                    }
                    if (action == GoalAction.RELEASE) Text(stringResource(R.string.sv_release_help))
                    if (money != null && money > Bdt.ZERO && active != null) {
                        if (valid) {
                            val after = (record?.saved ?: Bdt.ZERO).poisha.toBigInteger() +
                                (if (deduct) -money.poisha else money.poisha).toBigInteger()
                            Text(stringResource(R.string.goal_after, displayPoisha(after)))
                            if (needsAccount && counter != null) {
                                val delta = (if (adding) money.poisha else -money.poisha).toBigInteger()
                                Text(active.account.name + " → " + displayPoisha(active.balance.poisha.toBigInteger() + delta))
                                Text(counter.account.name + " → " + displayPoisha(counter.balance.poisha.toBigInteger() - delta))
                            }
                        } else if (!transfer && available != null && money > available) Text(stringResource(R.string.goal_too_much))
                    }
                }
                if (editing) {
                    GoalField(R.string.goal_notes, notes, 500) { notes = it }
                    AccountAvatar(iconFor(icon, AccountType.SAVINGS), color)
                    Choices(AccountStyle.entries.map { it.key to stringResource(it.label) }, icon) { icon = it }
                    ColorPicker(color) { color = it }
                } else if (!adding && !deduct) {
                    Text(goal!!.name + " · " + record!!.saved.displayAmount())
                    Text(stringResource(R.string.goal_status_help))
                }
                if (error) Text(stringResource(R.string.sv_save_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !busy, modifier = Modifier.testTag("save-goal"), onClick = {
                val allocation = if (adding && funded) SavingsAllocation(event, goal?.id ?: id, account!!, money!!,
                    if (transfer) Funding.Transfer(other!!) else Funding.OnHand) else null
                submit {
                    when {
                        editing -> goals.save(Goal(goal?.id ?: id, name.trim(), price!!, deadline, type, priority,
                            goal?.status ?: GoalStatus.ACTIVE, false, account, notes.trim().ifEmpty { null }, icon, color), goal, allocation)
                        adding -> wealth.allocate(allocation!!)
                        deduct -> goals.move(event, goal!!.id, account!!, money!!,
                            other.takeIf { action == GoalAction.MOVE }, other.takeIf { action == GoalAction.WITHDRAW })
                        else -> {
                            val original = requireNotNull(goal)
                            val updated = when (action) {
                                GoalAction.PAUSE -> original.copy(status = GoalStatus.PAUSED)
                                GoalAction.COMPLETE -> original.copy(status = GoalStatus.COMPLETE)
                                GoalAction.ARCHIVE -> original.copy(archived = true)
                                GoalAction.RESTORE -> original.copy(archived = false)
                                else -> original.copy(status = GoalStatus.ACTIVE)
                            }
                            goals.save(updated, original)
                        }
                    }
                }
            }) { Text(stringResource(R.string.sv_save)) }
        },
        dismissButton = { TextButton(close, enabled = !busy) { Text(stringResource(R.string.sv_cancel)) } },
    )
    if (picker) DayPicker(deadline ?: LocalDate.now(), { picker = false }) { day = it.toEpochDay(); picker = false }
}

@Composable
internal fun GoalAction.label() = stringResource(when (this) {
    GoalAction.NEW -> R.string.goal_goalaction_new
    GoalAction.EDIT -> R.string.goal_goalaction_edit
    GoalAction.ADD -> R.string.goal_goalaction_add
    GoalAction.RELEASE -> R.string.goal_goalaction_release
    GoalAction.WITHDRAW -> R.string.goal_goalaction_withdraw
    GoalAction.MOVE -> R.string.goal_goalaction_move
    GoalAction.ARCHIVE -> R.string.goal_goalaction_archive
    GoalAction.RESTORE -> R.string.goal_goalaction_restore
    GoalAction.PAUSE -> R.string.goal_goalaction_pause
    GoalAction.RESUME -> R.string.goal_goalaction_resume
    GoalAction.COMPLETE -> R.string.goal_goalaction_complete
    GoalAction.REOPEN -> R.string.goal_goalaction_reopen
})

@Composable
internal fun GoalType.label() = stringResource(when (this) {
    GoalType.EMERGENCY -> R.string.goal_goaltype_emergency
    GoalType.SINKING -> R.string.goal_goaltype_sinking
    GoalType.CUSTOM -> R.string.goal_goaltype_custom
})

@Composable
internal fun Priority.label() = stringResource(when (this) {
    Priority.HIGH -> R.string.goal_priority_high
    Priority.NORMAL -> R.string.goal_priority_normal
    Priority.LOW -> R.string.goal_priority_low
})

@Composable
internal fun GoalStatus.label() = stringResource(when (this) {
    GoalStatus.ACTIVE -> R.string.goal_goalstatus_active
    GoalStatus.PAUSED -> R.string.goal_goalstatus_paused
    GoalStatus.COMPLETE -> R.string.goal_goalstatus_complete
})
