package com.shawkikjoha.finora.ui.budgets

import com.shawkikjoha.finora.ui.theme.displayPoisha
import com.shawkikjoha.finora.ui.theme.displayAmount
import com.shawkikjoha.finora.ui.theme.currencyStyle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.ui.components.AmountLine
import com.shawkikjoha.finora.ui.components.WealthProgress
import java.time.LocalDate

internal fun Rollover.title() = when (this) {
    Rollover.RESET -> "Reset each cycle"
    Rollover.SURPLUS -> "Unused funds only"
    Rollover.DEFICIT -> "Overspending only"
    Rollover.BOTH -> "Both surplus and deficit"
}

@Composable
internal fun RolloverEditor(
    mode: Rollover, cap: String, invalid: Boolean, enabled: Boolean,
    select: (Rollover) -> Unit, change: (String) -> Unit,
) {
    Text("Rollover", style = MaterialTheme.typography.titleMedium)
    Text("Choose what this budget receives from the previous cycle. A gap resets the balance.",
        style = MaterialTheme.typography.bodyMedium)
    Column(Modifier.selectableGroup()) {
        Rollover.entries.forEach { option ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("rollover-" + option.name)
                .selectable(mode == option, enabled, Role.RadioButton) { select(option) },
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(mode == option, null, enabled = enabled)
                Text(option.title(), Modifier.padding(start = 10.dp))
            }
        }
    }
    if (mode != Rollover.RESET) {
        OutlinedTextField(cap, change, Modifier.fillMaxWidth().testTag("rollover-cap"),
            enabled = enabled, label = { Text("Rollover cap (${currencyStyle.mark}, optional)") },
            isError = invalid, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            supportingText = {
                Text(if (invalid) "Enter a positive amount or leave blank."
                    else "Maximum carried in either direction. Blank means unlimited.")
            })
    }
}

@Composable
internal fun PaceCard(progress: BudgetProgress, today: LocalDate) {
    val pace = BudgetTracking(progress, today)
    val ink = MaterialTheme.colorScheme.onSurface
    val mode = progress.plan.rollover
    Card(Modifier.fillMaxWidth().testTag("budget-pace")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (mode.mode != Rollover.RESET) {
                Text("Rollover · " + mode.mode.title(), style = MaterialTheme.typography.titleSmall)
                mode.cap?.let { AmountLine("Cap", it.displayAmount(), ink) }
                if (!progress.adjacent) Text("No adjoining budget. This cycle starts fresh.")
                else if (pace.elapsed == 0L) Text("Rollover will apply when this cycle starts.")
                HorizontalDivider()
            }
            when {
                pace.elapsed == 0L -> Text("Daily tracking begins on " + progress.plan.period.start + ".")
                pace.left == 0L -> {
                    Text("Completed cycle · ${pace.days} days", style = MaterialTheme.typography.titleMedium)
                    AmountLine("Average per day", displayPoisha(requireNotNull(pace.average)), ink)
                }
                else -> {
                    Text("Spending pace", style = MaterialTheme.typography.titleMedium)
                    val time = pace.elapsed.toDouble() / pace.days
                    val dayLabel = "Day ${pace.elapsed} of ${pace.days} · ${pace.left} " +
                        (if (pace.left == 1L) "day" else "days") + " left including today"
                    Text(dayLabel, style = MaterialTheme.typography.bodyMedium)
                    WealthProgress(dayLabel, time)
                    Text(when {
                        pace.abovePace -> "Spending exceeds the pace for this cycle."
                        progress.limit.signum() == 0 -> "No spending allowance yet."
                        else -> "Spending is within pace."
                    }, color = if (pace.abovePace) MaterialTheme.colorScheme.error else ink)
                    AmountLine("Daily allowance", displayPoisha(requireNotNull(pace.dailyAllowance)), ink, emphasized = true)
                    AmountLine("Average per day", displayPoisha(requireNotNull(pace.average)), ink)
                    AmountLine("Projected spending", displayPoisha(requireNotNull(pace.projected)), ink)
                    val excess = requireNotNull(pace.overage)
                    AmountLine("Projected overage", displayPoisha(excess),
                        if (excess.signum() > 0) MaterialTheme.colorScheme.error else ink)
                    Text("Estimate based on spending through today and the current adjusted limit.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
