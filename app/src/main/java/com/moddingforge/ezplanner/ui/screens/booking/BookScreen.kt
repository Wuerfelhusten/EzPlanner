package com.moddingforge.ezplanner.ui.screens.booking

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.SwapHoriz
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.ui.components.ChoiceChips
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.components.DateField
import com.moddingforge.ezplanner.ui.components.HSpace
import com.moddingforge.ezplanner.ui.components.MoneyField
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.theme.Ez
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookScreen(nav: NavController) {
    val repo = LocalRepository.current
    val balance by repo.accountBalance.collectAsStateWithLifecycle(0L)
    val accounts by repo.accounts.collectAsStateWithLifecycle(emptyList())
    val multipleAccounts = accounts.count { !it.archived } > 1
    var showBalance by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = { TopAppBar(title = { Text(stringResource(R.string.booking_tab_title)) }) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ActionCard(
                Icons.Default.ArrowUpward, Ez.money.expense, stringResource(R.string.booking_action_expense),
                stringResource(R.string.booking_action_expense_sub),
            ) { nav.navigate(Routes.newTransaction(TxKind.EXPENSE)) }
            ActionCard(
                Icons.Default.ArrowDownward, Ez.money.income, stringResource(R.string.booking_action_income),
                stringResource(R.string.booking_action_income_sub),
            ) { nav.navigate(Routes.newTransaction(TxKind.INCOME)) }
            ActionCard(
                Icons.Default.Savings, Ez.money.transfer, stringResource(R.string.booking_action_pots),
                stringResource(R.string.booking_action_pots_sub),
            ) { nav.navigate(Routes.newTransaction(TxKind.TO_POT)) }
            if (multipleAccounts) {
                ActionCard(
                    Icons.Default.SwapHoriz, Ez.money.transfer, stringResource(R.string.kind_transfer),
                    stringResource(R.string.booking_action_transfer_sub),
                ) { nav.navigate(Routes.newTransaction(TxKind.TRANSFER)) }
            }
            ActionCard(
                Icons.Default.Repeat, MaterialTheme.colorScheme.primary, stringResource(R.string.booking_action_order),
                stringResource(R.string.booking_action_order_sub),
            ) { nav.navigate(Routes.newOrder()) }
            ActionCard(
                Icons.Default.AccountBalance, Ez.money.adjustment, stringResource(R.string.booking_set_balance),
                if (multipleAccounts) {
                    stringResource(R.string.booking_action_balance_sub_multi)
                } else {
                    stringResource(R.string.booking_action_balance_sub, Money.format(balance))
                },
            ) { showBalance = true }
            ActionCard(
                Icons.Default.Tune, MaterialTheme.colorScheme.onSurfaceVariant, stringResource(R.string.booking_action_settings),
                stringResource(R.string.booking_action_settings_sub),
            ) { nav.navigate(Routes.SETTINGS) }
        }
    }

    if (showBalance) SetBalanceDialog(DefaultData.MAIN_ACCOUNT, onDismiss = { showBalance = false })
}

@Composable
private fun ActionCard(icon: ImageVector, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .background(tint.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = tint) }
            HSpace(14)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "Kontostand setzen": enter the real balance of an account; the difference is booked as adjustment. */
@Composable
fun SetBalanceDialog(initialAccountId: Long, onDismiss: () -> Unit) {
    val repo = LocalRepository.current
    val scope = rememberCoroutineScope()
    val accounts by repo.accounts.collectAsStateWithLifecycle(emptyList())
    val balances by repo.accountBalances.collectAsStateWithLifecycle(emptyMap())
    var accountId by remember { mutableStateOf(initialAccountId) }
    val currentBalance = balances[accountId] ?: 0L
    val currency = accounts.firstOrNull { it.id == accountId }?.currency ?: Fx.current.base
    var input by remember { mutableStateOf<String?>(null) }
    // Prefill with the app's balance once it is known, and again when another account is chosen.
    LaunchedEffect(accountId, balances.isNotEmpty()) { if (balances.isNotEmpty()) input = Money.toInput(currentBalance, currency) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    val parsed = Money.parse(input.orEmpty(), currency)
    val selectable = accounts.filter { !it.archived || it.id == accountId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.booking_set_balance)) },
        text = {
            Column(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (selectable.size > 1) {
                    ChoiceChips(
                        options = selectable.map { it.id },
                        selected = accountId,
                        onSelect = { accountId = it },
                        label = { id -> selectable.firstOrNull { it.id == id }?.name?.let { localized(it) }.orEmpty() },
                    )
                }
                Text(
                    stringResource(R.string.booking_balance_in_app, Money.format(currentBalance, currency)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MoneyField(input.orEmpty(), { input = it }, stringResource(R.string.booking_balance_actual), allowNegative = true, currency = currency)
                DateField(date, { date = it }, stringResource(R.string.booking_balance_date))
                if (parsed != null && parsed != currentBalance) {
                    Text(
                        stringResource(R.string.booking_balance_difference, Money.formatSigned(parsed - currentBalance, currency)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ez.money.adjustment,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null,
                onClick = {
                    val target = parsed ?: return@TextButton
                    scope.launch {
                        repo.setAccountBalance(target, date, accountId)
                        onDismiss()
                    }
                },
            ) { Text(stringResource(R.string.booking_balance_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
