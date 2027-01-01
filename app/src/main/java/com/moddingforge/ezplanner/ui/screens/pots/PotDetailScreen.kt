package com.moddingforge.ezplanner.ui.screens.pots

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.actionLabel
import com.moddingforge.ezplanner.ui.components.BackTopBar
import com.moddingforge.ezplanner.ui.components.ConfirmDialog
import com.moddingforge.ezplanner.ui.components.EmptyHint
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.formatDate
import com.moddingforge.ezplanner.ui.i18n.displayTitle
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.domain.BudgetDebt
import com.moddingforge.ezplanner.ui.monthName
import com.moddingforge.ezplanner.ui.label
import com.moddingforge.ezplanner.domain.Schedule
import com.moddingforge.ezplanner.ui.screens.overview.PotRow
import com.moddingforge.ezplanner.ui.theme.Ez
import kotlinx.coroutines.launch

@Composable
fun PotDetailScreen(nav: NavController, id: Long) {
    val repo = LocalRepository.current
    val pot by repo.observePot(id).collectAsStateWithLifecycle(null)
    val history by repo.observePotTransactions(id).collectAsStateWithLifecycle(emptyList())
    val allOrders by repo.standingOrders.collectAsStateWithLifecycle(emptyList())
    val allPots by repo.pots.collectAsStateWithLifecycle(emptyList())
    val potOrders = allOrders.filter { it.potId == id }
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf(false) }
    var undoSettlement by remember { mutableStateOf<TransactionEntity?>(null) }
    val transactions by repo.transactions.collectAsStateWithLifecycle(emptyList())
    val types by repo.expenseTypes.collectAsStateWithLifecycle(emptyList())
    val settings by repo.settings.collectAsStateWithLifecycle(null)

    val p = pot ?: run {
        Scaffold(topBar = { BackTopBar(stringResource(R.string.pots_title_fallback), { nav.popBackStack() }) }) { Column(Modifier.padding(it)) {} }
        return
    }
    val today = java.time.LocalDate.now()
    val balance = history.filter { !it.date.isAfter(today) }.sumOf { Ledger.potDelta(it, p) }
    // Kept by the app (budget debt): no manual bookings.
    val managed = p.system != null
    val potName = localized(p.name)
    val canMove = p.kind == PotKind.SAVINGS && allPots.any { it.kind == PotKind.SAVINGS && !it.archived && it.id != p.id }

    Scaffold(
        topBar = {
            BackTopBar(potName, { nav.popBackStack() }) {
                if (!managed) IconButton(onClick = { nav.navigate(Routes.editPot(p.id)) }) { Icon(Icons.Default.Edit, stringResource(R.string.common_edit)) }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.common_more)) }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        @Composable
                        fun entry(icon: ImageVector, text: String, action: () -> Unit) = DropdownMenuItem(
                            text = { Text(text) },
                            leadingIcon = { Icon(icon, null) },
                            onClick = {
                                menu = false
                                action()
                            },
                        )
                        if (!managed) {
                            if (canMove) {
                                entry(Icons.Default.SwapHoriz, stringResource(R.string.pot_action_move)) {
                                    nav.navigate(Routes.newTransaction(TxKind.POT_TRANSFER, p.id))
                                }
                            }
                            entry(Icons.Default.Tune, stringResource(R.string.pots_adjust_without_account, p.actionLabel(TxKind.POT_ADJUSTMENT))) {
                                nav.navigate(Routes.newTransaction(TxKind.POT_ADJUSTMENT, p.id))
                            }
                            entry(Icons.Default.Repeat, stringResource(R.string.orders_create_title)) { nav.navigate(Routes.newOrder(p.id)) }
                        }
                        entry(
                            if (p.archived) Icons.Default.Unarchive else Icons.Default.Archive,
                            stringResource(if (p.archived) R.string.pots_restore else R.string.pots_archive),
                        ) {
                            // Archiving hides the pot from the overview, so ask first; restoring needs no question.
                            if (p.archived) scope.launch { repo.savePot(p.copy(archived = false)) } else confirmArchive = true
                        }
                        entry(Icons.Default.Delete, stringResource(R.string.common_delete)) { confirmDelete = true }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SectionCard {
                    PotRow(p, balance)
                    if (p.note.isNotBlank()) {
                        Text(
                            localized(p.note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    if (p.archived) {
                        Text(stringResource(R.string.pots_archived), color = Ez.money.warning, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            if (managed && balance > 0) item {
                // Already deducted from the budget, so settling only closes the debt.
                val month = java.time.YearMonth.from(today)
                val cents = settings?.let { BudgetDebt.settleable(transactions, types, it.budget, today) } ?: 0L
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (cents > 0) {
                        FilledTonalButton(onClick = { scope.launch { repo.settleBudgetDebt() } }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.pots_settle_button, Money.format(cents)))
                        }
                    }
                    Text(
                        if (cents > 0) stringResource(R.string.pots_settle_hint, month.monthName()) else stringResource(R.string.pots_settle_none, month.monthName()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!managed) item {
                // "I owe": borrowing comes first, then repaying. Otherwise: pay in, then take out.
                val actions = if (p.kind == PotKind.DEBT && p.direction == DebtDirection.I_OWE) {
                    listOf(TxKind.FROM_POT, TxKind.TO_POT)
                } else {
                    listOf(TxKind.TO_POT, TxKind.FROM_POT)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        actions.forEach { kind ->
                            FilledTonalButton(
                                onClick = { nav.navigate(Routes.newTransaction(kind, p.id)) },
                                modifier = Modifier.weight(1f),
                            ) { Text(p.actionLabel(kind), maxLines = 1) }
                        }
                    }

                }
            }
            if (potOrders.isNotEmpty()) {
                item {
                    SectionCard(title = stringResource(R.string.pots_orders_title)) {
                        potOrders.forEachIndexed { i, o ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { nav.navigate(Routes.editOrder(o.id)) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(localized(o.title), style = MaterialTheme.typography.bodyLarge)
                                    val next = Schedule.nextDueDate(o)
                                    Text(
                                        listOfNotNull(
                                            o.interval.label(),
                                            p.actionLabel(o.kind),
                                            if (next != null) stringResource(R.string.pots_next_due, next.formatDate()) else stringResource(R.string.pots_paused),
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(Money.format(o.amountCents), color = Ez.money.transfer)
                            }
                        }
                    }
                }
            }
            item {
                SectionCard(title = stringResource(R.string.pots_history)) {
                    if (history.isEmpty()) EmptyHint(stringResource(R.string.pots_history_empty))
                    val noAccount = stringResource(R.string.pots_no_account)
                    val planned = stringResource(R.string.common_planned)
                    history.forEachIndexed { i, tx ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val delta = Ledger.potDelta(tx, p)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = tx.autoKey == null || BudgetDebt.isSettlement(tx)) {
                                    if (BudgetDebt.isSettlement(tx)) undoSettlement = tx else nav.navigate(Routes.editTransaction(tx.id))
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(tx.displayTitle(), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    tx.date.formatDate() +
                                        (if (tx.kind.potsOnly) " · $noAccount" else "") +
                                        (if (tx.date.isAfter(today)) " · $planned" else ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                Money.formatSigned(delta),
                                // Owing less is good news, owing more is not.
                                color = if ((delta >= 0) != (p.direction == DebtDirection.I_OWE)) Ez.money.income else Ez.money.expense,
                            )
                        }
                    }
                }
            }
        }
    }

    undoSettlement?.let { tx ->
        ConfirmDialog(
            title = stringResource(R.string.pots_settle_undo_title),
            text = stringResource(R.string.pots_settle_undo_text, Money.format(-tx.amountCents)),
            confirmLabel = stringResource(R.string.history_undo),
            destructive = false,
            onConfirm = { scope.launch { repo.deleteTransaction(tx) } },
            onDismiss = { undoSettlement = null },
        )
    }

    if (confirmArchive) {
        ConfirmDialog(
            title = stringResource(R.string.pots_archive_confirm_title),
            text = stringResource(R.string.pots_archive_confirm_text, potName),
            confirmLabel = stringResource(R.string.pots_archive),
            destructive = false,
            onConfirm = { scope.launch { repo.savePot(p.copy(archived = true)) } },
            onDismiss = { confirmArchive = false },
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.pots_delete_confirm_title),
            text = pluralStringResource(R.plurals.pots_delete_confirm_text, history.size, potName, history.size),
            confirmLabel = stringResource(R.string.pots_delete_confirm_button),
            onConfirm = {
                scope.launch {
                    repo.deletePot(p)
                    nav.popBackStack()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
