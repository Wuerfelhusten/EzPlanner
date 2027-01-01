package com.moddingforge.ezplanner.ui.screens.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import com.moddingforge.ezplanner.domain.matchesSearch
import com.moddingforge.ezplanner.ui.i18n.Builtins
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Formats
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.countedMonth
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.components.ColorDot
import com.moddingforge.ezplanner.ui.components.EmptyHint
import com.moddingforge.ezplanner.ui.components.HSpace
import com.moddingforge.ezplanner.ui.components.MonthSwitcher
import com.moddingforge.ezplanner.ui.formatDayHeader
import com.moddingforge.ezplanner.ui.i18n.displayTitle
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.label
import com.moddingforge.ezplanner.ui.monthName
import com.moddingforge.ezplanner.ui.theme.Ez
import kotlinx.coroutines.launch
import java.time.YearMonth

private enum class Filter(@StringRes val label: Int, val matches: (TransactionEntity) -> Boolean) {
    ALL(R.string.history_filter_all, { true }),
    INCOME(R.string.kind_income, { it.kind == TxKind.INCOME }),
    EXPENSE(R.string.history_filter_expenses, { it.kind == TxKind.EXPENSE }),
    POTS(R.string.history_filter_saving, { it.kind == TxKind.TO_POT || it.kind == TxKind.FROM_POT || it.kind == TxKind.FROM_DEPOT || it.kind.potsOnly }),
    /** Everything on debt pots; only offered when there are any. */
    DEBTS(R.string.booking_group_debts, { false }),
    ADJUST(R.string.history_filter_adjustments, { it.kind == TxKind.ADJUSTMENT }),
    TRANSFERS(R.string.history_filter_transfers, { it.kind == TxKind.TRANSFER }),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(nav: NavController) {
    val repo = LocalRepository.current
    val transactions by repo.transactions.collectAsStateWithLifecycle(emptyList())
    val types by repo.expenseTypes.collectAsStateWithLifecycle(emptyList())
    val categories by repo.categories.collectAsStateWithLifecycle(emptyList())
    val pots by repo.pots.collectAsStateWithLifecycle(emptyList())
    val accounts by repo.accounts.collectAsStateWithLifecycle(emptyList())
    val positions by repo.positions.collectAsStateWithLifecycle(emptyList())
    val holdings = remember(positions) { positions.associate { it.holding.id to it.holding.name } }
    val multipleAccounts = accounts.size > 1
    // 0 = all accounts.
    var accountFilter by rememberSaveable { mutableStateOf(0L) }
    var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    // Sub-filter for expenses: an expense type id (>0) or a category id (<0, negated); 0 = none.
    var sub by rememberSaveable { mutableStateOf(0L) }
    // Searching looks through all months.
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    fun closeSearch() {
        searching = false
        query = ""
    }
    BackHandler(searching) { closeSearch() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val debtPots = Ledger.debtIds(pots)
    val savingTypeIds = types.filter { it.countsAsSaving }.map { it.id }.toSet()
    fun texts(tx: TransactionEntity): List<String?> {
        fun name(stored: String?) = stored?.let { Builtins.localize(context, it) }
        return listOf(
            tx.displayTitle(context),
            tx.note,
            name(categories.firstOrNull { it.id == tx.categoryId }?.name),
            name(types.firstOrNull { it.id == tx.expenseTypeId }?.name),
            name(pots.firstOrNull { it.id == tx.potId }?.name),
            name(pots.firstOrNull { it.id == tx.toPotId }?.name),
            holdings[tx.holdingId],
            Money.format(tx.amountCents, if (tx.kind.potsOnly) Fx.current.base else Fx.current.currencyOf(tx.accountId)),
        )
    }
    val inMonth = if (searching && query.isNotBlank()) {
        transactions.filter { matchesSearch(query, texts(it)) }
    } else {
        transactions.filter { YearMonth.from(it.date) == month }
    }
    val visible = inMonth
        .filter { tx ->
            // Types that count as saving (Investieren) belong to the saving filter.
            val saving = tx.kind == TxKind.EXPENSE && tx.expenseTypeId in savingTypeIds
            when {
                saving -> filter == Filter.ALL || filter == Filter.POTS
                tx.potId in debtPots -> filter == Filter.ALL || filter == Filter.DEBTS
                else -> filter.matches(tx)
            }
        }
        .filter { tx -> accountFilter == 0L || tx.accountId == accountFilter || tx.toAccountId == accountFilter }
        .filter { tx ->
            when {
                filter != Filter.EXPENSE || sub == 0L -> true
                sub > 0 -> tx.expenseTypeId == sub
                else -> tx.categoryId == -sub
            }
        }
    // All accounts: totals in the main currency; one account: in its currency.
    val totalsCurrency = if (accountFilter == 0L) Formats.baseCurrency else Fx.current.currencyOf(accountFilter)
    fun delta(tx: TransactionEntity) = if (accountFilter == 0L) Ledger.baseDelta(tx) else Ledger.accountDeltaFor(tx, accountFilter)
    val totalIn = visible.sumOf { delta(it).coerceAtLeast(0) }
    val totalOut = visible.sumOf { (-delta(it)).coerceAtLeast(0) }

    fun delete(tx: TransactionEntity) {
        scope.launch {
            repo.deleteTransaction(tx)
            val result = snackbar.showSnackbar(
                context.getString(R.string.history_deleted, tx.displayTitle(context)),
                actionLabel = context.getString(R.string.history_undo),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) repo.restoreTransaction(tx)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text(stringResource(R.string.history_search_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    } else {
                        Text(stringResource(R.string.history_title))
                    }
                },
                actions = {
                    if (searching) {
                        IconButton(onClick = ::closeSearch) { Icon(Icons.Default.Close, stringResource(R.string.common_close)) }
                    } else {
                        IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, stringResource(R.string.history_search)) }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (!searching || query.isBlank()) MonthSwitcher(month, { month = it }, Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(Filter.entries.filter { (it != Filter.TRANSFERS || multipleAccounts) && (it != Filter.DEBTS || debtPots.isNotEmpty() || filter == it) }) { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f; sub = 0 }, label = { Text(stringResource(f.label)) })
                }
            }
            if (multipleAccounts) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { FilterChip(selected = accountFilter == 0L, onClick = { accountFilter = 0L }, label = { Text(stringResource(R.string.history_all_accounts)) }) }
                    items(accounts, key = { "a${it.id}" }) { a ->
                        FilterChip(selected = accountFilter == a.id, onClick = { accountFilter = a.id }, label = { Text(localized(a.name)) })
                    }
                }
            }
            if (filter == Filter.EXPENSE) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(types.filter { !it.countsAsSaving }, key = { "t${it.id}" }) { t ->
                        FilterChip(selected = sub == t.id, onClick = { sub = if (sub == t.id) 0 else t.id }, label = { Text(localized(t.name)) })
                    }
                    items(categories, key = { "c${it.id}" }) { c ->
                        FilterChip(
                            selected = sub == -c.id,
                            onClick = { sub = if (sub == -c.id) 0 else -c.id },
                            label = { Text(localized(c.name)) },
                            leadingIcon = { ColorDot(Color(c.color.toInt())) },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text(stringResource(R.string.history_in, Money.format(totalIn, totalsCurrency)), color = Ez.money.income, style = MaterialTheme.typography.bodyMedium)
                HSpace(16)
                Text(stringResource(R.string.history_out, Money.format(totalOut, totalsCurrency)), color = Ez.money.expense, style = MaterialTheme.typography.bodyMedium)
                Text(
                    pluralStringResource(R.plurals.history_entries, visible.size, visible.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }

            if (visible.isEmpty()) {
                EmptyHint(stringResource(if (searching && query.isNotBlank()) R.string.history_search_empty else R.string.history_empty))
            }
            val byDay = visible.groupBy { it.date }
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                byDay.forEach { (day, list) ->
                    item(key = "d$day") {
                        Text(
                            day.formatDayHeader(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                        )
                    }
                    items(list, key = { it.id }) { tx ->
                        SwipeToDelete(onDelete = { delete(tx) }) {
                            HistoryItem(tx, types, categories, pots, accounts, holdings[tx.holdingId], accountFilter) { nav.navigate(Routes.editTransaction(tx.id)) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        onDismiss = { value -> if (value == SwipeToDismissBoxValue.EndToStart) onDelete() },
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(Icons.Default.Delete, stringResource(R.string.common_delete), tint = MaterialTheme.colorScheme.error) }
        },
    ) { content() }
}

@Composable
private fun HistoryItem(
    tx: TransactionEntity,
    types: List<ExpenseTypeEntity>,
    categories: List<CategoryEntity>,
    pots: List<PotEntity>,
    accounts: List<AccountEntity>,
    holding: String?,
    accountFilter: Long,
    onClick: () -> Unit,
) {
    val delta = if (accountFilter == 0L) Ledger.accountDelta(tx) else Ledger.accountDeltaFor(tx, accountFilter)
    val cur = Fx.current.currencyOf(if (accountFilter == 0L) tx.accountId else accountFilter)
    @Composable
    fun accountName(id: Long?) = accounts.firstOrNull { it.id == id }?.name?.let { localized(it) }
    val pot = pots.firstOrNull { it.id == tx.potId }
    val category = categories.firstOrNull { it.id == tx.categoryId }
    val planned = stringResource(R.string.common_planned)
    val subtitle = when (tx.kind) {
        TxKind.EXPENSE -> listOfNotNull(types.firstOrNull { it.id == tx.expenseTypeId }?.name?.let { localized(it) }, category?.name?.let { localized(it) }, holding)
        TxKind.FROM_DEPOT -> listOfNotNull(holding, tx.kind.label())
        TxKind.INCOME -> listOf(stringResource(if (tx.incomeType == com.moddingforge.ezplanner.data.db.IncomeType.OTHER) R.string.history_income_other else R.string.kind_income))
        TxKind.TO_POT, TxKind.FROM_POT, TxKind.POT_ADJUSTMENT -> listOfNotNull(pot?.name?.let { localized(it) }, tx.kind.label())
        TxKind.ADJUSTMENT -> listOf(tx.kind.label())
        TxKind.TRANSFER -> listOf("${accountName(tx.accountId)} → ${accountName(tx.toAccountId)}")
        TxKind.POT_TRANSFER -> listOf(
            listOfNotNull(pot, pots.firstOrNull { it.id == tx.toPotId }).map { localized(it.name) }.joinToString(" → "),
            tx.kind.label(),
        )
    }.let { parts ->
        when {
            !tx.carryOver -> parts
            tx.kind == TxKind.FROM_POT -> parts + stringResource(R.string.history_for_month, tx.countedMonth.monthName())
            else -> parts + stringResource(R.string.history_from_carry)
        }
    }.let { parts ->
        // With several accounts, show on which account it happened.
        if (accounts.size > 1 && tx.kind != TxKind.TRANSFER && !tx.kind.potsOnly) parts + listOfNotNull(accountName(tx.accountId)) else parts
    }.joinToString(" · ") + if (tx.date.isAfter(java.time.LocalDate.now())) " · $planned" else ""
    val (amountText, color) = when (tx.kind) {
        TxKind.POT_ADJUSTMENT -> Money.formatSigned(tx.amountCents) to Ez.money.transfer
        TxKind.POT_TRANSFER -> Money.format(tx.amountCents) to Ez.money.transfer
        TxKind.TRANSFER -> (if (accountFilter == 0L) Money.format(tx.amountCents, cur) else Money.formatSigned(delta, cur)) to Ez.money.transfer
        TxKind.ADJUSTMENT -> Money.formatSigned(delta, cur) to Ez.money.adjustment
        TxKind.TO_POT, TxKind.FROM_POT, TxKind.FROM_DEPOT -> Money.formatSigned(delta, cur) to Ez.money.transfer
        else -> Money.formatSigned(delta, cur) to if (tx.kind == TxKind.EXPENSE && types.any { it.id == tx.expenseTypeId && it.countsAsSaving }) Ez.money.transfer else if (delta >= 0) Ez.money.income else Ez.money.expense
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (category != null) {
                ColorDot(Color(category.color.toInt()))
                HSpace(10)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tx.displayTitle(), style = MaterialTheme.typography.bodyLarge)
                    if (tx.standingOrderId != null || tx.dueDate != null) {
                        HSpace(6)
                        Icon(
                            Icons.Default.Repeat,
                            stringResource(R.string.history_standing_order),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(amountText, style = MaterialTheme.typography.titleMedium, color = color)
        }
    }
}
