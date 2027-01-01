package com.moddingforge.ezplanner.ui.screens.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.Settings
import com.moddingforge.ezplanner.domain.BalanceCarry
import com.moddingforge.ezplanner.domain.carryOverAvailable
import com.moddingforge.ezplanner.domain.BudgetDebt
import com.moddingforge.ezplanner.domain.BudgetState
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.MonthSummaryCalculator
import com.moddingforge.ezplanner.domain.SankeyBuilder
import com.moddingforge.ezplanner.domain.Schedule
import androidx.navigation.NavController
import com.moddingforge.ezplanner.domain.YearPeriod
import com.moddingforge.ezplanner.domain.YearReview
import com.moddingforge.ezplanner.domain.countedMonth
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.screens.review.YearReviewCard
import com.moddingforge.ezplanner.ui.screens.review.periodLabel
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.components.AmountRow
import com.moddingforge.ezplanner.ui.components.BarGroup
import com.moddingforge.ezplanner.ui.components.BudgetBar
import com.moddingforge.ezplanner.ui.components.DonutChart
import com.moddingforge.ezplanner.ui.components.EmptyHint
import com.moddingforge.ezplanner.ui.components.ExpandableAmountRow
import com.moddingforge.ezplanner.ui.components.HSpace
import com.moddingforge.ezplanner.ui.components.IncomeExpenseBars
import com.moddingforge.ezplanner.ui.components.MonthSwitcher
import com.moddingforge.ezplanner.ui.components.SankeyChart
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.components.Slice
import com.moddingforge.ezplanner.ui.components.shareImage
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.label
import com.moddingforge.ezplanner.ui.monthName
import com.moddingforge.ezplanner.ui.shortMonthName
import com.moddingforge.ezplanner.ui.theme.Ez
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(nav: NavController) {
    val repo = LocalRepository.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val transactions by repo.transactions.collectAsStateWithLifecycle(emptyList())
    val orders by repo.standingOrders.collectAsStateWithLifecycle(emptyList())
    val types by repo.expenseTypes.collectAsStateWithLifecycle(emptyList())
    val categories by repo.categories.collectAsStateWithLifecycle(emptyList())
    val pots by repo.pots.collectAsStateWithLifecycle(emptyList())
    val settings by repo.settings.collectAsStateWithLifecycle(Settings())
    var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
    // Count standing orders that are not due yet (e.g. salary at the end of the month).
    var withPlanned by rememberSaveable { mutableStateOf(true) }
    var charts by rememberSaveable { mutableStateOf(false) }
    var sankeyYear by rememberSaveable { mutableStateOf(false) }
    var sankeyByCategory by rememberSaveable { mutableStateOf(false) }

    // Bookings plus (optionally) planned ones, for the year of the month and the 6 months before.
    val rangeStart = minOf(month.minusMonths(5).atDay(1), LocalDate.of(month.year, 1, 1))
    val rangeEnd = LocalDate.of(month.year, 12, 31)
    val planned = remember(orders, withPlanned, rangeStart, rangeEnd) {
        if (withPlanned) Schedule.planned(orders, rangeStart, rangeEnd) else emptyList()
    }
    val all = remember(transactions, planned) { transactions + planned }

    val debtPots = remember(pots) { Ledger.debtIds(pots) }
    val summary = remember(all, types, categories, debtPots, month) { MonthSummaryCalculator.calculate(month, all, types, categories, debtPots = debtPots) }
    val fx = Fx.current
    // The balance needs everything up to the end of the month, also planned dates before the charts' range.
    val balance = remember(transactions, orders, withPlanned, month, fx) {
        val open = if (withPlanned) Schedule.planned(orders, LocalDate.MIN, month.atEndOfMonth()) else emptyList()
        BalanceCarry.of(month, transactions + open, fx)
    }
    val plannedInMonth = planned.filter { YearMonth.from(it.date) == month }
    val history = remember(all, types, categories, month) {
        // Months before the first booking would only be empty bars.
        val first = YearPeriod.firstUse(all)
        (5 downTo 0).filter { back -> back == 0 || (first != null && month.minusMonths(back.toLong()) >= first) }.map { back ->
            val m = month.minusMonths(back.toLong())
            val s = MonthSummaryCalculator.calculate(m, all, types, categories)
            BarGroup(m.shortMonthName(), s.incomeTotal, s.expensesTotal, highlighted = back == 0)
        }
    }
    // The year covers the months the app was used in, up to now (or the chosen month): not the empty ones
    // before, and not coming ones, where only standing orders are known and everything else would be missing.
    val yearPeriod = remember(all, month) { YearPeriod.of(month.year, all, until = maxOf(month, YearMonth.now()))?.takeIf { it.months > 1 } }
    val shownYear = yearPeriod.takeIf { sankeyYear }
    val flows = remember(all, month, shownYear) {
        all.filter { if (shownYear != null) it.countedMonth in shownYear else it.countedMonth == month }
    }
    val sankey = remember(flows, types, categories, pots, sankeyByCategory) {
        val first = shownYear?.first ?: month
        SankeyBuilder.build(flows, types, categories, sankeyByCategory, firstMonth = first, carryOverLimit = carryOverAvailable(first, all), pots = pots)
    }
    val reviewYear = minOf(month.year, YearReview.latestYear(LocalDate.now()))
    val hasReview = remember(transactions, types, reviewYear, settings.budget) {
        YearReview.of(reviewYear, transactions, types, emptyList(), settings.budget) != null
    }
    val carried = if (settings.budgetDebt) BudgetDebt.carriedInto(transactions, month) else 0L
    val budget = BudgetState(settings.budget.forMonth(month), summary.budgetUsed, settings.warnPercent, carried)
    val money = Ez.money
    val summaryScroll = rememberScrollState()
    val chartsScroll = rememberScrollState()
    val sankeyBackground = MaterialTheme.colorScheme.surfaceContainerHigh
    val layer = rememberGraphicsLayer()

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Column {
                TopAppBar(title = { Text(stringResource(R.string.analytics_title)) })
                PrimaryTabRow(selectedTabIndex = if (charts) 1 else 0, containerColor = MaterialTheme.colorScheme.background) {
                    Tab(selected = !charts, onClick = { charts = false }, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant, text = { Text(stringResource(R.string.analytics_tab_summary)) })
                    Tab(selected = charts, onClick = { charts = true }, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant, text = { Text(stringResource(R.string.analytics_tab_charts)) })
                }
            }
        },
        bottomBar = { MonthSwitcher(month, { month = it }, Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(if (charts) chartsScroll else summaryScroll)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!charts) {
                SectionCard(title = stringResource(R.string.analytics_result)) {
                    ExpandableAmountRow(stringResource(R.string.analytics_income), summary.incomeTotal, money.income) {
                        AmountRow(stringResource(R.string.analytics_income_regular), summary.incomeRegular, indent = true)
                        AmountRow(stringResource(R.string.analytics_income_other), summary.incomeOther, indent = true)
                    }
                    ExpandableAmountRow(stringResource(R.string.analytics_expenses), -summary.expensesTotal, money.expense, signed = true) {
                        summary.expensesByType.forEach { t ->
                            AmountRow(stringResource(R.string.analytics_of_which, t.type?.name?.let { localized(it) } ?: stringResource(R.string.analytics_no_type_lower)), t.cents, indent = true)
                        }
                    }
                    ExpandableAmountRow(stringResource(R.string.analytics_saved), -summary.setAside, money.transfer, signed = true) {
                        summary.investedByType.forEach { t -> AmountRow(localized(t.type?.name.orEmpty()), t.cents, indent = true) }
                        AmountRow(stringResource(R.string.analytics_to_pots), summary.toPots, indent = true)

                        Text(
                            stringResource(R.string.analytics_saving_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 14.dp, top = 4.dp),
                        )
                    }
                    // Its own line with a plus: inside "Gespart" it looked as if the pots were deducted.
                    if (summary.fromPots != 0L) {
                        AmountRow(stringResource(R.string.analytics_from_pots), summary.fromPots, Modifier.padding(start = 26.dp), signed = true)
                    }
                    if (summary.fromDepot != 0L) {
                        AmountRow(stringResource(R.string.analytics_from_depot), summary.fromDepot, Modifier.padding(start = 26.dp), signed = true)
                    }
                    // Debts are not saving: paid back or lent, and borrowed or got back.
                    if (summary.toDebts != 0L) {
                        AmountRow(stringResource(R.string.analytics_to_debts), -summary.toDebts, Modifier.padding(start = 26.dp), signed = true)
                    }
                    if (summary.fromDebts != 0L) {
                        AmountRow(stringResource(R.string.analytics_from_debts), summary.fromDebts, Modifier.padding(start = 26.dp), signed = true)
                    }
                    if (summary.fromCarryOver != 0L) {
                        AmountRow(stringResource(R.string.analytics_paid_from_carry), summary.fromCarryOver, Modifier.padding(start = 26.dp), signed = true)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    AmountRow(
                        stringResource(R.string.analytics_left_over),
                        summary.net,
                        emphasized = true,
                        signed = true,
                        color = if (summary.net >= 0) money.income else money.expense,
                    )
                }

                if (budget.budget > 0) {
                    SectionCard(title = stringResource(R.string.analytics_monthly_budget)) {
                        val color = when {
                            budget.isOver -> money.expense
                            budget.isWarning -> money.warning
                            else -> money.income
                        }
                        AmountRow(stringResource(R.string.analytics_budget), budget.budget)
                        AmountRow(stringResource(R.string.analytics_budget_used), -budget.used, indent = true, signed = true)
                        if (budget.carried > 0) AmountRow(stringResource(R.string.overview_budget_carried), -budget.carried, indent = true, signed = true)
                        AmountRow(if (budget.isOver) stringResource(R.string.analytics_budget_over) else stringResource(R.string.analytics_budget_available), budget.available, color = color, emphasized = true)
                        BudgetBar(budget.ratio, color)
                    }
                }

                SectionCard(title = stringResource(R.string.analytics_balance)) {
                    // What was already there is shown apart from the month's own result; the way to the end is a detail.
                    AmountRow(stringResource(R.string.analytics_balance_carried_over), balance.carriedOver, Modifier.padding(start = 26.dp))
                    ExpandableAmountRow(
                        stringResource(R.string.analytics_balance_end, month.monthName()),
                        balance.end,
                        if (balance.end >= 0) MaterialTheme.colorScheme.onSurface else money.expense,
                    ) {
                        if (balance.takenOutBefore != 0L) AmountRow(stringResource(R.string.analytics_carry_counted_above), -balance.takenOutBefore, indent = true, signed = true)
                        if (balance.paidFromCarryOver != 0L) AmountRow(stringResource(R.string.analytics_carry_spent), -balance.paidFromCarryOver, indent = true, signed = true)
                        AmountRow(stringResource(R.string.analytics_balance_net), balance.net, indent = true, signed = true)
                        if (balance.takenOutForNext != 0L) {
                            AmountRow(stringResource(R.string.analytics_taken_out_for, month.plusMonths(1).monthName()), balance.takenOutForNext, indent = true, signed = true)
                        }
                        if (balance.adjustments != 0L) AmountRow(stringResource(R.string.kind_adjustment), balance.adjustments, indent = true, signed = true)
                        if (balance.exchange != 0L) AmountRow(stringResource(R.string.analytics_balance_exchange), balance.exchange, indent = true, signed = true)
                    }
                }
            } else {
                if (hasReview) YearReviewCard(reviewYear, onOpen = { nav.navigate(Routes.review(reviewYear)) })
                val periodLabel = when {
                    shownYear == null -> month.label()
                    shownYear.isFullYear -> "${month.year}"
                    else -> periodLabel(shownYear)
                }
                SectionCard(
                    title = stringResource(R.string.analytics_money_flow_title, periodLabel),
                    trailing = {
                        if (!sankey.isEmpty) {
                            IconButton(onClick = {
                                scope.launch {
                                    runCatching {
                                        shareImage(context, layer.toImageBitmap(), "EzPlanner-Geldfluss-$periodLabel.png".replace(' ', '-'), context.getString(R.string.analytics_share_money_flow))
                                    }
                                }
                            }) { Icon(Icons.Default.Share, stringResource(R.string.analytics_share_as_image)) }
                        }
                    },
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // With a single month in it, the year would show the same as the month.
                        if (yearPeriod != null) {
                            FilterChip(selected = !sankeyYear, onClick = { sankeyYear = false }, label = { Text(stringResource(R.string.analytics_period_month)) })
                            FilterChip(selected = sankeyYear, onClick = { sankeyYear = true }, label = { Text(stringResource(R.string.analytics_period_year)) })
                            HSpace(4)
                        }
                        FilterChip(selected = sankeyByCategory, onClick = { sankeyByCategory = !sankeyByCategory }, label = { Text(stringResource(R.string.analytics_categories)) })
                    }
                    if (shownYear != null) {
                        val s = remember(flows, types, debtPots) { MonthSummaryCalculator.summarize(flows, types, emptyList(), debtPots = debtPots) }
                        val n = shownYear.months
                        Text(
                            stringResource(
                                R.string.analytics_year_average, n,
                                Money.format(s.incomeTotal / n), Money.format(s.expensesTotal / n), Money.format(s.savedNet / n),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (sankey.isEmpty) {
                        EmptyHint(stringResource(R.string.analytics_no_bookings_period))
                    } else {
                        SankeyChart(
                            sankey,
                            Modifier.padding(top = 12.dp),
                            captureModifier = Modifier.drawWithContent {
                                layer.record {
                                    drawRect(sankeyBackground)
                                    this@drawWithContent.drawContent()
                                }
                                drawLayer(layer)
                            },
                        )
                    }
                }

                SectionCard(title = stringResource(R.string.analytics_expenses_by_category)) {
                    if (summary.expensesByCategory.isEmpty()) {
                        EmptyHint(stringResource(R.string.analytics_no_expenses_month))
                    } else {
                        DonutChart(
                            summary.expensesByCategory.map { c ->
                                Slice(
                                    label = c.category?.name?.let { localized(it) } ?: stringResource(R.string.analytics_no_category),
                                    cents = c.cents,
                                    color = c.category?.let { Color(it.color.toInt()) } ?: Color(0xFF5F6670),
                                )
                            },
                        )
                    }
                }

                SectionCard(title = stringResource(R.string.analytics_last_6_months)) {
                    IncomeExpenseBars(history, money.income, money.expense)
                    Text(
                        stringResource(R.string.analytics_last_6_months_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            // Applies to both tabs.
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.analytics_include_planned), style = MaterialTheme.typography.bodyLarge)
                        val hint = if (withPlanned && plannedInMonth.isNotEmpty()) {
                            val plus = plannedInMonth.sumOf { Ledger.baseDelta(it).coerceAtLeast(0) }
                            val minus = plannedInMonth.sumOf { (-Ledger.baseDelta(it)).coerceAtLeast(0) }
                            val parts = listOfNotNull(
                                plus.takeIf { it > 0 }?.let(Money::formatSigned),
                                minus.takeIf { it > 0 }?.let { Money.formatSigned(-it) },
                            ).joinToString(" / ")
                            val count = plannedInMonth.size
                            pluralStringResource(R.plurals.analytics_planned_pending, count, count, parts)
                        } else {
                            stringResource(R.string.analytics_booked_only)
                        }
                        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = withPlanned, onCheckedChange = { withPlanned = it })
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
