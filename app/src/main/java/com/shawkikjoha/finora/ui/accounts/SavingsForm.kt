package com.shawkikjoha.finora.ui.accounts

import com.shawkikjoha.finora.ui.theme.baseCurrency
import com.shawkikjoha.finora.ui.components.ChoiceLabel

import com.shawkikjoha.finora.ui.theme.displayAmount

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.shawkikjoha.finora.R
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.domain.*
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SavingsForm(
    mode: String, target: Bdt?, profile: SavingsProfile, total: Bdt, holds: List<Reservation>,
    busy: Boolean, error: Boolean, close: () -> Unit, setTarget: (Bdt?) -> Unit,
    setProfile: (SavingsProfile) -> Unit, release: (SavingsAllocation) -> Unit,
) {
    var institution by rememberSaveable { mutableStateOf(profile.institution) }
    var nickname by rememberSaveable { mutableStateOf(profile.nickname) }
    var digits by rememberSaveable { mutableStateOf(profile.lastFour) }
    var rate by rememberSaveable { mutableStateOf(if (mode == "project") "0" else profile.rate) }
    var amount by rememberSaveable { mutableStateOf(if (mode == "release") "" else target?.decimal().orEmpty()) }
    var principal by rememberSaveable { mutableStateOf(total.decimal()) }
    var months by rememberSaveable { mutableStateOf("12") }
    var goal by rememberSaveable { mutableStateOf(holds.firstOrNull()?.goalId) }
    val requestId = rememberSaveable { UUID.randomUUID().toString() }
    val hold = holds.find { it.goalId == goal }
    val value = Bdt.parseOrNull(amount)
    val draft = SavingsProfile(institution, nickname, digits, rate)
    val valid = when (mode) {
        "target" -> amount.isBlank() || (value != null && value > Bdt.ZERO)
        "profile" -> draft.valid
        "release" -> hold != null && value != null && value > Bdt.ZERO && value <= hold.amount
        else -> true
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(when (mode) {
            "target" -> stringResource(R.string.sv_monthly_net_target)
            "profile" -> stringResource(R.string.sv_savings_details)
            "release" -> stringResource(R.string.sv_release_goal_funds)
            else -> stringResource(R.string.sv_project_savings)
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (mode) {
                    "profile" -> {
                        Field(stringResource(R.string.sv_institution), institution, KeyboardType.Text) { if (it.length <= 80) institution = it }
                        Field(stringResource(R.string.sv_nickname), nickname, KeyboardType.Text) { if (it.length <= 60) nickname = it }
                        Field(stringResource(R.string.sv_last_four_digits), digits, KeyboardType.Number) { if (it.length <= 4) digits = it }
                        Field(stringResource(R.string.sv_annual_rate), rate) { rate = it }
                        Text(stringResource(R.string.sv_optional_details_only_no_interest))
                    }
                    "target" -> {
                        Field(stringResource(R.string.sv_target_bdt), amount) { amount = it }
                        Text(stringResource(R.string.sv_target_help))
                    }
                    "release" -> {
                        holds.forEach { row ->
                            FilterChip(row.goalId == goal, { goal = row.goalId },
                                label = { ChoiceLabel(row.name + " · " + row.amount.displayAmount()) }, modifier = Modifier.fillMaxWidth())
                        }
                        Field(stringResource(R.string.sv_release_bdt), amount) { amount = it }
                        Text(stringResource(R.string.sv_release_help))
                        if (valid && hold != null && value != null) Text(stringResource(R.string.sv_still_reserved) + (hold.amount - value).displayAmount())
                    }
                    else -> {
                        Field(stringResource(R.string.sv_starting_savings_bdt), principal) { principal = it }
                        Field(stringResource(R.string.sv_monthly_deposit_bdt), amount) { amount = it }
                        Field(stringResource(R.string.sv_annual_rate), rate) { rate = it }
                        CountField(stringResource(R.string.sv_months_1_1200), months) { months = it }
                        val result by produceState<Bdt?>(null, principal, amount, rate, months) {
                            this.value = null
                            val start = Bdt.parseOrNull(principal) ?: return@produceState
                            val contribution = if (amount.isBlank()) Bdt.ZERO else Bdt.parseOrNull(amount) ?: return@produceState
                            val percent = rate.savingsRate() ?: return@produceState
                            val term = months.wholeWithin(1200) ?: return@produceState
                            this.value = withContext(Dispatchers.Default) {
                                try { projectSavings(start, contribution, percent, term) }
                                catch (_: ArithmeticException) { null }
                                catch (_: IllegalArgumentException) { null }
                            }
                        }
                        Text(result?.let { stringResource(R.string.sv_estimated_balance) + it.displayAmount() } ?: stringResource(R.string.sv_check_amounts_rate_and_term),
                            style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.sv_projection_note))
                    }
                }
                if (!valid) Text(when (mode) {
                    "profile" -> stringResource(R.string.sv_invalid_profile)
                    "target" -> stringResource(R.string.sv_invalid_target)
                    else -> stringResource(R.string.sv_invalid_release)
                }, color = MaterialTheme.colorScheme.error)
                if (error) Text(stringResource(R.string.sv_save_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !busy, onClick = {
                when (mode) {
                    "target" -> setTarget(value)
                    "profile" -> setProfile(draft)
                    "release" -> if (hold != null && value != null) release(
                        SavingsAllocation(requestId, hold.goalId, hold.accountId, Bdt.ZERO - value))
                    else -> close()
                }
            }) { Text(when (mode) { "project" -> stringResource(R.string.sv_done); "release" -> stringResource(R.string.sv_release); else -> stringResource(R.string.sv_save) }) }
        },
        dismissButton = { if (mode != "project") TextButton(close, enabled = !busy) { Text(stringResource(R.string.sv_cancel)) } },
    )
}

@Composable
private fun Field(label: String, text: String, keyboard: KeyboardType = KeyboardType.Decimal, update: (String) -> Unit) {
    OutlinedTextField(text, { if (it.length <= 80) update(it) }, Modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), label = { Text(label.replace("BDT", baseCurrency.name)) })
}
