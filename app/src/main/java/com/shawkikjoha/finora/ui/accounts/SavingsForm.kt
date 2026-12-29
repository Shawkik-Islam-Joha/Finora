package com.shawkikjoha.finora.ui.accounts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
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
            "target" -> "Monthly net target"
            "profile" -> "Savings details"
            "release" -> "Release goal funds"
            else -> "Project savings"
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (mode) {
                    "profile" -> {
                        Field("Institution", institution, KeyboardType.Text) { if (it.length <= 80) institution = it }
                        Field("Nickname", nickname, KeyboardType.Text) { if (it.length <= 60) nickname = it }
                        Field("Last four digits", digits, KeyboardType.Number) { if (it.length <= 4) digits = it }
                        Field("Annual rate (%)", rate) { rate = it }
                        Text("Optional details only. No interest is posted.")
                    }
                    "target" -> {
                        Field("Target (BDT)", amount) { amount = it }
                        Text("Measured against deposits minus withdrawals. Clear the field to remove the target.")
                    }
                    "release" -> {
                        holds.forEach { row ->
                            FilterChip(row.goalId == goal, { goal = row.goalId },
                                label = { Text(row.name + " · " + row.amount.format()) })
                        }
                        Field("Release (BDT)", amount) { amount = it }
                        Text("This reduces the goal reservation. No money moves between accounts.")
                        if (valid && hold != null && value != null) Text("Still reserved · " + (hold.amount - value).format())
                    }
                    else -> {
                        Field("Starting savings (BDT)", principal) { principal = it }
                        Field("Monthly deposit (BDT)", amount) { amount = it }
                        Field("Annual rate (%)", rate) { rate = it }
                        Field("Months (1–1200)", months, KeyboardType.Number) { months = it }
                        val result by produceState<Bdt?>(null, principal, amount, rate, months) {
                            this.value = null
                            val start = Bdt.parseOrNull(principal) ?: return@produceState
                            val contribution = if (amount.isBlank()) Bdt.ZERO else Bdt.parseOrNull(amount) ?: return@produceState
                            val percent = rate.savingsRate() ?: return@produceState
                            val term = months.latinDigits().toIntOrNull() ?: return@produceState
                            this.value = withContext(Dispatchers.Default) {
                                try { projectSavings(start, contribution, percent, term) }
                                catch (_: ArithmeticException) { null }
                                catch (_: IllegalArgumentException) { null }
                            }
                        }
                        Text(result?.let { "Estimated balance · " + it.format() } ?: "Check amounts, rate and term.",
                            style = MaterialTheme.typography.titleMedium)
                        Text("Monthly compounding with deposits at month end. This estimate leaves balances unchanged.")
                    }
                }
                if (!valid) Text(when (mode) {
                    "profile" -> "Enter four digits and a nonnegative rate or leave them blank."
                    "target" -> "Use a positive amount with up to two decimal places."
                    else -> "Enter a positive amount within the selected reservation."
                }, color = MaterialTheme.colorScheme.error)
                if (error) Text("Couldn’t save. Check the latest balance and try again.", color = MaterialTheme.colorScheme.error)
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
            }) { Text(when (mode) { "project" -> "Done"; "release" -> "Release"; else -> "Save" }) }
        },
        dismissButton = { if (mode != "project") TextButton(close, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun Field(label: String, text: String, keyboard: KeyboardType = KeyboardType.Decimal, update: (String) -> Unit) {
    OutlinedTextField(text, { if (it.length <= 80) update(it) }, Modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), label = { Text(label) })
}
