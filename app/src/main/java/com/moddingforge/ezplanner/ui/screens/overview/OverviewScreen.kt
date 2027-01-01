package com.moddingforge.ezplanner.ui.screens.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.OverviewBlock
import com.moddingforge.ezplanner.data.Settings
import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind

import com.moddingforge.ezplanner.domain.BudgetDebt
import com.moddingforge.ezplanner.domain.BudgetState
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.MonthSummaryCalculator
import com.moddingforge.ezplanner.domain.Schedule
import com.moddingforge.ezplanner.domain.YearReview
import com.moddingforge.ezplanner.ui.screens.review.YearReviewCard
import kotlinx.coroutines.launch
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.components.AmountRow
import com.moddingforge.ezplanner.domain.Depot
import com.moddingforge.ezplanner.ui.components.BudgetBar
import com.moddingforge.ezplanner.ui.components.DepotCard
import com.moddingforge.ezplanner.ui.components.HSpace
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.monthName
import com.moddingforge.ezplanner.ui.screens.booking.SetBalanceDialog
import com.moddingforge.ezplanner.ui.subtitle
import com.moddingforge.ezplanner.ui.theme.Ez
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(nav: NavController) {
    val repo = LocalRepository.current
    val balance by repo.accountBalance.collectAsStateWithLifecycle(0L)
    val accountBalances by repo.accountBalances.collectAsStateWithLifecycle(emptyMap())
    val allAccounts by repo.accounts.collectAsStateWithLifecycle(emptyList())
    val transactions by repo.transactions.collectAsStateWithLifecycle(emptyList())
    val pots by repo.pots.collectAsStateWithLifecycle(emptyList())
    val potBalances by repo.potBalances.collectAsStateWithLifecycle(emptyMap())
    val types by repo.expenseTypes.collectAsStateWithLifecycle(emptyList())
    val settings by repo.settings.collectAsStateWithLifecycle(Settings())
    val orders by repo.standingOrders.collectAsStateWithLifecycle(emptyList())
    val positions by repo.positions.collectAsStateWithLifecycle(emptyList())

    // Read again on every return to the app: it may have stayed open over midnight or New Year.
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now()
        onPauseOrDispose {}
    }
    val month = YearMonth.from(today)
    val scope = rememberCoroutineScope()
    val reviewYear = YearReview.latestYear(today)
    val showReview = remember(transactions, types, settings, today) {
        today.monthValue == 1 && settings.reviewDismissed < reviewYear &&
            YearReview.of(reviewYear, transactions, types, emptyList(), settings.budget) != null
    }
    // Expected balance at the end of the month: future-dated bookings + standing orders not yet booked.
    val projected = remember(transactions, orders, month) {
        val end = month.atEndOfMonth()
        Ledger.accountBalance(transactions + Schedule.planned(orders, LocalDate.now(), end), end)
    }
    val summary = remember(transactions, types, month) {
        MonthSummaryCalculator.calculate(month, transactions, types, emptyList())
    }
    val carried = if (settings.budgetDebt) BudgetDebt.carriedInto(transactions, month) else 0L
    val budget = BudgetState(settings.budget.forMonth(month), summary.budgetUsed, settings.warnPercent, carried)
    var balanceDialogFor by remember { mutableStateOf<Long?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }

    // An archived account still shows up while money is on it.
    val accounts = allAccounts.filter { !it.archived || (accountBalances[it.id] ?: 0L) != 0L }
    val activePots = pots.filter { !it.archived }
    val savings = activePots.filter { it.kind == PotKind.SAVINGS }
    val debts = activePots.filter { it.kind == PotKind.DEBT }
    val archived = pots.filter { it.archived }
    val blocks = settings.overviewOrder.filter { it !in settings.overviewHidden && (it != OverviewBlock.DEPOT || settings.depot) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.overview_title)) },
                actions = {
                    IconButton(onClick = { nav.navigate(Routes.ARRANGE) }) {
                        Icon(Icons.Default.ViewAgenda, stringResource(R.string.overview_customize))
                    }
                    IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) {
                        Icon(Icons.Default.Settings, stringResource(R.string.overview_settings))
                    }
                },
            )
        },

    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(blocks.ifEmpty { listOf(null) }, key = { i, block -> if (i == 0) "top" else block?.name.orEmpty() }) { i, block ->
                // The review card appears once the bookings are loaded. As part of the first item it cannot be
                // pushed out of view: the list keeps its first item in place.
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (i == 0 && showReview) {
                        YearReviewCard(
                            reviewYear,
                            onOpen = { nav.navigate(Routes.review(reviewYear)) },
                            onDismiss = { scope.launch { repo.setReviewDismissed(reviewYear) } },
                        )
                    }
                    when (block) {
                        OverviewBlock.ACCOUNTS -> AccountsCard(
                            accounts = accounts,
                            balances = accountBalances,
                            total = balance,
                            projected = projected,
                            month = month,
                            onOpen = { balanceDialogFor = it },
                        )
                        OverviewBlock.BUDGET -> BudgetCard(month, budget, onSetBudget = { nav.navigate(Routes.settings("budget")) })
                        OverviewBlock.SAVINGS -> PotSection(
                            title = stringResource(R.string.overview_savings_title),
                            pots = savings,
                            balances = potBalances,
                            addLabel = stringResource(R.string.overview_savings_add),
                            onAdd = { nav.navigate(Routes.newPot(PotKind.SAVINGS)) },
                            onOpen = { nav.navigate(Routes.pot(it.id)) },
                        )
                        OverviewBlock.DEBTS -> PotSection(
                            title = stringResource(R.string.overview_debts_title),
                            pots = debts,
                            balances = potBalances,
                            addLabel = stringResource(R.string.overview_debts_add),
                            onAdd = { nav.navigate(Routes.newPot(PotKind.DEBT)) },
                            onOpen = { nav.navigate(Routes.pot(it.id)) },
                        )
                        OverviewBlock.DEPOT -> DepotCard(positions, Depot.total(positions)) { nav.navigate(Routes.DEPOT) }
                        null -> Unit
                    }
                }
            }

            if (archived.isNotEmpty()) {
                item {
                    TextButton(onClick = { showArchived = !showArchived }) {
                        Icon(if (showArchived) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                        Text(stringResource(R.string.overview_archived_pots, archived.size))
                    }
                }
                if (showArchived) {
                    items(archived, key = { it.id }) { pot ->
                        SectionCard(onClick = { nav.navigate(Routes.pot(pot.id)) }) {
                            PotRow(pot, potBalances[pot.id] ?: 0)
                        }
                    }
                }
            }
        }
    }

    balanceDialogFor?.let { SetBalanceDialog(it, onDismiss = { balanceDialogFor = null }) }
}

/** One account: the familiar "Kontostand" card. Several: one row per account plus the total. */
@Composable
private fun AccountsCard(
    accounts: List<AccountEntity>,
    balances: Map<Long, Long>,
    total: Long,
    projected: Long,
    month: YearMonth,
    onOpen: (Long) -> Unit,
) {
    val single = accounts.size <= 1
    SectionCard(
        title = if (single) stringResource(R.string.overview_balance) else stringResource(R.string.overview_accounts),
        onClick = if (single) ({ onOpen(accounts.firstOrNull()?.id ?: DefaultData.MAIN_ACCOUNT) }) else null,
    ) {
        if (!single) {
            accounts.forEach { a ->
                val b = balances[a.id] ?: 0L
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(a.id) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(localized(a.name), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(Money.format(b, a.currency), style = MaterialTheme.typography.titleMedium, color = if (b < 0) Ez.money.expense else MaterialTheme.colorScheme.onSurface)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Text(stringResource(R.string.overview_total), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            Money.format(total),
            style = if (single) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
            color = if (total < 0) Ez.money.expense else MaterialTheme.colorScheme.onSurface,
        )
        if (projected != total) {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.overview_projected, month.monthName()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    Money.format(projected),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (projected < 0) Ez.money.expense else MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                stringResource(R.string.overview_projected_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            if (single) stringResource(R.string.overview_tap_correct_single) else stringResource(R.string.overview_tap_correct_multi),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
fun BudgetCard(month: YearMonth, budget: BudgetState, onSetBudget: () -> Unit) {
    SectionCard(title = stringResource(R.string.overview_budget_title, month.monthName())) {
        if (budget.budget <= 0) {
            Text(
                stringResource(R.string.overview_budget_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onSetBudget) { Text(stringResource(R.string.overview_budget_set)) }
            return@SectionCard
        }
        val color = when {
            budget.isOver -> Ez.money.expense
            budget.isWarning -> Ez.money.warning
            else -> Ez.money.income
        }
        Text(
            Money.format(budget.available),
            style = MaterialTheme.typography.headlineMedium,
            color = color,
        )
        Text(
            if (budget.isOver) stringResource(R.string.overview_budget_over) else stringResource(R.string.overview_budget_available),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BudgetBar(budget.ratio, color)
        // In the order of the calculation, so that it is clear what is deducted.
        AmountRow(stringResource(R.string.overview_budget_amount), budget.budget, indent = true)
        AmountRow(stringResource(R.string.overview_budget_used), -budget.used, indent = true, signed = true)
        if (budget.carried > 0) AmountRow(stringResource(R.string.overview_budget_carried), -budget.carried, indent = true, signed = true, color = Ez.money.expense)
        if (budget.isWarning) {
            Text(
                stringResource(R.string.overview_budget_warning, (budget.ratio * 100).toInt()),
                style = MaterialTheme.typography.bodySmall,
                color = Ez.money.warning,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun PotSection(
    title: String,
    pots: List<PotEntity>,
    balances: Map<Long, Long>,
    addLabel: String,
    onAdd: () -> Unit,
    onOpen: (PotEntity) -> Unit,
) {
    SectionCard(
        title = title,
        trailing = {
            if (pots.isNotEmpty()) {
                Text(
                    Money.format(pots.sumOf { signedForTotal(it, balances[it.id] ?: 0) }),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        },
    ) {
        // Settled debts are kept, but out of the way.
        val (settled, open) = pots.partition { it.kind == PotKind.DEBT && (balances[it.id] ?: 0L) == 0L }
        var showSettled by rememberSaveable { mutableStateOf(false) }
        (if (showSettled) open + settled else open).forEachIndexed { i, pot ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(pot) }
                    .padding(vertical = 8.dp),
            ) { PotRow(pot, balances[pot.id] ?: 0) }
        }
        if (settled.isNotEmpty()) {
            TextButton(onClick = { showSettled = !showSettled }) {
                Icon(if (showSettled) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                Text(stringResource(R.string.overview_settled, settled.size))
            }
        }
        TextButton(onClick = onAdd, modifier = Modifier.padding(top = 4.dp)) {
            Icon(Icons.Default.Add, null)
            Text(addLabel)
        }
    }
}

/** For the section total: what I owe counts negative. */
private fun signedForTotal(pot: PotEntity, balance: Long) =
    if (pot.direction == DebtDirection.I_OWE) -balance else balance

@Composable
fun PotRow(pot: PotEntity, balance: Long) {
    val color = when {
        pot.kind == PotKind.SAVINGS -> MaterialTheme.colorScheme.onSurface
        balance == 0L -> MaterialTheme.colorScheme.onSurfaceVariant
        pot.direction == DebtDirection.I_OWE -> Ez.money.expense
        else -> Ez.money.income
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(localized(pot.name), style = MaterialTheme.typography.bodyLarge)
            Text(
                if (pot.kind == PotKind.DEBT && balance == 0L) stringResource(R.string.pots_settled, pot.subtitle()) else pot.subtitle(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(Money.format(balance), style = MaterialTheme.typography.titleMedium, color = color)
    }
    val target = pot.targetCents
    if (pot.kind == PotKind.SAVINGS && target != null && target > 0) {
        val reached = balance >= target
        BudgetBar(balance.toFloat() / target, if (reached) Ez.money.income else Ez.money.transfer)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (reached) {
                Icon(Icons.Default.CheckCircle, null, tint = Ez.money.income, modifier = Modifier.padding(end = 4.dp))
                Text(stringResource(R.string.pots_goal_reached), style = MaterialTheme.typography.bodySmall, color = Ez.money.income)
            }
            Text(
                stringResource(R.string.pots_goal_progress, (balance * 100 / target).coerceAtLeast(0), Money.format(target)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HSpace(0)
        }
    }
}
