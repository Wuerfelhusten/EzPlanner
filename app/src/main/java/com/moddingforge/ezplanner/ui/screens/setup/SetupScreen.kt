package com.moddingforge.ezplanner.ui.screens.setup

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.SetupChoices
import com.moddingforge.ezplanner.data.db.Overdraft
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.ui.components.BottomActionButton
import com.moddingforge.ezplanner.ui.components.DateField
import com.moddingforge.ezplanner.ui.components.MoneyField
import com.moddingforge.ezplanner.ui.components.OverdraftChoice
import com.moddingforge.ezplanner.domain.Formats
import com.moddingforge.ezplanner.ui.screens.settings.CurrencyField
import java.time.LocalDate

private enum class Step(@StringRes val title: Int, @StringRes val text: Int) {
    BALANCE(R.string.setup_balance_title, R.string.setup_balance_text),
    SALARY(R.string.setup_salary_title, R.string.setup_salary_text),
    BUDGET(R.string.setup_budget_title, R.string.setup_budget_text),
    OVERDRAFT(R.string.setup_overdraft_title, R.string.setup_overdraft_text),
    /** No question: how the app is used from here on. */
    TIPS(R.string.setup_tips_title, R.string.setup_tips_text),
}

/**
 * First start, to make getting into the app easier. Every question can stay empty, and nothing is
 * stored before the end. [onFinish] gets null if the setup was skipped.
 */
@Composable
fun SetupScreen(onFinish: (SetupChoices?) -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val step = Step.entries[index]
    val last = index == Step.entries.lastIndex
    var salary by rememberSaveable { mutableStateOf("") }
    var payday by rememberSaveable { mutableStateOf(LocalDate.now().plusMonths(1).withDayOfMonth(1)) }
    val salaryTitle = stringResource(R.string.setup_salary_order)
    var balance by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf(Formats.baseCurrency) }
    var budget by rememberSaveable { mutableStateOf("") }
    var overdraft by rememberSaveable { mutableStateOf(Overdraft.ASK) }
    BackHandler(index > 0) { index-- }

    fun cents(input: String) = if (input.isBlank()) 0L else Money.parse(input, currency)
    val valid = when (step) {
        Step.BALANCE -> cents(balance) != null
        Step.SALARY -> (cents(salary) ?: -1) >= 0
        Step.BUDGET -> (cents(budget) ?: -1) >= 0
        Step.OVERDRAFT, Step.TIPS -> true
    }
    fun next() {
        when {
            !valid -> Unit
            !last -> index++
            else -> onFinish(SetupChoices(currency, cents(balance) ?: 0, cents(salary) ?: 0, salaryTitle, payday, cents(budget) ?: 0, overdraft))
        }
    }

    Scaffold(
        bottomBar = {
            BottomActionButton(stringResource(if (!last) R.string.setup_next else R.string.setup_finish), onClick = ::next)
        },
    ) { padding ->
        Column(
            Modifier
                .padding(bottom = padding.calculateBottomPadding())
                .statusBarsPadding()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (index > 0) {
                    IconButton(onClick = { index-- }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) }
                } else {
                    Text(
                        stringResource(R.string.setup_welcome),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!last) TextButton(onClick = { onFinish(null) }) { Text(stringResource(R.string.setup_skip)) }
            }
            LinearProgressIndicator(progress = { (index + 1f) / Step.entries.size }, modifier = Modifier.fillMaxWidth())
            Text(
                stringResource(step.title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(top = 12.dp),
            )
            Text(
                stringResource(step.text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (step) {
                Step.BALANCE -> {
                    MoneyField(balance, { balance = it }, stringResource(R.string.setup_balance_field), allowNegative = true, currency = currency)
                    CurrencyField(currency, enabled = true, label = stringResource(R.string.region_account_currency)) { currency = it }
                    Text(
                        stringResource(R.string.setup_backup_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Step.SALARY -> {
                    MoneyField(salary, { salary = it }, stringResource(R.string.setup_salary_field), currency = currency)
                    DateField(payday, { payday = it }, stringResource(R.string.setup_salary_date))
                }
                Step.BUDGET -> MoneyField(budget, { budget = it }, stringResource(R.string.settings_budget_per_month), currency = currency)
                Step.OVERDRAFT -> OverdraftChoice(stringResource(R.string.overdraft_title), overdraft) { overdraft = it }
                Step.TIPS -> {
                    Tip(Icons.Default.Add, R.string.nav_book, R.string.setup_tip_book)
                    Tip(Icons.Default.Repeat, R.string.nav_orders, R.string.setup_tip_orders)
                    Tip(Icons.Default.Savings, R.string.overview_savings_title, R.string.setup_tip_pots)
                    Tip(Icons.Default.PieChart, R.string.nav_analytics, R.string.setup_tip_analytics)
                }
            }
        }
    }
}

@Composable
private fun Tip(icon: ImageVector, @StringRes title: Int, @StringRes text: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
