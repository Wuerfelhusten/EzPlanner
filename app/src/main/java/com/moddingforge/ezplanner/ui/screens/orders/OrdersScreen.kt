package com.moddingforge.ezplanner.ui.screens.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.Settings
import com.moddingforge.ezplanner.data.db.Interval
import com.moddingforge.ezplanner.data.db.StandingOrderEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.Schedule
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.components.AmountRow
import com.moddingforge.ezplanner.ui.components.EmptyHint
import com.moddingforge.ezplanner.ui.components.HSpace
import com.moddingforge.ezplanner.ui.components.MonthSwitcher
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.formatDate
import com.moddingforge.ezplanner.ui.i18n.displayTitle
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.label
import com.moddingforge.ezplanner.ui.theme.Ez
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

private enum class Sort(@StringRes val label: Int) { AMOUNT(R.string.common_amount), NAME(R.string.orders_sort_name), DUE(R.string.orders_due) }

/** One block of the list: income, one per expense type, saving, stopped. */
private data class Section(val key: String, val title: String, val orders: List<StandingOrderEntity>, val showPerMonth: Boolean = true)

/** Amount in the main currency at today's rate (sums over accounts in different currencies). */
private fun StandingOrderEntity.baseAmount(): Long =
    Fx.current.toBase(amountCents, Fx.current.currencyOf(accountId), java.time.LocalDate.now())

/** Monthly equivalent: a yearly 120 € order counts as 10 € per month. */
private fun List<StandingOrderEntity>.perMonth(): Long = sumOf { it.baseAmount() / it.interval.months }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(nav: NavController) {
    val repo = LocalRepository.current
    val orders by repo.standingOrders.collectAsStateWithLifecycle(emptyList())
    val transactions by repo.transactions.collectAsStateWithLifecycle(emptyList())
    val pots by repo.pots.collectAsStateWithLifecycle(emptyList())
    val types by repo.expenseTypes.collectAsStateWithLifecycle(emptyList())
    val categories by repo.categories.collectAsStateWithLifecycle(emptyList())
    val accounts by repo.accounts.collectAsStateWithLifecycle(emptyList())
    fun accountName(id: Long?) = accounts.firstOrNull { it.id == id }?.name.orEmpty()
    var sort by rememberSaveable { mutableStateOf(Sort.AMOUNT) }
    val settings by repo.settings.collectAsStateWithLifecycle(Settings())
    val scope = rememberCoroutineScope()
    var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
    val today = LocalDate.now()

    val comparator: Comparator<StandingOrderEntity> = when (sort) {
        Sort.AMOUNT -> compareByDescending<StandingOrderEntity> { it.amountCents }.thenBy { it.title.lowercase() }
        Sort.NAME -> compareBy { it.title.lowercase() }
        Sort.DUE -> compareBy<StandingOrderEntity> { Schedule.nextDueDate(it) }.thenBy { it.title.lowercase() }
    }

    val running = orders.filter { Schedule.nextDueDate(it) != null }
    val stopped = orders.filter { Schedule.nextDueDate(it) == null }
    val expenses = running.filter { it.kind == TxKind.EXPENSE }
    val typeIds = types.map { it.id }.toSet()
    val incomeTitle = stringResource(R.string.kind_income)
    val noTypeTitle = stringResource(R.string.orders_section_no_type)
    val savingTitle = stringResource(R.string.orders_section_saving)
    val debtsTitle = stringResource(R.string.booking_group_debts)
    val debtPots = Ledger.debtIds(pots)
    val transfersTitle = stringResource(R.string.orders_section_transfers)
    val stoppedTitle = stringResource(R.string.orders_section_stopped)
    val sortedTypes = types.sortedBy { it.countsAsSaving }
    val typeTitles = sortedTypes.map { localized(it.name) }
    val sections = buildList {
        add(Section("income", incomeTitle, running.filter { it.kind == TxKind.INCOME }))
        // Every expense type gets its own block: Fixkosten, Budget, Sonderausgaben, Investieren, own types.
        sortedTypes.forEachIndexed { i, t -> add(Section("type-${t.id}", typeTitles[i], expenses.filter { it.expenseTypeId == t.id })) }
        add(Section("type-none", noTypeTitle, expenses.filter { it.expenseTypeId !in typeIds }))
        val (debts, savings) = running.filter { it.kind == TxKind.TO_POT || it.kind == TxKind.FROM_POT }.partition { it.potId in debtPots }
        add(Section("saving", savingTitle, savings))
        add(Section("debts", debtsTitle, debts))
        add(Section("transfer", transfersTitle, running.filter { it.kind == TxKind.TRANSFER }))
        add(Section("stopped", stoppedTitle, stopped, showPerMonth = false))
    }.filter { it.orders.isNotEmpty() }

    // One-time bookings with a future date (e.g. workshop next month) - planned, not yet in the balance.
    val plannedOnce = transactions
        .filter { it.standingOrderId == null && it.dueDate == null && it.date.isAfter(today) }
        .sortedBy { it.date }

    val savingTypes = types.filter { it.countsAsSaving }
    val savingTypeIds = savingTypes.map { it.id }.toSet()

    // Two views: what is really booked in a month, or everything spread evenly over the months.
    val averaged = settings.ordersAveraged
    val inMonth = remember(month, transactions, orders) { Schedule.ofMonth(month, transactions, orders) }
    fun total(kind: TxKind, type: (Long?) -> Boolean = { true }): Long =
        if (averaged) running.filter { it.kind == kind && type(it.expenseTypeId) }.perMonth()
        else inMonth.filter { it.kind == kind && type(it.expenseTypeId) }.sumOf { Fx.current.toBase(it) }
    val income = total(TxKind.INCOME)
    fun intoPots(debts: Boolean): Long {
        fun sum(kind: TxKind) =
            if (averaged) running.filter { it.kind == kind && (it.potId in debtPots) == debts }.perMonth()
            else inMonth.filter { it.kind == kind && (it.potId in debtPots) == debts }.sumOf { Fx.current.toBase(it) }
        return sum(TxKind.TO_POT) - sum(TxKind.FROM_POT)
    }
    val saving = intoPots(debts = false) + total(TxKind.EXPENSE) { it in savingTypeIds }
    val debts = intoPots(debts = true)
    val expenseTotal = total(TxKind.EXPENSE) { it !in savingTypeIds }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.orders_title)) },
                actions = {
                    TextButton(onClick = { nav.navigate(Routes.newOrder()) }) {
                        Icon(Icons.Default.Add, null)
                        HSpace(4)
                        Text(stringResource(R.string.orders_fab))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (orders.isEmpty() && plannedOnce.isEmpty()) {
                item { EmptyHint(stringResource(R.string.orders_empty)) }
            }
            if (orders.isNotEmpty()) {
                item {
                    SectionCard(title = stringResource(if (averaged) R.string.orders_per_month_title else R.string.orders_month_title)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!averaged, { scope.launch { repo.setOrdersAveraged(false) } }, { Text(stringResource(R.string.orders_view_month)) })
                            FilterChip(averaged, { scope.launch { repo.setOrdersAveraged(true) } }, { Text(stringResource(R.string.orders_view_average)) })
                        }
                        if (!averaged) MonthSwitcher(month, { month = it })
                        AmountRow(stringResource(R.string.kind_income), income, color = Ez.money.income)
                        AmountRow(stringResource(R.string.orders_expenses), -expenseTotal, signed = true, color = Ez.money.expense)
                        types.filter { !it.countsAsSaving }.forEach { t ->
                            val v = total(TxKind.EXPENSE) { it == t.id }
                            if (v > 0) AmountRow(stringResource(R.string.orders_of_which, localized(t.name)), -v, signed = true, indent = true)
                        }
                        AmountRow(stringResource(R.string.orders_saving), -saving, signed = true, color = Ez.money.transfer)
                        savingTypes.forEach { t ->
                            val v = total(TxKind.EXPENSE) { it == t.id }
                            if (v > 0) AmountRow(stringResource(R.string.orders_of_which, localized(t.name)), -v, signed = true, indent = true)
                        }
                        if (debts != 0L) AmountRow(debtsTitle, -debts, signed = true)
                        AmountRow(stringResource(R.string.orders_left_over), income - expenseTotal - saving - debts, emphasized = true, signed = true)
                    }
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        item {
                            Text(stringResource(R.string.orders_sort_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(Sort.entries) { s ->
                            FilterChip(selected = sort == s, onClick = { sort = s }, label = { Text(stringResource(s.label)) })
                        }
                    }
                }
            }

            sections.forEach { section ->
                item(key = "g-${section.key}") {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                        Text(section.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        if (section.showPerMonth) {
                            val ids = section.orders.map { it.id }.toSet()
                            Text(
                                if (averaged) stringResource(R.string.orders_per_month, Money.format(section.orders.perMonth()))
                                else Money.format(inMonth.filter { it.standingOrderId in ids }.sumOf { Fx.current.toBase(it) }),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                // Within a section: one block per interval (monthly first), each sorted.
                val onlyMonthly = section.orders.all { it.interval == Interval.MONTHLY }
                Interval.entries.forEach { interval ->
                    val inInterval = section.orders.filter { it.interval == interval }.sortedWith(comparator)
                    if (inInterval.isEmpty()) return@forEach
                    // Monthly is the normal case and needs no heading of its own.
                    if (!onlyMonthly) item(key = "i-${section.key}-$interval") {
                        Text(
                            interval.label(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp),
                        )
                    }
                    items(inInterval, key = { it.id }) { order ->
                        OrderItem(
                            order,
                            showAverage = averaged,
                            isSaving = order.kind == TxKind.EXPENSE && order.expenseTypeId in savingTypeIds,
                            subtitleExtra = when (order.kind) {
                                TxKind.EXPENSE -> categories.firstOrNull { it.id == order.categoryId }?.name?.let { localized(it) }
                                TxKind.TO_POT, TxKind.FROM_POT -> pots.firstOrNull { it.id == order.potId }?.name?.let { localized(it) }
                                TxKind.TRANSFER -> "${localized(accountName(order.accountId))} → ${localized(accountName(order.toAccountId))}"
                                else -> null
                            }.let { extra ->
                                // With several accounts: from which account it is paid.
                                if (accounts.size > 1 && order.kind != TxKind.TRANSFER) listOfNotNull(extra, localized(accountName(order.accountId))).joinToString(" · ") else extra
                            },
                            onClick = { nav.navigate(Routes.editOrder(order.id)) },
                        )
                    }
                }
            }

            item(key = "planned-header") {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.Bottom) {
                    Text(stringResource(R.string.orders_planned_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (plannedOnce.isNotEmpty()) {
                        Text(
                            Money.formatSigned(plannedOnce.sumOf { Ledger.baseDelta(it) }),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (plannedOnce.isEmpty()) {
                item(key = "planned-empty") {
                    Text(
                        stringResource(R.string.orders_planned_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            items(plannedOnce, key = { "p${it.id}" }) { tx ->
                PlannedItem(
                    tx,
                    isSaving = tx.kind == TxKind.EXPENSE && tx.expenseTypeId in savingTypeIds,
                    subtitle = listOfNotNull(
                        types.firstOrNull { it.id == tx.expenseTypeId }?.name?.let { localized(it) },
                        categories.firstOrNull { it.id == tx.categoryId }?.name?.let { localized(it) },
                        pots.firstOrNull { it.id == tx.potId }?.name?.let { localized(it) },
                    ).joinToString(" · "),
                    onClick = { nav.navigate(Routes.editTransaction(tx.id)) },
                )
            }
            item(key = "planned-add") {
                OutlinedButton(onClick = { nav.navigate(Routes.newTransaction(TxKind.EXPENSE)) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Event, null)
                    HSpace(8)
                    Text(stringResource(R.string.orders_planned_add))
                }
            }
        }
    }
}

@Composable
private fun OrderItem(order: StandingOrderEntity, showAverage: Boolean, isSaving: Boolean, subtitleExtra: String?, onClick: () -> Unit) {
    val positive = order.kind == TxKind.INCOME || order.kind == TxKind.FROM_POT
    val cur = Fx.current.currencyOf(order.accountId)
    val next = Schedule.nextDueDate(order)
    val color: Color = when {
        next == null -> MaterialTheme.colorScheme.onSurfaceVariant
        isSaving || order.kind == TxKind.TO_POT || order.kind == TxKind.FROM_POT || order.kind == TxKind.TRANSFER -> Ez.money.transfer
        positive -> Ez.money.income
        else -> Ez.money.expense
    }
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(order.title, style = MaterialTheme.typography.titleMedium)
                val status = when {
                    !order.active -> stringResource(R.string.orders_status_paused)
                    next == null -> stringResource(R.string.orders_status_ended)
                    else -> stringResource(R.string.orders_status_next, next.formatDate())
                }
                Text(
                    listOfNotNull(subtitleExtra, status).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (order.kind == TxKind.TRANSFER) Money.format(order.amountCents, cur) else Money.formatSigned(if (positive) order.amountCents else -order.amountCents, cur),
                    style = MaterialTheme.typography.titleMedium,
                    color = color,
                )
                if (showAverage && order.interval != Interval.MONTHLY && next != null) {
                    Text(
                        stringResource(R.string.orders_approx_per_month, Money.format(order.amountCents / order.interval.months, cur)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlannedItem(tx: TransactionEntity, isSaving: Boolean, subtitle: String, onClick: () -> Unit) {
    val delta = Ledger.accountDelta(tx)
    val color = if (isSaving) Ez.money.transfer else when (tx.kind) {
        TxKind.TO_POT, TxKind.FROM_POT, TxKind.POT_ADJUSTMENT, TxKind.TRANSFER, TxKind.POT_TRANSFER, TxKind.FROM_DEPOT -> Ez.money.transfer
        TxKind.ADJUSTMENT -> Ez.money.adjustment
        else -> if (delta >= 0) Ez.money.income else Ez.money.expense
    }
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tx.displayTitle(), style = MaterialTheme.typography.titleMedium)
                Text(
                    listOf(tx.date.formatDate(), subtitle).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val cur = if (tx.kind == TxKind.POT_ADJUSTMENT) Fx.current.base else Fx.current.currencyOf(tx.accountId)
            Text(Money.formatSigned(if (tx.kind == TxKind.POT_ADJUSTMENT) tx.amountCents else delta, cur), style = MaterialTheme.typography.titleMedium, color = color)
        }
    }
}
